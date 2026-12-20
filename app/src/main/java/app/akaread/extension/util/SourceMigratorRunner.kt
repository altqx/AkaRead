package app.akaread.extension.util

import android.content.Context
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.History
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaCategory
import app.akaread.data.database.models.MangaImpl
import app.akaread.data.database.models.Track
import app.akaread.data.download.DownloadManager
import app.akaread.data.download.DownloadProvider
import app.akaread.data.library.CustomMangaManager
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.fromAppGraph
import app.akaread.extension.model.Extension
import app.akaread.source.SourceManager
import app.akaread.util.chapter.ChapterUtil
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceMigrator
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

internal data class ValidatedMigrator(
    val migrator: SourceMigrator,
    val validFromSourceIds: Set<Long>,
    val eligibleSourceIds: Set<Long>,
)

internal data class SourcePreferencesSnapshot(
    val hiddenSources: Set<String>,
    val pinnedCatalogues: Set<String>,
    val lastUsedSources: Set<String>,
    val lastUsedCatalogueSource: Long,
)

internal data class ChapterMergePlan(
    val updatedExistingChapters: List<Chapter>,
    val chaptersToMove: List<Chapter>,
    val historiesToUpsert: List<History>,
)

internal fun isMangaEligibleForMigrator(
    mangaSourceId: Long,
    mangaMigratorVersion: Int,
    migratorSourceId: Long,
    migratorVersion: Int,
): Boolean = mangaSourceId != migratorSourceId || mangaMigratorVersion < migratorVersion

internal fun validateAndOrderMigrators(
    extensionSourceIds: Set<Long>,
    otherInstalledSourceIds: Set<Long>,
    migrators: List<SourceMigrator>,
): List<ValidatedMigrator> =
    migrators
        .asSequence()
        .filter { it.sourceId in extensionSourceIds && it.version > 0 }
        .map { migrator ->
            val validFrom =
                migrator.fromSourceIds.filterTo(LinkedHashSet()) { it !in otherInstalledSourceIds }
            val eligible =
                LinkedHashSet<Long>(validFrom.size + 1).apply {
                    addAll(validFrom)
                    add(migrator.sourceId)
                }
            ValidatedMigrator(
                migrator = migrator,
                validFromSourceIds = validFrom,
                eligibleSourceIds = eligible,
            )
        }.sortedBy { it.migrator.version }
        .toList()

internal fun computeUnambiguousSourceRemaps(
    validatedMigrators: List<ValidatedMigrator>,
    allInstalledSourceIds: Set<Long>,
): Map<Long, Long> {
    val targetsByFromId = LinkedHashMap<Long, MutableSet<Long>>()
    for (validated in validatedMigrators) {
        val targetId = validated.migrator.sourceId
        for (fromId in validated.validFromSourceIds) {
            if (fromId !in allInstalledSourceIds) {
                targetsByFromId.getOrPut(fromId) { LinkedHashSet() }.add(targetId)
            }
        }
    }
    val remaps = LinkedHashMap<Long, Long>()
    for ((fromId, targets) in targetsByFromId) {
        if (targets.size == 1) {
            remaps[fromId] = targets.first()
        }
    }
    return remaps
}

internal fun remapSourcePreferences(
    snapshot: SourcePreferencesSnapshot,
    sourceIdRemaps: Map<Long, Long>,
): SourcePreferencesSnapshot {
    if (sourceIdRemaps.isEmpty()) return snapshot

    val stringRemaps = sourceIdRemaps.entries.associate { (from, to) -> from.toString() to to.toString() }
    val hiddenSources = snapshot.hiddenSources.mapTo(LinkedHashSet()) { stringRemaps[it] ?: it }
    val pinnedCatalogues = snapshot.pinnedCatalogues.mapTo(LinkedHashSet()) { stringRemaps[it] ?: it }
    val lastUsedCatalogueSource =
        sourceIdRemaps[snapshot.lastUsedCatalogueSource] ?: snapshot.lastUsedCatalogueSource
    val lastUsedSources = remapLastUsedSources(snapshot.lastUsedSources, stringRemaps)

    return SourcePreferencesSnapshot(
        hiddenSources = hiddenSources,
        pinnedCatalogues = pinnedCatalogues,
        lastUsedSources = lastUsedSources,
        lastUsedCatalogueSource = lastUsedCatalogueSource,
    )
}

