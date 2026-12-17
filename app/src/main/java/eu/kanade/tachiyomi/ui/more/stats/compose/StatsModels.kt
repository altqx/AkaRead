package eu.kanade.tachiyomi.ui.more.stats.compose

import android.graphics.drawable.Drawable

data class StatsOverviewUiState(
    val showDetailsButton: Boolean = false,
    val showStatusDistribution: Boolean = false,
    val showScoreDistribution: Boolean = false,
    val totalManga: Int = 0,
    val totalChapters: Int = 0,
    val chaptersRead: Int = 0,
    val meanScoreText: String = "",
    val showMeanScoreStar: Boolean = false,
    val trackedManga: Int = 0,
    val globalUpdateManga: Int = 0,
    val chaptersDownloaded: Int = 0,
    val readDurationText: String = "",
    val readDurationTooltip: String? = null,
    val localManga: Int = 0,
    val totalTags: Int = 0,
    val sourcesCount: Int = 0,
    val trackersCount: Int = 0,
    val statusDistribution: List<StatsBarUi> = emptyList(),
    val scoreDistribution: List<StatsBarUi> = emptyList(),
)

data class StatsBarUi(
    val label: String,
    val value: Float = 0f,
    val valueText: String = "",
    val colorArgb: Int? = null,
    val dayIndex: Int? = null,
    val selected: Boolean = false,
)

enum class StatsFilterKind {
    STAT,
    CATEGORY,
    SOURCE,
    STATUS,
    SERIES_TYPE,
    LANGUAGE,
}

data class StatsFilterChipUi(
    val kind: StatsFilterKind,
    val label: String,
    val active: Boolean = false,
    val iconRes: Int? = null,
)

data class StatsDateRowUi(
    val dateText: String,
    val totalDurationText: String,
)

data class StatsDetailsItemUi(
    val id: Long? = null,
    val label: String = "",
    val clickLabel: String? = null,
    val subLabel: String? = null,
    val colorArgb: Int? = null,
    val rankText: String? = null,
    val iconRes: Int? = null,
    val iconBgColorArgb: Int? = null,
    val iconDrawable: Drawable? = null,
    val showMeanScore: Boolean = false,
    val meanScoreText: String = "",
    val showStar: Boolean = false,
    val showData: Boolean = true,
    val countText: String = "",
    val countPercentageText: String = "",
    val progressText: String = "",
    val progressPercentageText: String = "",
    val readDurationText: String = "",
)

data class StatsDetailsUiState(
    val isLoading: Boolean = true,
    val hasNoData: Boolean = false,
    val chips: List<StatsFilterChipUi> = emptyList(),
    val showClearFilters: Boolean = false,
    val showSort: Boolean = false,
    val sortText: String = "",
    val chartBars: List<StatsBarUi>? = null,
    val chartBarsClickable: Boolean = false,
    val dateRow: StatsDateRowUi? = null,
    val items: List<StatsDetailsItemUi> = emptyList(),
    val scrollResetToken: Int = 0,
)
