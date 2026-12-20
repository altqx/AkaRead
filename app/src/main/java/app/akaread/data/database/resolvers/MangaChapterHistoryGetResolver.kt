package app.akaread.data.database.resolvers

import android.database.Cursor
import com.pushtorefresh.storio.sqlite.operations.get.DefaultGetResolver
import app.akaread.data.database.mappers.ChapterGetResolver
import app.akaread.data.database.mappers.HistoryGetResolver
import app.akaread.data.database.mappers.MangaGetResolver
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.HistoryImpl
import app.akaread.data.database.models.MangaChapterHistory
import app.akaread.data.database.tables.ChapterTable
import app.akaread.data.database.tables.HistoryTable

class MangaChapterHistoryGetResolver : DefaultGetResolver<MangaChapterHistory>() {
    companion object {
        val INSTANCE = MangaChapterHistoryGetResolver()
    }

    /**
     * Manga get resolver
     */
    private val mangaGetResolver = MangaGetResolver()

    /**
     * Chapter get resolver
     */
    private val chapterResolver = ChapterGetResolver()

    /**
     * History get resolver
     */
    private val historyGetResolver = HistoryGetResolver()

    /**
     * Map correct objects from cursor result
     */
    override fun mapFromCursor(cursor: Cursor): MangaChapterHistory {
        // Get manga object
        val manga = mangaGetResolver.mapFromCursor(cursor)

        // Get chapter object
        val chapter =
            if (!cursor.isNull(cursor.getColumnIndex(ChapterTable.COL_MANGA_ID))) {
                chapterResolver.mapFromCursor(cursor)
            } else {
                ChapterImpl()
            }

        // Get history object
        val history =
            if (!cursor.isNull(cursor.getColumnIndex(HistoryTable.COL_ID))) {
                historyGetResolver.mapFromCursor(cursor)
            } else {
                HistoryImpl().apply {
                    last_read =
                        try {
                            cursor.getLong(cursor.getColumnIndex(HistoryTable.COL_LAST_READ))
                        } catch (e: Exception) {
                            0L
                        }
                }
            }

        // Make certain column conflicts are dealt with
        if (chapter.id != null) {
            manga.id = chapter.manga_id
            manga.url = cursor.getString(cursor.getColumnIndex("mangaUrl"))
            val chapterUrlIndex = cursor.getColumnIndex("chapterUrl")
            if (chapterUrlIndex >= 0) {
                chapter.url = cursor.getString(chapterUrlIndex)
            }
        }
        if (history.id != null) chapter.id = history.chapter_id

        // Return result
        return MangaChapterHistory(manga, chapter, history)
    }
}