private fun remapLastUsedSources(
    entries: Set<String>,
    stringRemaps: Map<String, String>,
): Set<String> {
    if (entries.isEmpty()) return entries

    val bestTimestampById = LinkedHashMap<String, Pair<Long, String>>()
    val otherEntries = LinkedHashSet<String>()
    for (entry in entries) {
        val colonIndex = entry.indexOf(':')
        if (colonIndex > 0) {
            val rawId = entry.substring(0, colonIndex)
            val timestampPart = entry.substring(colonIndex + 1)
            val mappedId = stringRemaps[rawId] ?: rawId
            val timestamp = timestampPart.toLongOrNull()
            if (timestamp != null) {
                val existing = bestTimestampById[mappedId]
                if (existing == null || timestamp > existing.first) {
                    bestTimestampById[mappedId] = timestamp to "$mappedId:$timestampPart"
                }
            } else {
                otherEntries.add("$mappedId:$timestampPart")
            }
        } else {
            otherEntries.add(stringRemaps[entry] ?: entry)
        }
    }

    val result = LinkedHashSet<String>(bestTimestampById.size + otherEntries.size)
    bestTimestampById.values.forEach { result.add(it.second) }
    result.addAll(otherEntries)
    return result
}

internal fun resolveChapterMerge(
    existingMangaId: Long,
    existingChapters: List<Chapter>,
    absorbedChapters: List<Chapter>,
    existingHistory: List<History>,
    absorbedHistory: List<History>,
): ChapterMergePlan {
    val existingByUrl = existingChapters.associateBy { it.url }
    val existingByNumber =
        existingChapters
            .filter { it.isRecognizedNumber }
            .associateBy { it.chapter_number }
    val existingHistoryByChapterId = existingHistory.associateBy { it.chapter_id }
    val absorbedHistoryByChapterId = absorbedHistory.associateBy { it.chapter_id }

    val updatedExistingById = LinkedHashMap<Long, Chapter>()
    val chaptersToMove = ArrayList<Chapter>()
    val mergedHistoryByChapterId = LinkedHashMap<Long, History>()

    for (absorbed in absorbedChapters) {
        val matched =
            existingByUrl[absorbed.url]
                ?: absorbed.takeIf { it.isRecognizedNumber }?.let { existingByNumber[it.chapter_number] }

        if (matched != null) {
            val targetId = matched.id
            val readChanged = absorbed.read && !matched.read
            val bookmarkChanged = absorbed.bookmark && !matched.bookmark
            val pageAdvanced = absorbed.last_page_read > matched.last_page_read
            val earlierFetch =
                absorbed.date_fetch > 0L && (matched.date_fetch == 0L || absorbed.date_fetch < matched.date_fetch)
            val mergedThumbnail =
                when {
                    matched.thumbnail == null && absorbed.thumbnail != null -> absorbed.thumbnail
                    matched.thumbnail != null &&
                        absorbed.thumbnail != null &&
                        matched.thumbnail_url == absorbed.thumbnail_url &&
                        matched.thumbnail!!.aspectRatio == 1.0 &&
                        absorbed.thumbnail!!.aspectRatio != 1.0 -> absorbed.thumbnail
                    else -> matched.thumbnail
                }
            val thumbnailChanged = mergedThumbnail != matched.thumbnail
            val volumeChanged = matched.volume.isNullOrBlank() && !absorbed.volume.isNullOrBlank()
            val numberChanged = matched.number.isNullOrBlank() && !absorbed.number.isNullOrBlank()
            val languageChanged = matched.language.isNullOrBlank() && !absorbed.language.isNullOrBlank()
            val noteChanged = matched.note.isNullOrBlank() && !absorbed.note.isNullOrBlank()
            val mergedStats =
                SChapter.Stats(
                    views = matched.stats.views ?: absorbed.stats.views,
                    likes = matched.stats.likes ?: absorbed.stats.likes,
                )
            val statsChanged = mergedStats != matched.stats
            val hasMusicChanged = absorbed.hasMusic && !matched.hasMusic
            val contentAccessChanged =
                matched.contentAccess == SChapter.ContentAccess.Open &&
                    absorbed.contentAccess != SChapter.ContentAccess.Open
            val memoChanged = matched.memo.isEmpty() && absorbed.memo.isNotEmpty()

            if (readChanged ||
                bookmarkChanged ||
                pageAdvanced ||
                earlierFetch ||
                thumbnailChanged ||
                volumeChanged ||
                numberChanged ||
                languageChanged ||
                noteChanged ||
                statsChanged ||
                hasMusicChanged ||
                contentAccessChanged ||
                memoChanged
            ) {
                matched.read = matched.read || absorbed.read
                matched.bookmark = matched.bookmark || absorbed.bookmark
                if (pageAdvanced) {
                    matched.last_page_read = absorbed.last_page_read
                    matched.pages_left = absorbed.pages_left
                }
                if (earlierFetch) {
                    matched.date_fetch = absorbed.date_fetch
                }
                if (thumbnailChanged) {
                    matched.thumbnail = mergedThumbnail
                }
                if (volumeChanged) {
                    matched.volume = absorbed.volume
                }
                if (numberChanged) {
                    matched.number = absorbed.number
                }
                if (languageChanged) {
                    matched.language = absorbed.language
                }
                if (noteChanged) {
                    matched.note = absorbed.note
                }
                if (statsChanged) {
                    matched.stats = mergedStats
                }
                if (hasMusicChanged) {
                    matched.hasMusic = true
                }
                if (contentAccessChanged) {
                    matched.contentAccess = absorbed.contentAccess
                }
                if (memoChanged) {
                    matched.memo = absorbed.memo
                }
                if (targetId != null) {
                    updatedExistingById[targetId] = matched
                }
            }

            val absHistory = absorbed.id?.let { absorbedHistoryByChapterId[it] }
            if (absHistory != null && targetId != null) {
                val baseHistory = mergedHistoryByChapterId[targetId] ?: existingHistoryByChapterId[targetId]
                val merged =
                    History.create(matched).apply {
                        id = baseHistory?.id
                        last_read = maxOf(baseHistory?.last_read ?: 0L, absHistory.last_read)
                        time_read =
                            (baseHistory?.time_read ?: 0L).coerceAtLeast(0L) +
                            absHistory.time_read.coerceAtLeast(0L)
                    }
                mergedHistoryByChapterId[targetId] = merged
            }
        } else {
            absorbed.manga_id = existingMangaId
            chaptersToMove.add(absorbed)
        }
    }

    return ChapterMergePlan(
        updatedExistingChapters = updatedExistingById.values.toList(),
        chaptersToMove = chaptersToMove,
        historiesToUpsert = mergedHistoryByChapterId.values.toList(),
    )
}

