package app.akaread.data.merged

import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.ChapterImpl
import app.akaread.source.SourceManager
import app.akaread.util.chapter.ScanlatorPriorityConfig
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import rx.Observable
import timber.log.Timber

class MergedSource(
    private val sourceManager: SourceManager,
    private val mergedSeriesManager: MergedSeriesManager,
) : Source {
    override val id: Long = ID

    override val name: String = "Merged Source"

    override val lang: String = "all"

    private val chapterSourceMap =
        object : LinkedHashMap<String, Long>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
                size > MAX_CHAPTER_SOURCE_CACHE_SIZE
        }

    fun resolveSource(sourceId: Long): Source? = sourceManager.get(sourceId)

    fun resolveSourceForChapter(
        chapter: SChapter,
        mergedEntries: List<MergedChapterEntry<*>> = emptyList(),
    ): Source? {
        val mappedId =
            mergedEntries.firstOrNull { it.chapter.url == chapter.url }?.sourceId
                ?: synchronized(chapterSourceMap) { chapterSourceMap[chapter.url] }
                ?: return null
        return sourceManager.get(mappedId)
    }

    suspend fun getMergedChapters(
        primaryUrl: String,
        primarySourceId: Long,
        scanlatorConfig: ScanlatorPriorityConfig = ScanlatorPriorityConfig(),
    ): List<MergedChapterEntry<Chapter>> {
        val config =
            mergedSeriesManager.getConfig(primaryUrl, primarySourceId)
                ?: MergedSeriesConfig(
                    primaryUrl = primaryUrl,
                    primarySourceId = primarySourceId,
                )
        val targets = buildFetchTargets(config)
        val collected = mutableListOf<MergedChapterEntry<Chapter>>()

        targets.forEachIndexed { index, target ->
            val source = sourceManager.get(target.sourceId) ?: return@forEachIndexed
            val targetManga =
                SManga.create().apply {
                    url = target.url
                    title = target.title
                }
            val fetched =
                try {
                    source.getChapterList(targetManga)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Failed to fetch merged chapters from source %d (%s)", target.sourceId, target.url)
                    emptyList()
                }
            val priorityIndex = config.settings.priorityIndexOf(target.sourceId, index)
            fetched.forEach { sChapter ->
                val chapter = ChapterImpl().apply { copyFrom(sChapter) }
                collected +=
                    MergedChapterEntry(
                        chapter = chapter,
                        sourceId = target.sourceId,
                        seriesUrl = target.url,
                        sourcePriorityIndex = priorityIndex,
                    )
            }
        }

        val merged =
            MergedChapterMerger.merge(
                chaptersBySource = collected,
                settings = config.settings,
                scanlatorConfig = scanlatorConfig,
            )
        val batchSources = LinkedHashMap<String, Long>(merged.size)
        merged.forEach { entry ->
            batchSources.putIfAbsent(entry.chapter.url, entry.sourceId)
        }
        synchronized(chapterSourceMap) {
            chapterSourceMap.putAll(batchSources)
        }
        return merged
    }

    override suspend fun getMangaDetails(manga: SManga): SManga {
        val config = mergedSeriesManager.getAll().firstOrNull { it.primaryUrl == manga.url }
        val primarySource = config?.let { sourceManager.get(it.primarySourceId) } ?: return manga
        return primarySource.getMangaDetails(manga)
    }

    override suspend fun getChapterList(manga: SManga): List<SChapter> {
        val config = mergedSeriesManager.getAll().firstOrNull { it.primaryUrl == manga.url } ?: return emptyList()
        return getMergedChapters(config.primaryUrl, config.primarySourceId).map { it.chapter }
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val source =
            resolveSourceForChapter(chapter)
                ?: throw IllegalStateException("No backing Source resolved for merged chapter: ${chapter.url}")
        return source.getPageList(chapter)
    }

    @Deprecated("Use the non-RxJava API instead", ReplaceWith("getMangaDetails"))
    override fun fetchMangaDetails(manga: SManga): Observable<SManga> =
        Observable.error(UnsupportedOperationException("Use suspend getMangaDetails on MergedSource"))

    @Deprecated("Use the non-RxJava API instead", ReplaceWith("getChapterList"))
    override fun fetchChapterList(manga: SManga): Observable<List<SChapter>> =
        Observable.error(UnsupportedOperationException("Use suspend getChapterList on MergedSource"))

    @Deprecated("Use the non-RxJava API instead", ReplaceWith("getPageList"))
    override fun fetchPageList(chapter: SChapter): Observable<List<Page>> =
        Observable.error(UnsupportedOperationException("Use suspend getPageList on MergedSource"))

    private fun buildFetchTargets(config: MergedSeriesConfig): List<MergedSeriesReference> {
        val result = LinkedHashMap<MergedSeriesKey, MergedSeriesReference>()
        val primaryKey = config.primaryKey
        result[primaryKey] =
            MergedSeriesReference(
                url = config.primaryUrl,
                sourceId = config.primarySourceId,
                priority = config.settings.priorityIndexOf(config.primarySourceId, 0),
                enabled = true,
            )
        config.orderedEnabledReferences().forEach { ref ->
            if (ref.getChapterUpdates) {
                result.putIfAbsent(ref.key, ref)
            }
        }
        return result.values
            .withIndex()
            .sortedWith(
                compareBy<IndexedValue<MergedSeriesReference>>(
                    { config.settings.priorityIndexOf(it.value.sourceId, Int.MAX_VALUE) },
                    { it.value.priority },
                    { it.index },
                ),
            ).map { it.value }
    }

    companion object {
        const val ID: Long = 6969L
        private const val MAX_CHAPTER_SOURCE_CACHE_SIZE = 10_000
    }
}
