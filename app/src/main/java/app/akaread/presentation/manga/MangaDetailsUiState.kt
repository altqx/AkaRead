package app.akaread.presentation.manga

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import app.akaread.util.system.hueShiftedTo

enum class ChapterDownloadUiState {
    NotDownloaded,
    Queued,
    Downloading,
    Downloaded,
    Error,
    Pending,
    Checked,
}

@Immutable
data class ChapterDownloadProgress(
    val state: ChapterDownloadUiState,
    val progress: Float,
)

@Stable
class ChapterDownloadStateHolder {
    private val states = HashMap<Long, MutableState<ChapterDownloadProgress>>()

    fun stateFor(
        chapterId: Long,
        fallbackState: ChapterDownloadUiState,
        fallbackProgress: Float,
    ): ChapterDownloadProgress =
        states
            .getOrPut(chapterId) {
                mutableStateOf(ChapterDownloadProgress(fallbackState, fallbackProgress))
            }.value

    fun update(
        chapterId: Long,
        state: ChapterDownloadUiState,
        progress: Float,
    ) {
        val next = ChapterDownloadProgress(state, progress)
        val existing = states[chapterId]
        if (existing != null) {
            if (existing.value != next) {
                existing.value = next
            }
        } else {
            states[chapterId] = mutableStateOf(next)
        }
    }

    fun syncVisible(resolve: (Long) -> ChapterDownloadProgress?) {
        val iter = states.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            val next = resolve(entry.key)
            if (next != null) {
                if (entry.value.value != next) {
                    entry.value.value = next
                }
            } else {
                iter.remove()
            }
        }
    }

    fun clear() {
        states.clear()
    }
}

@Stable
class ChapterSelectionStateHolder {
    var selectionMode: Boolean by mutableStateOf(false)
        private set

    private var activeSelectedIds: Set<Long> = emptySet()
    private val rowStates = HashMap<Long, MutableState<Boolean>>()

    fun isSelected(chapterId: Long): Boolean =
        rowStates
            .getOrPut(chapterId) {
                mutableStateOf(chapterId in activeSelectedIds)
            }.value

    fun updateSelection(nextSelectedIds: Set<Long>) {
        val prev = activeSelectedIds
        activeSelectedIds = nextSelectedIds
        selectionMode = nextSelectedIds.isNotEmpty()
        if (rowStates.isEmpty()) return
        if (prev.size + nextSelectedIds.size < rowStates.size) {
            for (id in prev) {
                if (id !in nextSelectedIds) {
                    rowStates[id]?.let { if (it.value) it.value = false }
                }
            }
            for (id in nextSelectedIds) {
                if (id !in prev) {
                    rowStates[id]?.let { if (!it.value) it.value = true }
                }
            }
        } else {
            for ((id, state) in rowStates) {
                val selected = id in nextSelectedIds
                if (state.value != selected) {
                    state.value = selected
                }
            }
        }
    }

    fun clear() {
        activeSelectedIds = emptySet()
        selectionMode = false
        rowStates.clear()
    }
}

@Immutable
sealed interface ChapterAccessUiState {
    data object Open : ChapterAccessUiState

    data object Unlocked : ChapterAccessUiState

    data object Locked : ChapterAccessUiState

    @Immutable
    data class Scheduled(
        val unlockLabel: String,
    ) : ChapterAccessUiState
}

enum class ChapterDownloadMenuAction {
    START_NOW,
    DELETE,
    CANCEL,
}

enum class TagMenuAction {
    COPY,
    SEARCH_LOCAL,
    SEARCH_SOURCE,
    SEARCH_GLOBAL,
    SELECT_ALL,
}

enum class CoverMenuAction {
    COPY,
    PASTE,
    EDIT,
}

enum class TextMenuAction {
    COPY,
    SEARCH_LOCAL,
    SEARCH_GLOBAL,
}

@Immutable
data class MangaTagMenuConfig(
    val sourceName: String? = null,
    val canSearchSource: Boolean = false,
    val canSearchLocal: Boolean = true,
)

@Immutable
data class MangaCoverMenuConfig(
    val canPaste: Boolean = false,
    val canEdit: Boolean = false,
)

@Immutable
data class MangaTextMenuConfig(
    val canSearchLocal: Boolean = true,
)