internal fun resolveTrackMerge(
    existingMangaId: Long,
    existingTracks: List<Track>,
    absorbedTracks: List<Track>,
): List<Track> {
    val existingBySyncId = existingTracks.associateByTo(LinkedHashMap()) { it.sync_id }
    val tracksToUpsert = LinkedHashMap<Int, Track>()

    for (absorbed in absorbedTracks) {
        val existing = existingBySyncId[absorbed.sync_id]
        if (existing == null) {
            absorbed.id = null
            absorbed.manga_id = existingMangaId
            existingBySyncId[absorbed.sync_id] = absorbed
            tracksToUpsert[absorbed.sync_id] = absorbed
        } else if (absorbed.last_chapter_read > existing.last_chapter_read) {
            existing.media_id = absorbed.media_id
            existing.library_id = absorbed.library_id ?: existing.library_id
            runCatching { absorbed.title }.getOrNull()?.let { existing.title = it }
            existing.last_chapter_read = absorbed.last_chapter_read
            existing.total_chapters = maxOf(existing.total_chapters, absorbed.total_chapters)
            if (absorbed.score > 0f) {
                existing.score = absorbed.score
            }
            if (absorbed.status != 0) {
                existing.status = absorbed.status
            }
            if (absorbed.started_reading_date > 0L) {
                existing.started_reading_date =
                    if (existing.started_reading_date > 0L) {
                        minOf(existing.started_reading_date, absorbed.started_reading_date)
                    } else {
                        absorbed.started_reading_date
                    }
            }
            if (absorbed.finished_reading_date > 0L) {
                existing.finished_reading_date =
                    maxOf(existing.finished_reading_date, absorbed.finished_reading_date)
            }
            if (absorbed.tracking_url.isNotBlank()) {
                existing.tracking_url = absorbed.tracking_url
            }
            existing.private = existing.private || absorbed.private
            tracksToUpsert[existing.sync_id] = existing
        } else if (absorbed.private && !existing.private) {
            existing.private = true
            tracksToUpsert[existing.sync_id] = existing
        }
    }

    return tracksToUpsert.values.toList()
}

