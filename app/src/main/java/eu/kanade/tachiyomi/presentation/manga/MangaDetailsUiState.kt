package eu.kanade.tachiyomi.presentation.manga

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import eu.kanade.tachiyomi.util.system.hueShiftedTo

enum class ChapterDownloadUiState {
    NotDownloaded,
    Queued,
    Downloading,
    Downloaded,
    Error,
    Pending,
    Checked,
}

data class ChapterUiState(
    val id: Long,
    val title: String,
    val dateText: String? = null,
    val subtitleText: String? = null,
    val selected: Boolean = false,
    val bookmarked: Boolean = false,
    val read: Boolean = false,
    val downloadState: ChapterDownloadUiState = ChapterDownloadUiState.NotDownloaded,
    val downloadProgress: Float = 0f,
    val enabled: Boolean = true,
    val showDownloadButton: Boolean = true,
    val missingGap: Boolean = false,
    val missingGapText: String? = null,
)

data class MangaDetailsHeaderUiState(
    val coverModel: Any?,
    val backdropModel: Any? = coverModel,
    val title: String,
    val author: String? = null,
    val artist: String? = null,
    val sourceText: String? = null,
    val statusText: String? = null,
    val description: String? = null,
    val descriptionLabel: String? = null,
    val genres: List<String> = emptyList(),
    val accentColor: Color? = null,
)

data class MangaDetailsUiState(
    val header: MangaDetailsHeaderUiState,
    val chapters: List<ChapterUiState> = emptyList(),
    val chaptersTitleText: String? = null,
    val filtersText: String? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val emptyMessage: String? = null,
    val isFavorite: Boolean = false,
    val isLocked: Boolean = false,
    val isTracked: Boolean = false,
    val showTrackButton: Boolean = true,
    val showShareButton: Boolean = true,
    val showEditButton: Boolean = false,
    val showWebViewButton: Boolean = false,
    val startReadingText: String? = null,
    val descriptionExpanded: Boolean = false,
    val scrollOffsetPx: Float = 0f,
    val collapsedProgress: Float = 0f,
)

internal fun Color.hueShiftedToAccent(accent: Color?): Color =
    if (accent == null) {
        this
    } else {
        Color(toArgb().hueShiftedTo(accent.toArgb()))
    }
