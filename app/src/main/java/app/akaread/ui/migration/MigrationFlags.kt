package app.akaread.ui.migration

import android.content.Context
import app.akaread.R
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadManager
import app.akaread.data.library.CustomMangaManager
import app.akaread.di.fromAppGraph

object MigrationFlags {
    internal const val CHAPTERS = 0b00001
    internal const val CATEGORIES = 0b00010
    internal const val TRACK = 0b00100
    internal const val CUSTOM_MANGA_INFO = 0b01000
    internal const val REMOVE_DOWNLOAD = 0b10000
    internal const val NOTES = 0b100000

    const val DEFAULT = CHAPTERS or CATEGORIES or TRACK or CUSTOM_MANGA_INFO or NOTES

    private val coverCache: CoverCache by fromAppGraph { it.coverCache }
    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }
    private val customMangaManager: CustomMangaManager by fromAppGraph { it.customMangaManager }
    private val downloadManager: DownloadManager by fromAppGraph { it.downloadManager }

    val titles
        get() =
            arrayOf(
                R.string.chapters,
                R.string.categories,
                R.string.tracking,
                R.string.custom_manga_info,
                R.string.delete_downloads_after_migration,
                R.string.notes,
            )
    val flags get() = arrayOf(CHAPTERS, CATEGORIES, TRACK, CUSTOM_MANGA_INFO, REMOVE_DOWNLOAD, NOTES)

    private fun normalize(value: Int): Int = if (value == Int.MAX_VALUE) DEFAULT else value

    fun hasChapters(value: Int): Boolean = normalize(value) and CHAPTERS != 0

    fun hasCategories(value: Int): Boolean = normalize(value) and CATEGORIES != 0

    fun hasTracks(value: Int): Boolean = normalize(value) and TRACK != 0

    fun hasCustomMangaInfo(value: Int): Boolean = normalize(value) and CUSTOM_MANGA_INFO != 0

    fun hasRemoveDownload(value: Int): Boolean = normalize(value) and REMOVE_DOWNLOAD != 0

    fun hasNotes(value: Int): Boolean = normalize(value) and NOTES != 0

    fun getEnabledFlags(value: Int): List<Boolean> {
        val normalized = normalize(value)
        return flags.map { flag -> normalized and flag != 0 }
    }

    fun getFlagsFromPositions(
        positions: Array<Boolean>,
        manga: Manga?,
    ): Int {
        val flags = flags(manga)
        return positions.foldIndexed(0) { index, accumulated, enabled ->
            accumulated or (if (enabled) flags[index] else 0)
        }
    }

    fun getFlagsFromPositions(positions: Array<Boolean>): Int =
        positions.foldIndexed(0) { index, accumulated, enabled ->
            val flag = flags.getOrNull(index) ?: 0
            accumulated or (if (enabled) flag else 0)
        }

    fun flags(manga: Manga?): Array<Int> {
        val flags = arrayOf(CHAPTERS, CATEGORIES).toMutableList()
        if (manga != null) {
            if (db.getTracks(manga).executeAsBlocking().isNotEmpty()) {
                flags.add(TRACK)
            }

            if (coverCache.getCustomCoverFile(manga).exists() || customMangaManager.getManga(manga) != null) {
                flags.add(CUSTOM_MANGA_INFO)
            }

            if (downloadManager.getDownloadCount(manga) > 0) {
                flags.add(REMOVE_DOWNLOAD)
            }

            if (manga.notes.isNotBlank()) {
                flags.add(NOTES)
            }
        }
        return flags.toTypedArray()
    }

    internal fun titleForFlag(flag: Int): Int =
        when (flag) {
            CHAPTERS -> R.string.chapters
            CATEGORIES -> R.string.categories
            TRACK -> R.string.tracking
            CUSTOM_MANGA_INFO -> R.string.custom_manga_info
            REMOVE_DOWNLOAD -> R.string.delete_downloads_after_migration
            NOTES -> R.string.notes
            else -> 0
        }

    fun titles(
        context: Context,
        manga: Manga?,
    ): Array<String> = flags(manga).map { context.getString(titleForFlag(it)) }.toTypedArray()
}