internal fun mergeMangaIntoExisting(
    existing: Manga,
    absorbed: Manga,
    migratedSManga: SManga,
    targetVersion: Int,
) {
    existing.favorite = existing.favorite || absorbed.favorite
    existing.date_added =
        when {
            existing.date_added == 0L -> absorbed.date_added
            absorbed.date_added == 0L -> existing.date_added
            else -> minOf(existing.date_added, absorbed.date_added)
        }
    existing.notes =
        when {
            existing.notes.isBlank() -> absorbed.notes
            absorbed.notes.isBlank() || absorbed.notes == existing.notes -> existing.notes
            else -> "${existing.notes}\n\n${absorbed.notes}"
        }
    existing.last_update = maxOf(existing.last_update, absorbed.last_update)

    if (existing.viewer_flags == -1 && absorbed.viewer_flags != -1) {
        existing.viewer_flags = absorbed.viewer_flags
    }
    if (existing.chapter_flags == 0 && absorbed.chapter_flags != 0) {
        existing.chapter_flags = absorbed.chapter_flags
    }
    if (existing.filtered_scanlators == null && absorbed.filtered_scanlators != null) {
        existing.filtered_scanlators = absorbed.filtered_scanlators
    } else if (existing.filtered_scanlators != null && absorbed.filtered_scanlators != null) {
        val mergedScanlators =
            ChapterUtil.getExcludedScanlators(existing.filtered_scanlators) +
                ChapterUtil.getExcludedScanlators(absorbed.filtered_scanlators)
        existing.filtered_scanlators = ChapterUtil.getScanlatorString(mergedScanlators)
    }

    if (existing.originalAuthor.isNullOrBlank()) {
        existing.author = migratedSManga.originalAuthor?.takeIf { it.isNotBlank() } ?: absorbed.originalAuthor
    }
    if (existing.originalArtist.isNullOrBlank()) {
        existing.artist = migratedSManga.originalArtist?.takeIf { it.isNotBlank() } ?: absorbed.originalArtist
    }
    if (existing.originalDescription.isNullOrBlank()) {
        existing.description =
            migratedSManga.originalDescription?.takeIf { it.isNotBlank() } ?: absorbed.originalDescription
    }
    if (existing.originalGenre.isNullOrBlank()) {
        existing.genre = migratedSManga.originalGenre?.takeIf { it.isNotBlank() } ?: absorbed.originalGenre
    }
    if (existing.thumbnail_url.isNullOrBlank()) {
        existing.thumbnail_url =
            migratedSManga.thumbnail_url?.takeIf { it.isNotBlank() } ?: absorbed.thumbnail_url
    }
    if (existing.originalStatus == SManga.UNKNOWN) {
        existing.status =
            migratedSManga.originalStatus.takeIf { it != SManga.UNKNOWN } ?: absorbed.originalStatus
    }
    if (!existing.initialized) {
        existing.initialized = migratedSManga.initialized || absorbed.initialized
    }
    if (existing.memo.isEmpty()) {
        existing.memo = migratedSManga.memo.takeIf { it.isNotEmpty() } ?: absorbed.memo
    }
    if (existing.altTitles.isEmpty()) {
        existing.altTitles = migratedSManga.altTitles.takeIf { it.isNotEmpty() } ?: absorbed.altTitles
    }
    if (existing.banner.isNullOrBlank()) {
        existing.banner = migratedSManga.banner?.takeIf { it.isNotBlank() } ?: absorbed.banner
    }
    if (existing.language.isNullOrBlank()) {
        existing.language = migratedSManga.language?.takeIf { it.isNotBlank() } ?: absorbed.language
    }
    if (existing.originalLanguage.isNullOrBlank()) {
        existing.originalLanguage =
            migratedSManga.originalLanguage?.takeIf { it.isNotBlank() } ?: absorbed.originalLanguage
    }
    if (existing.contentRating == null) {
        existing.contentRating = migratedSManga.contentRating ?: absorbed.contentRating
    }
    if (existing.rating == null) {
        existing.rating = migratedSManga.rating ?: absorbed.rating
    }
    if (existing.externalLinks.isEmpty()) {
        existing.externalLinks =
            migratedSManga.externalLinks.takeIf { it.isNotEmpty() } ?: absorbed.externalLinks
    }
    if (existing.extraInfo.isEmpty()) {
        existing.extraInfo =
            migratedSManga.extraInfo.takeIf { it.isNotEmpty() } ?: absorbed.extraInfo
    }
    if (existing.trackers.isEmpty()) {
        existing.trackers =
            migratedSManga.trackers.takeIf { it.isNotEmpty() } ?: absorbed.trackers
    } else if (migratedSManga.trackers.isNotEmpty() || absorbed.trackers.isNotEmpty()) {
        val mergedTrackers = LinkedHashMap<SManga.Tracker, String>(absorbed.trackers)
        mergedTrackers.putAll(migratedSManga.trackers)
        mergedTrackers.putAll(existing.trackers)
        existing.trackers = mergedTrackers
    }
    if (existing.stats != SManga.Stats() ||
        migratedSManga.stats != SManga.Stats() ||
        absorbed.stats != SManga.Stats()
    ) {
        existing.stats =
            SManga.Stats(
                followers = existing.stats.followers ?: migratedSManga.stats.followers ?: absorbed.stats.followers,
                views = existing.stats.views ?: migratedSManga.stats.views ?: absorbed.stats.views,
                likes = existing.stats.likes ?: migratedSManga.stats.likes ?: absorbed.stats.likes,
            )
    }
    if (existing.readingMode == null) {
        existing.readingMode = migratedSManga.readingMode ?: absorbed.readingMode
    }
    existing.source_migrator_version = maxOf(existing.source_migrator_version, targetVersion)
}