@Immutable
data class ChapterUiState(
    val id: Long,
    val title: String,
    val dateText: String? = null,
    val subtitleText: String? = null,
    val thumbnailModel: Any? = null,
    val thumbnailAspectRatio: Float = 1f,
    val showThumbnail: Boolean = false,
    val volumeLabel: String? = null,
    val languageTag: String? = null,
    val note: String? = null,
    val statsText: String? = null,
    val selected: Boolean = false,
    val bookmarked: Boolean = false,
    val hasMusic: Boolean = false,
    val contentAccess: ChapterAccessUiState = ChapterAccessUiState.Open,
    val read: Boolean = false,
    val downloadState: ChapterDownloadUiState = ChapterDownloadUiState.NotDownloaded,
    val downloadProgress: Float = 0f,
    val enabled: Boolean = true,
    val showDownloadButton: Boolean = true,
    val missingGap: Boolean = false,
    val missingGapText: String? = null,
)

enum class ContentRatingSeverity {
    None,
    Suggestive,
    Mature,
    Explicit,
}

@Immutable
data class RelatedMangaCardUiState(
    val url: String,
    val title: String,
    val thumbnailUrl: String?,
    val mangaModel: Any?,
    val inLibrary: Boolean = false,
)

@Immutable
sealed interface RelatedMangaSectionState {
    data object Hidden : RelatedMangaSectionState

    data object Loading : RelatedMangaSectionState

    @Immutable
    data class Loaded(
        val items: List<RelatedMangaCardUiState>,
    ) : RelatedMangaSectionState
}

@Immutable
data class MangaDetailsHeaderUiState(
    val coverModel: Any?,
    val backdropModel: Any? = coverModel,
    val bannerModel: Any? = null,
    val title: String,
    val author: String? = null,
    val artist: String? = null,
    val sourceText: String? = null,
    val statusText: String? = null,
    val nextUpdateText: String? = null,
    val ratingText: String? = null,
    val contentRatingLabel: String? = null,
    val contentRatingSeverity: ContentRatingSeverity = ContentRatingSeverity.None,
    val languageBadgeText: String? = null,
    val statsText: String? = null,
    val description: String? = null,
    val descriptionRaw: String? = null,
    val renderDescriptionImages: Boolean = true,
    val descriptionLabel: String? = null,
    val notes: String = "",
    val altTitles: List<String> = emptyList(),
    val extraInfo: List<Pair<String, String>> = emptyList(),
    val externalLinks: List<Pair<String, String>> = emptyList(),
    val genres: List<String> = emptyList(),
    val accentColor: Color? = null,
)

@Immutable
data class MangaDetailsUiState(
    val header: MangaDetailsHeaderUiState,
    val chapters: List<ChapterUiState> = emptyList(),
    val relatedState: RelatedMangaSectionState = RelatedMangaSectionState.Hidden,
    val chaptersTitleText: String? = null,
    val filtersText: String? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val emptyMessage: String? = null,
    val isFavorite: Boolean = false,
    val hasCustomCover: Boolean = false,
    val isLocked: Boolean = false,
    val isTracked: Boolean = false,
    val showTrackButton: Boolean = true,
    val showShareButton: Boolean = true,
    val showEditButton: Boolean = false,
    val showNotesButton: Boolean = false,
    val showWebViewButton: Boolean = false,
    val showDiscussionsButton: Boolean = false,
    val startReadingText: String? = null,
    val descriptionExpanded: Boolean = false,
    val scrollOffsetPx: Float = 0f,
    val collapsedProgress: Float = 0f,
    val coverMenuConfig: MangaCoverMenuConfig = MangaCoverMenuConfig(),
    val textMenuConfig: MangaTextMenuConfig = MangaTextMenuConfig(),
    val tagMenuConfig: MangaTagMenuConfig = MangaTagMenuConfig(),
    val selectionMode: Boolean = false,
)

internal fun Color.hueShiftedToAccent(accent: Color?): Color =
    if (accent == null) {
        this
    } else {
        Color(toArgb().hueShiftedTo(accent.toArgb()))
    }

internal fun Color.contentColorForBackground(): Color = if (luminance() > 0.45f) Color(0xFF1C1B1F) else Color.White
