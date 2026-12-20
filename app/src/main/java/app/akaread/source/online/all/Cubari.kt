package app.akaread.source.online.all

import android.net.Uri
import app.akaread.R
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.source.model.SChapter
import app.akaread.source.model.toChapter
import app.akaread.source.online.DelegatedHttpSource
import app.akaread.util.system.executeOnIO
import app.akaread.di.AppGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.util.Locale

class Cubari : DelegatedHttpSource() {
    override val domainName: String = "cubari"

    override fun canOpenUrl(uri: Uri): Boolean = true

    override fun chapterUrl(uri: Uri): String? = null

    override fun pageNumber(uri: Uri): Int? = uri.pathSegments.getOrNull(4)?.toIntOrNull()

    override suspend fun fetchMangaFromChapterUrl(uri: Uri): Triple<Chapter, Manga, List<SChapter>>? {
        val cubariType = uri.pathSegments.getOrNull(1)?.lowercase(Locale.ROOT) ?: return null
        val cubariPath = uri.pathSegments.getOrNull(2) ?: return null
        val chapterNumber =
            uri.pathSegments
                .getOrNull(3)
                ?.replace("-", ".")
                ?.toFloatOrNull() ?: return null
        val sourceId = delegate?.id ?: return null
        val mangaUrl = "/read/$cubariType/$cubariPath"
        return withContext(Dispatchers.IO) {
            val deferredManga =
                async {
                    db.getManga(mangaUrl, sourceId).executeAsBlocking() ?: getMangaInfo(mangaUrl)
                }
            val deferredChapters =
                async {
                    db.getManga(mangaUrl, sourceId).executeAsBlocking()?.let { manga ->
                        val chapters = db.getChapters(manga).executeOnIO()
                        val chapter = findChapter(chapters, cubariType, chapterNumber)
                        if (chapter != null) {
                            return@async chapters
                        }
                    }
                    getChapters(mangaUrl)
                }
            val manga = deferredManga.await()
            val chapters = deferredChapters.await()
            val context = AppGraph.get().preferencesHelper.context
            val trueChapter =
                findChapter(chapters, cubariType, chapterNumber)?.toChapter()
                    ?: error(
                        context.getString(R.string.chapter_not_found),
                    )
            if (manga != null) {
                Triple(trueChapter, manga, chapters.orEmpty())
            } else {
                null
            }
        }
    }

    fun findChapter(
        chapters: List<SChapter>?,
        cubariType: String,
        chapterNumber: Float,
    ): SChapter? =
        when (cubariType) {
            "imgur" -> chapters?.firstOrNull()
            else -> chapters?.find { it.chapter_number == chapterNumber }
        }
}