internal class SourceMigratorRunner(
    private val context: Context,
) {
    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }
    private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
    private val downloadManager: DownloadManager by fromAppGraph { it.downloadManager }
    private val customMangaManager: CustomMangaManager by fromAppGraph { it.customMangaManager }
    private val coverCache: CoverCache by fromAppGraph { it.coverCache }
    private val downloadProvider by lazy { DownloadProvider(context) }
    private val mutex = Mutex()

    suspend fun runForExtensions(
        extensions: List<Extension.Installed>,
        allInstalledExtensions: List<Extension.Installed>,
    ) = withContext(Dispatchers.IO) {
        val extensionsWithMigrators = extensions.filter { !it.migratorClassName.isNullOrBlank() }
        if (extensionsWithMigrators.isEmpty()) return@withContext

        mutex.withLock {
            val allInstalledSourceIds =
                allInstalledExtensions.flatMapTo(HashSet()) { ext -> ext.sources.map { it.id } }
            val installedSourcesById =
                allInstalledExtensions.flatMap { it.sources }.associateBy { it.id }
            val allValidated = mutableListOf<ValidatedMigrator>()
            var downloadsMoved = false

            for (ext in extensionsWithMigrators) {
                val rawMigrators = ExtensionLoader.loadMigrators(context, ext)
                if (rawMigrators.isEmpty()) continue

                val extensionSourceIds = ext.sources.mapTo(HashSet()) { it.id }
                val otherInstalledSourceIds =
                    allInstalledExtensions
                        .asSequence()
                        .filter { it.pkgName != ext.pkgName }
                        .flatMap { it.sources.asSequence() }
                        .mapTo(HashSet()) { it.id }

                val validatedMigrators =
                    validateAndOrderMigrators(
                        extensionSourceIds = extensionSourceIds,
                        otherInstalledSourceIds = otherInstalledSourceIds,
                        migrators = rawMigrators,
                    )
                allValidated.addAll(validatedMigrators)

                for (validated in validatedMigrators) {
                    if (runSingleMigrator(validated, installedSourcesById)) {
                        downloadsMoved = true
                    }
                }
            }

            if (allValidated.isNotEmpty()) {
                val remaps = computeUnambiguousSourceRemaps(allValidated, allInstalledSourceIds)
                applySourcePreferenceRemaps(remaps)
            }

            if (downloadsMoved) {
                runCatching { downloadManager.refreshCache() }
                    .onFailure { Timber.e(it, "Failed to refresh download cache after source migration") }
            }
        }
    }

    private suspend fun runSingleMigrator(
        validated: ValidatedMigrator,
        installedSourcesById: Map<Long, Source>,
    ): Boolean {
        val migrator = validated.migrator
        val candidates =
            db
                .getMangasBySources(validated.eligibleSourceIds.toList())
                .executeAsBlocking()
                .filter {
                    isMangaEligibleForMigrator(
                        mangaSourceId = it.source,
                        mangaMigratorVersion = it.source_migrator_version,
                        migratorSourceId = migrator.sourceId,
                        migratorVersion = migrator.version,
                    )
                }
        if (candidates.isEmpty()) return false

        val entries = candidates.map { SourceMigrator.Entry(it.source, it.toOriginalSManga()) }
        val results =
            try {
                migrator.migrate(entries)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Timber.e(
                    e,
                    "SourceMigrator failed for sourceId=%d version=%d",
                    migrator.sourceId,
                    migrator.version,
                )
                return false
            }

        if (results.size != candidates.size) {
            Timber.w(
                "SourceMigrator returned %d results for %d entries (sourceId=%d version=%d)",
                results.size,
                candidates.size,
                migrator.sourceId,
                migrator.version,
            )
            return false
        }

        var downloadsMoved = false
        for (index in candidates.indices) {
            val candidateId = candidates[index].id ?: continue
            val manga = db.getManga(candidateId).executeAsBlocking() ?: continue
            if (!isMangaEligibleForMigrator(
                    mangaSourceId = manga.source,
                    mangaMigratorVersion = manga.source_migrator_version,
                    migratorSourceId = migrator.sourceId,
                    migratorVersion = migrator.version,
                )
            ) {
                continue
            }

            val migratedSManga = results[index]
            if (migratedSManga == null) {
                if (manga.source == migrator.sourceId) {
                    db.updateSourceMigratorVersion(candidateId, migrator.version).executeAsBlocking()
                }
                continue
            }

            val targetUrl =
                runCatching { migratedSManga.url }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
            if (targetUrl == null) {
                Timber.w(
                    "SourceMigrator returned blank url for mangaId=%d (sourceId=%d version=%d)",
                    candidateId,
                    migrator.sourceId,
                    migrator.version,
                )
                continue
            }

            val targetSourceId = migrator.sourceId
            val oldSource = installedSourcesById[manga.source] ?: sourceManager.getOrStub(manga.source)
            val newSource = installedSourcesById[targetSourceId] ?: sourceManager.getOrStub(targetSourceId)
            val existing =
                db
                    .getManga(targetUrl, targetSourceId)
                    .executeAsBlocking()
                    ?.takeIf { it.id != candidateId }

            if (existing == null) {
                if (migrateInPlace(
                        manga = manga,
                        migratedSManga = migratedSManga,
                        targetSourceId = targetSourceId,
                        targetUrl = targetUrl,
                        targetVersion = migrator.version,
                        oldSource = oldSource,
                        newSource = newSource,
                    )
                ) {
                    downloadsMoved = true
                }
            } else {
                if (mergeIntoExisting(
                        absorbed = manga,
                        existing = existing,
                        migratedSManga = migratedSManga,
                        targetVersion = migrator.version,
                        oldSource = oldSource,
                        newSource = newSource,
                    )
                ) {
                    downloadsMoved = true
                }
            }
        }
        return downloadsMoved
    }

    private fun migrateInPlace(
        manga: Manga,
        migratedSManga: SManga,
        targetSourceId: Long,
        targetUrl: String,
        targetVersion: Int,
        oldSource: Source,
        newSource: Source,
    ): Boolean {
        val oldTitle = manga.originalTitle
        val oldDownloadDir = runCatching { downloadProvider.findMangaDir(manga, oldSource) }.getOrNull()
        val migratedTitle =
            runCatching { migratedSManga.originalTitle }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }

        if (manga is MangaImpl) {
            manga.copyFrom(migratedSManga, updateTitle = false)
        } else {
            manga.copyFrom(migratedSManga)
        }
        if (migratedTitle != null) {
            manga.title = migratedTitle
        }
        manga.source = targetSourceId
        manga.url = targetUrl
        manga.source_migrator_version = targetVersion
        db.insertManga(manga).executeAsBlocking()

        if (oldDownloadDir == null) return false
        if (oldSource.toString() == newSource.toString() && oldTitle == manga.originalTitle) {
            return false
        }
        return runCatching {
            moveOrMergeMangaDownloads(
                downloadProvider = downloadProvider,
                oldDir = oldDownloadDir,
                oldSource = oldSource,
                targetManga = manga,
                targetSource = newSource,
            )
        }.onFailure {
            Timber.e(it, "Failed to move downloads for migrated manga %d", manga.id)
        }.getOrDefault(false)
    }

    private fun mergeIntoExisting(
        absorbed: Manga,
        existing: Manga,
        migratedSManga: SManga,
        targetVersion: Int,
        oldSource: Source,
        newSource: Source,
    ): Boolean {
        val absorbedId = absorbed.id ?: return false
        val existingId = existing.id ?: return false
        val oldDownloadDir = runCatching { downloadProvider.findMangaDir(absorbed, oldSource) }.getOrNull()

        db.inTransaction {
            mergeMangaIntoExisting(existing, absorbed, migratedSManga, targetVersion)
            db.insertManga(existing).executeAsBlocking()

            val existingChapters = db.getChapters(existingId).executeAsBlocking()
            val absorbedChapters = db.getChapters(absorbedId).executeAsBlocking()
            val existingHistory = db.getHistoryByMangaId(existingId).executeAsBlocking()
            val absorbedHistory = db.getHistoryByMangaId(absorbedId).executeAsBlocking()
            val chapterPlan =
                resolveChapterMerge(
                    existingMangaId = existingId,
                    existingChapters = existingChapters,
                    absorbedChapters = absorbedChapters,
                    existingHistory = existingHistory,
                    absorbedHistory = absorbedHistory,
                )
            if (chapterPlan.updatedExistingChapters.isNotEmpty()) {
                db.insertChapters(chapterPlan.updatedExistingChapters).executeAsBlocking()
            }
            if (chapterPlan.chaptersToMove.isNotEmpty()) {
                db.insertChapters(chapterPlan.chaptersToMove).executeAsBlocking()
            }
            if (chapterPlan.historiesToUpsert.isNotEmpty()) {
                db.upsertHistoryLastRead(chapterPlan.historiesToUpsert).executeAsBlocking()
            }

            val existingCategoryIds =
                db
                    .getCategoriesForManga(existing)
                    .executeAsBlocking()
                    .mapNotNullTo(HashSet()) { it.id }
            val missingCategories =
                db
                    .getCategoriesForManga(absorbed)
                    .executeAsBlocking()
                    .filter { it.id != null && it.id !in existingCategoryIds }
                    .map { MangaCategory.create(existing, it) }
            if (missingCategories.isNotEmpty()) {
                db.insertMangasCategories(missingCategories).executeAsBlocking()
            }

            val existingTracks = db.getTracks(existingId).executeAsBlocking()
            val absorbedTracks = db.getTracks(absorbedId).executeAsBlocking()
            val tracksToUpsert = resolveTrackMerge(existingId, existingTracks, absorbedTracks)
            if (tracksToUpsert.isNotEmpty()) {
                db.insertTracks(tracksToUpsert).executeAsBlocking()
            }

            db.deleteManga(absorbed).executeAsBlocking()
        }

        runCatching {
            val absorbedCustom = customMangaManager.getCustomInfo(absorbed)
            if (absorbedCustom != null && customMangaManager.getCustomInfo(existing) == null) {
                customMangaManager.saveMangaInfo(absorbedCustom.copy(id = existingId))
            }
        }.onFailure {
            Timber.e(it, "Failed to copy custom manga info from %d to %d", absorbedId, existingId)
        }

        runCatching {
            val absorbedCover = coverCache.getCustomCoverFile(absorbed)
            val existingCover = coverCache.getCustomCoverFile(existing)
            if (absorbedCover.exists() && !existingCover.exists()) {
                absorbedCover.inputStream().use { input ->
                    coverCache.setCustomCoverToCache(existing, input)
                }
            }
        }.onFailure {
            Timber.e(it, "Failed to copy custom cover from %d to %d", absorbedId, existingId)
        }

        if (oldDownloadDir == null) return false
        return runCatching {
            moveOrMergeMangaDownloads(
                downloadProvider = downloadProvider,
                oldDir = oldDownloadDir,
                oldSource = oldSource,
                targetManga = existing,
                targetSource = newSource,
            )
        }.onFailure {
            Timber.e(it, "Failed to merge downloads from %d into %d", absorbedId, existingId)
        }.getOrDefault(false)
    }

    private fun applySourcePreferenceRemaps(remaps: Map<Long, Long>) {
        if (remaps.isEmpty()) return

        val current =
            SourcePreferencesSnapshot(
                hiddenSources = preferences.hiddenSources().get(),
                pinnedCatalogues = preferences.pinnedCatalogues().get(),
                lastUsedSources = preferences.lastUsedSources().get(),
                lastUsedCatalogueSource = preferences.lastUsedCatalogueSource().get(),
            )
        val remapped = remapSourcePreferences(current, remaps)

        if (remapped.hiddenSources != current.hiddenSources) {
            preferences.hiddenSources().set(remapped.hiddenSources)
        }
        if (remapped.pinnedCatalogues != current.pinnedCatalogues) {
            preferences.pinnedCatalogues().set(remapped.pinnedCatalogues)
        }
        if (remapped.lastUsedSources != current.lastUsedSources) {
            preferences.lastUsedSources().set(remapped.lastUsedSources)
        }
        if (remapped.lastUsedCatalogueSource != current.lastUsedCatalogueSource) {
            preferences.lastUsedCatalogueSource().set(remapped.lastUsedCatalogueSource)
        }
    }
}

