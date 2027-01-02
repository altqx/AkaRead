package app.akaread.ui.recents

import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.MangaChapterHistory
import app.akaread.data.download.model.Download
import eu.kanade.tachiyomi.source.model.Page

interface ChapterDownloadState {
    val progress: Int
    var status: Download.State
    var download: Download?
    val isDownloaded: Boolean
}

class ChapterDownloadStateHolder : ChapterDownloadState {
    private var _status: Download.State = Download.State.default

    override val progress: Int
        get() {
            val pages = download?.pages ?: return 0
            return pages.map(Page::progress).average().toInt()
        }

    override var status: Download.State
        get() = download?.status ?: _status
        set(value) {
            _status = value
        }

    @Transient override var download: Download? = null

    override val isDownloaded: Boolean
        get() = status == Download.State.DOWNLOADED
}

class RecentMangaItem(
    val mch: MangaChapterHistory = MangaChapterHistory.createBlank(),
    val chapter: Chapter = ChapterImpl(),
    val header: Any? = null,
) : Chapter by chapter,
    ChapterDownloadState by ChapterDownloadStateHolder() {
    var downloadInfo = listOf<DownloadInfo>()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other is RecentMangaItem) {
            return if (mch.manga.id == null) {
                (header as? RecentMangaHeaderItem)?.recentsType ==
                    (other.header as? RecentMangaHeaderItem)?.recentsType
            } else {
                chapter.id == other.chapter.id
            }
        }
        return false
    }

    override fun hashCode(): Int =
        if (mch.manga.id == null) {
            -((header as? RecentMangaHeaderItem)?.recentsType ?: 0).hashCode()
        } else {
            (chapter.id ?: 0L).hashCode()
        }

    class DownloadInfo : ChapterDownloadState by ChapterDownloadStateHolder() {
        var chapterId: Long? = 0L
    }
}
