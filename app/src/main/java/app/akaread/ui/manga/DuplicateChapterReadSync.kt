package app.akaread.ui.manga

import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.merged.MergedSeriesManager
import app.akaread.util.chapter.ScanlatorPriorityEngine

internal fun syncDuplicateChapterReadProgress(
    db: DatabaseHelper,
    mergedSeriesManager: MergedSeriesManager,
    manga: Manga,
    updatedChapters: List<Chapter>,
): List<Chapter> {
    val peerChapters = db.getChapters(manga).executeAsBlocking().toMutableList()
    val mergedConfig = mergedSeriesManager.findConfigContaining(manga.url, manga.source)
    if (mergedConfig != null && mergedConfig.settings.syncReadAcrossMerged) {
        val linkedTargets =
            buildList {
                add(mergedConfig.primaryUrl to mergedConfig.primarySourceId)
                mergedConfig.references.forEach { add(it.url to it.sourceId) }
            }
        linkedTargets.forEach { (url, sourceId) ->
            if (url == manga.url && sourceId == manga.source) return@forEach
            val linkedManga = db.getManga(url, sourceId).executeAsBlocking() ?: return@forEach
            peerChapters += db.getChapters(linkedManga).executeAsBlocking()
        }
    }
    val syncedDuplicates =
        ScanlatorPriorityEngine.syncReadFlagsAcrossDuplicates(
            updatedChapters = updatedChapters,
            allSeriesChapters = peerChapters,
        )
    if (syncedDuplicates.isNotEmpty()) {
        db.updateChaptersProgress(syncedDuplicates).executeAsBlocking()
    }
    return syncedDuplicates
}