private fun Manga.toOriginalSManga(): SManga =
    SManga.create().also {
        it.url = url
        it.title = originalTitle
        it.artist = originalArtist
        it.author = originalAuthor
        it.description = originalDescription
        it.genre = originalGenre
        it.altTitles = altTitles
        it.banner = banner
        it.language = language
        it.originalLanguage = originalLanguage
        it.contentRating = contentRating
        it.rating = rating
        it.externalLinks = externalLinks
        it.extraInfo = extraInfo
        it.trackers = trackers
        it.stats = stats
        it.readingMode = readingMode
        it.status = originalStatus
        it.thumbnail_url = thumbnail_url
        it.update_strategy = update_strategy
        it.initialized = initialized
        it.memo = memo
    }

private fun moveOrMergeMangaDownloads(
    downloadProvider: DownloadProvider,
    oldDir: UniFile,
    oldSource: Source,
    targetManga: Manga,
    targetSource: Source,
): Boolean {
    val sameSourceDir = downloadProvider.getSourceDirName(oldSource) == downloadProvider.getSourceDirName(targetSource)
    val existingTargetDir = downloadProvider.findMangaDir(targetManga, targetSource)
    if (existingTargetDir != null && existingTargetDir.uri == oldDir.uri) {
        return false
    }
    if (sameSourceDir && existingTargetDir == null) {
        val newDirName = downloadProvider.getMangaDirName(targetManga)
        if (oldDir.name != newDirName && oldDir.renameTo(newDirName)) {
            return true
        }
    }
    val targetDir = existingTargetDir ?: downloadProvider.getMangaDir(targetManga, targetSource)
    return mergeDownloadDirectories(oldDir, targetDir)
}

private fun mergeDownloadDirectories(
    sourceDir: UniFile,
    targetDir: UniFile,
): Boolean {
    if (sourceDir.uri == targetDir.uri) return false
    var movedAny = false
    for (child in sourceDir.listFiles().orEmpty()) {
        val name = child.name ?: continue
        if (child.isDirectory) {
            val destChild = targetDir.findFile(name) ?: targetDir.createDirectory(name) ?: continue
            if (mergeDownloadDirectories(child, destChild)) {
                movedAny = true
            }
        } else if (child.isFile) {
            val existing = targetDir.findFile(name)
            if (existing != null) {
                child.delete()
                movedAny = true
            } else {
                val destFile = targetDir.createFile(name) ?: continue
                try {
                    child.openInputStream().use { input ->
                        destFile.openOutputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    child.delete()
                    movedAny = true
                } catch (e: Exception) {
                    destFile.delete()
                    Timber.e(e, "Failed to move downloaded file %s", name)
                }
            }
        }
    }
    if (sourceDir.listFiles().orEmpty().isEmpty()) {
        sourceDir.delete()
    }
    return movedAny
}
