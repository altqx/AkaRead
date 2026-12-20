package app.akaread.ui.source.browse.compose

import androidx.compose.runtime.Immutable

@Immutable
data class BrowseMangaUi(
    val id: Long,
    val title: String,
    val url: String = "",
    val coverModel: Any? = null,
    val isFavorite: Boolean = false,
    val isDuplicateInLibrary: Boolean = false,
)

@Immutable
data class BrowseSourceUiState(
    val items: List<BrowseMangaUi> = emptyList(),
    val isListMode: Boolean = false,
    val libraryLayoutType: Int = 2,
    val gridSize: Float = 1f,
    val portraitColumns: Int = 0,
    val landscapeColumns: Int = 0,
    val outlineOnCovers: Boolean = true,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val showRetryAction: Boolean = false,
    val showOpenInWebViewAction: Boolean = false,
    val showLocalSourceHelpAction: Boolean = false,
    val showFloatingBar: Boolean = false,
    val showLatestButton: Boolean = false,
    val showFilterButton: Boolean = false,
    val popularChecked: Boolean = true,
    val latestChecked: Boolean = false,
    val filterChecked: Boolean = false,
    val scrollResetToken: Int = 0,
    val scrollRestoreToken: Int = 0,
    val scrollRestoreIndex: Int = 0,
)
