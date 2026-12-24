package app.akaread.presentation.recents

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import app.akaread.R
import app.akaread.presentation.manga.ChapterAccessUiState
import app.akaread.presentation.manga.ChapterDownloadUiState
import app.akaread.ui.recents.UpNextEntry
import app.akaread.ui.recents.UpdatesFilterState

enum class RecentsViewTab(
    @StringRes val labelRes: Int,
    val mainValue: Int,
) {
    GroupedAll(R.string.grouped, 0),
    UngroupedAll(R.string.all, 1),
    History(R.string.history, 2),
    Updates(R.string.updates, 3),
    ;

    val isAll get() = this == GroupedAll || this == UngroupedAll
    val isHistory get() = this == History
    val isUpdates get() = this == Updates

    companion object {
        fun fromMainValue(value: Int?) = entries.firstOrNull { it.mainValue == value } ?: GroupedAll

        fun fromLegacy(type: app.akaread.ui.recents.RecentsViewType) = fromMainValue(type.mainValue)
    }
}

enum class RecentsSectionType {
    ContinueReading,
    NewChapters,
    NewlyAdded,
    Date,
}

@Immutable
data class RecentChapterUiState(
    val id: Long,
    val coverModel: Any?,
    val titleText: String,
    val mangaId: Long? = null,
    val subtitleText: String? = null,
    val timestampText: String? = null,
    val read: Boolean = false,
    val bookmarked: Boolean = false,
    val selected: Boolean = false,
    val downloadState: ChapterDownloadUiState? = null,
    val downloadProgress: Float = 0f,
    val showDownloadButton: Boolean = downloadState != null,
    val extraChapters: List<RecentChapterUiState> = emptyList(),
    val extraChaptersExpanded: Boolean = false,
    val showRemoveHistory: Boolean = false,
    val smallCover: Boolean = false,
    val isPlaceholder: Boolean = false,
    val isFavorite: Boolean = true,
    val chapterThumbnailModel: Any? = null,
    val chapterThumbnailAspectRatio: Float = 1f,
    val hasMusic: Boolean = false,
    val contentAccess: ChapterAccessUiState = ChapterAccessUiState.Open,
) {
    val key: String get() = "${mangaId ?: 0L}-$id"

    val showExpandToggle: Boolean get() = extraChapters.isNotEmpty()
}

fun shouldShowInlineAddToLibrary(
    item: RecentChapterUiState,
    viewType: RecentsViewTab,
    selectionMode: Boolean,
): Boolean =
    !selectionMode &&
        !item.isPlaceholder &&
        item.mangaId != null &&
        !item.isFavorite &&
        (viewType.isHistory || viewType.isAll)

@Immutable
data class RecentsSectionUiState(
    val id: String,
    val headerText: String? = null,
    val type: RecentsSectionType = RecentsSectionType.Date,
    val footerText: String? = null,
    val items: List<RecentChapterUiState> = emptyList(),
)

@Immutable
data class DownloadUiState(
    val id: Long,
    val mangaTitle: String,
    val chapterTitle: String,
    val progress: Float? = null,
    val progressText: String? = null,
    val status: ChapterDownloadUiState = ChapterDownloadUiState.Queued,
    val mangaId: Long = 0L,
    val sourceId: Long = 0L,
    val sourceName: String = "",
)

@Immutable
data class RecentsUiState(
    val viewType: RecentsViewTab = RecentsViewTab.GroupedAll,
    val sections: List<RecentsSectionUiState> = emptyList(),
    val items: List<RecentChapterUiState> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val emptyMessage: String? = null,
    val errorMessage: String? = null,
    val lastUpdatedText: String? = null,
    val downloadsSheetVisible: Boolean = false,
    val downloads: List<DownloadUiState> = emptyList(),
    val downloadsPaused: Boolean = false,
    val isIndexingDownloads: Boolean = false,
    val upcomingSheetVisible: Boolean = false,
    val upcomingGroups: List<UpcomingDateGroupUiState> = emptyList(),
    val upcomingDueCount: Int = 0,
    val updatesFilter: UpdatesFilterState = UpdatesFilterState.DEFAULT,
    val updatesFilterSheetVisible: Boolean = false,
    val selectionMode: Boolean = false,
    val upNextEntries: List<UpNextEntry> = emptyList(),
)
