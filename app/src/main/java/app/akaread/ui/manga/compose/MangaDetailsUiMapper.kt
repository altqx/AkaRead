package app.akaread.ui.manga.compose

import android.content.Context
import androidx.compose.ui.graphics.Color
import app.akaread.R
import app.akaread.data.download.model.Download
import app.akaread.presentation.manga.ChapterAccessUiState
import app.akaread.presentation.manga.ChapterDownloadUiState
import app.akaread.presentation.manga.ChapterUiState
import app.akaread.presentation.manga.ContentRatingSeverity
import app.akaread.presentation.manga.DescriptionMarkdownParser
import app.akaread.presentation.manga.MangaCoverMenuConfig
import app.akaread.presentation.manga.MangaDetailsHeaderUiState
import app.akaread.presentation.manga.MangaDetailsUiState
import app.akaread.presentation.manga.MangaTagMenuConfig
import app.akaread.presentation.manga.MangaTextMenuConfig
import app.akaread.presentation.manga.RelatedMangaCardUiState
import app.akaread.presentation.manga.RelatedMangaSectionState
import eu.kanade.tachiyomi.source.CatalogueSource
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.source.nameBasedOnEnabledLanguages
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.manga.MangaDetailsPresenter
import app.akaread.ui.manga.chapter.ChapterItem
import app.akaread.util.chapter.ChapterUtil
import app.akaread.util.chapter.ChapterUtil.Companion.preferredChapterName
import app.akaread.util.chapter.formatScheduledUnlock
import app.akaread.util.isLocal
import app.akaread.util.manga.ReleaseScheduleFormatter
import app.akaread.util.system.clipboardHasImage
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.time.Clock

object MangaDetailsUiMapper {
    private val decimalFormat =
        DecimalFormat(
            "#.###",
            DecimalFormatSymbols().apply { decimalSeparator = '.' },
        )

    fun visibleChapters(
        presenter: MangaDetailsPresenter,
        query: String,
    ): List<ChapterItem> =
        if (query.isBlank()) {
            presenter.chapters
        } else {
            presenter.chapters.filter {
                it.name.contains(query, true) || it.scanlator?.contains(query, true) == true
            }
        }

    fun downloadStateFor(
        item: ChapterItem,
        checked: Boolean = false,
    ): Pair<ChapterDownloadUiState, Float> {
        if (checked) return ChapterDownloadUiState.Checked to 0f
        return when (item.status) {
            Download.State.NOT_DOWNLOADED -> ChapterDownloadUiState.NotDownloaded to 0f
            Download.State.QUEUE -> ChapterDownloadUiState.Queued to 0f
            Download.State.DOWNLOADING -> ChapterDownloadUiState.Downloading to item.progress / 100f
            Download.State.DOWNLOADED -> ChapterDownloadUiState.Downloaded to 0f
            Download.State.ERROR -> ChapterDownloadUiState.Error to 0f
            Download.State.PENDING -> ChapterDownloadUiState.Pending to 0f
            Download.State.CHECKED -> ChapterDownloadUiState.Checked to 0f
        }
    }

    fun build(
        context: Context,
        presenter: MangaDetailsPresenter,
        accentArgb: Int?,
        selectedChapterIds: Set<Long>,
        query: String,
        descriptionExpanded: Boolean,
        isRefreshing: Boolean,
        errorMessage: String?,
        scrollOffsetPx: Float,
        collapsedProgress: Float,
        canSearchLocal: Boolean = true,
    ): MangaDetailsUiState {
        val manga = presenter.manga
        val locked = presenter.headerItem.isLocked
        val visible = visibleChapters(presenter, query)
        val showMissingWarnings = presenter.preferences.showChapterMissingWarnings().get()
        val showChapterThumbnails = manga.showChapterThumbnails
        val gapsByPosition =
            if (query.isEmpty() && showMissingWarnings) {
                presenter.missingChapters.associateBy { it.position }
            } else {
                emptyMap()
            }

        val now = Clock.System.now()
        val chapters =
            visible.mapIndexed { visibleIndex, item ->
                val chapter = item.chapter
                val itemLocked = item.isLocked
                val contentAccess =
                    if (itemLocked) {
                        ChapterAccessUiState.Open
                    } else {
                        when (val access = chapter.contentAccess) {
                            SChapter.ContentAccess.Open -> ChapterAccessUiState.Open
                            SChapter.ContentAccess.Unlocked -> ChapterAccessUiState.Unlocked
                            SChapter.ContentAccess.Locked -> ChapterAccessUiState.Locked
                            is SChapter.ContentAccess.Scheduled ->
                                if (access.unlockAt > now) {
                                    ChapterAccessUiState.Scheduled(
                                        formatScheduledUnlock(context, access.unlockAt, now),
                                    )
                                } else {
                                    ChapterAccessUiState.Open
                                }
                        }
                    }
                val isRestricted =
                    contentAccess is ChapterAccessUiState.Locked ||
                        contentAccess is ChapterAccessUiState.Scheduled
                val gap = if (query.isEmpty() && showMissingWarnings) gapsByPosition[visibleIndex] else null
                val isSelected = item.id != null && item.id in selectedChapterIds
                val (downloadState, downloadProgress) =
                    downloadStateFor(item, checked = isSelected)
                val pagesText =
                    if (!chapter.read && chapter.last_page_read > 0 && !itemLocked) {
                        context.getString(
                            R.string.page_x_of_y,
                            chapter.last_page_read + 1,
                            chapter.pages_left + chapter.last_page_read,
                        )
                    } else {
                        null
                    }
                val subtitle =
                    listOfNotNull(
                        pagesText,
                        chapter.scanlator?.takeIf { it.isNotBlank() },
                    ).joinToString(" • ").takeIf { it.isNotEmpty() }

                ChapterUiState(
                    id = item.id ?: chapter.hashCode().toLong(),
                    title = chapter.preferredChapterName(context, manga, presenter.preferences),
                    dateText = ChapterUtil.relativeDate(chapter, context, presenter.preferences),
                    subtitleText = subtitle,
                    thumbnailUrl = chapter.thumbnail_url,
                    showThumbnail = showChapterThumbnails,
                    selected = isSelected,
                    bookmarked = chapter.bookmark && !itemLocked,
                    hasMusic = chapter.hasMusic,
                    contentAccess = contentAccess,
                    read = chapter.read && !itemLocked,
                    downloadState = downloadState,
                    downloadProgress = downloadProgress,
                    enabled = true,
                    showDownloadButton = !manga.isLocal() && !itemLocked && !isRestricted,
                    missingGap = gap != null,
                    missingGapText =
                        gap?.let {
                            context.resources.getQuantityString(R.plurals.missing_chapters, it.count, it.count)
                        },
                )
            }

        val filtersText = presenter.currentFilters()
        val emptyMessage =
            if (chapters.isEmpty() && !presenter.isLoading) {
                when {
                    query.isNotBlank() -> context.getString(R.string.no_results_found)
                    !filtersText.isNullOrBlank() || presenter.allChapters.isNotEmpty() ->
                        context.getString(R.string.no_matches_for_filters_short)
                    else -> context.getString(R.string.chapter_not_found)
                }
            } else {
                null
            }

        val accentColor = accentArgb?.let { Color(it) }
        val bannerHeaders =
            runCatching {
                (presenter.source as? HttpSource)
                    ?.headers
                    ?.toMultimap()
                    ?.mapValues { it.value.joinToString(", ") }
            }.getOrNull().orEmpty()
        val (contentRatingLabel, contentRatingSeverity) =
            when (manga.contentRating) {
                SManga.ContentRating.SUGGESTIVE ->
                    context.getString(R.string.content_rating_suggestive) to ContentRatingSeverity.Suggestive
                SManga.ContentRating.EROTICA ->
                    context.getString(R.string.content_rating_erotica) to ContentRatingSeverity.Mature
                SManga.ContentRating.PORNOGRAPHIC ->
                    context.getString(R.string.content_rating_adult) to ContentRatingSeverity.Explicit
                SManga.ContentRating.SAFE, null -> null to ContentRatingSeverity.None
            }
        val relatedState =
            when (val related = presenter.relatedState) {
                MangaDetailsPresenter.RelatedLoadState.Hidden -> RelatedMangaSectionState.Hidden
                MangaDetailsPresenter.RelatedLoadState.Loading -> RelatedMangaSectionState.Loading
                is MangaDetailsPresenter.RelatedLoadState.Loaded ->
                    RelatedMangaSectionState.Loaded(
                        related.items.map { entry ->
                            RelatedMangaCardUiState(
                                url = entry.sourceManga.url,
                                title = entry.displayManga.title,
                                thumbnailUrl = entry.displayManga.thumbnail_url,
                                mangaModel = entry.displayManga,
                                inLibrary = entry.inLibrary,
                            )
                        },
                    )
            }

        return MangaDetailsUiState(
            header =
                MangaDetailsHeaderUiState(
                    coverModel = manga,
                    backdropModel = manga,
                    bannerUrl = manga.banner?.takeIf { it.isNotBlank() },
                    bannerHeaders = bannerHeaders,
                    title = manga.title,
                    author = manga.author?.trim(),
                    artist = if (manga.hasSameAuthorAndArtist) null else manga.artist?.trim(),
                    sourceText = sourceText(context, presenter),
                    statusText =
                        if (manga.status == 0) {
                            null
                        } else {
                            context.getString(
                                when (manga.status) {
                                    SManga.ONGOING -> R.string.ongoing
                                    SManga.COMPLETED -> R.string.completed
                                    SManga.LICENSED -> R.string.licensed
                                    SManga.PUBLISHING_FINISHED -> R.string.publishing_finished
                                    SManga.CANCELLED -> R.string.cancelled
                                    SManga.ON_HIATUS -> R.string.on_hiatus
                                    SManga.DROPPED -> R.string.dropped
                                    SManga.UPCOMING -> R.string.upcoming
                                    else -> R.string.unknown_status
                                },
                            )
                        },
                    nextUpdateText =
                        if (manga.favorite) {
                            ReleaseScheduleFormatter.formatNextUpdateBadge(
                                context = context,
                                nextUpdate = manga.next_update,
                                fetchInterval = manga.fetch_interval,
                            )
                        } else {
                            null
                        },
                    ratingText = manga.rating?.let(::formatMangaRating),
                    contentRatingLabel = contentRatingLabel,
                    contentRatingSeverity = contentRatingSeverity,
                    statsText =
                        formatMangaStats(
                            stats = manga.stats,
                            followersLabel = context.getString(R.string.manga_stats_followers),
                            viewsLabel = context.getString(R.string.manga_stats_views),
                            likesLabel = context.getString(R.string.manga_stats_likes),
                        ),
                    description = descriptionText(context, presenter, descriptionExpanded),
                    descriptionRaw =
                        presenter.manga.description
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() },
                    renderDescriptionImages = presenter.preferences.renderDescriptionImages().get(),
                    descriptionLabel = context.getString(R.string.about_this_, manga.seriesType(context)),
                    notes = manga.notes,
                    altTitles =
                        manga.altTitles
                            .map(String::trim)
                            .filter(String::isNotEmpty)
                            .distinct(),
                    extraInfo =
                        manga.extraInfo.mapNotNull { info ->
                            val key = info.key.trim()
                            val value = info.value.trim()
                            if (key.isNotEmpty() && value.isNotEmpty()) key to value else null
                        },
                    externalLinks =
                        manga.externalLinks.mapNotNull { link ->
                            val name = link.name.trim()
                            val url = link.url.trim()
                            if (name.isNotEmpty() && url.isNotEmpty()) name to url else null
                        },
                    genres = manga.genres,
                    accentColor = accentColor,
                ),
            chapters = chapters,
            relatedState = relatedState,
            chaptersTitleText = chaptersTitleText(context, presenter, showMissingWarnings),
            filtersText = filtersText,
            isLoading = presenter.isLoading,
            isRefreshing = isRefreshing,
            errorMessage = errorMessage,
            emptyMessage = emptyMessage,
            isFavorite = manga.favorite,
            hasCustomCover = presenter.hasCustomCover(),
            isLocked = locked,
            isTracked = presenter.isTracked() && !locked,
            showTrackButton = presenter.hasTrackers(),
            showShareButton = !manga.isLocal(),
            showEditButton = manga.favorite && !presenter.isLockedFromSearch,
            showNotesButton = manga.id != null && !presenter.isLockedFromSearch,
            showWebViewButton = presenter.source is HttpSource && !manga.isLocal(),
            startReadingText =
                if (presenter.chapters.isEmpty() || locked || query.isNotEmpty()) {
                    null
                } else {
                    startReadingText(context, presenter)
                },
            descriptionExpanded = descriptionExpanded,
            scrollOffsetPx = scrollOffsetPx,
            collapsedProgress = collapsedProgress,
            coverMenuConfig =
                MangaCoverMenuConfig(
                    canPaste = manga.favorite && context.clipboardHasImage(),
                    canEdit = manga.favorite && !presenter.isLockedFromSearch,
                ),
            textMenuConfig = MangaTextMenuConfig(canSearchLocal = canSearchLocal),
            tagMenuConfig =
                MangaTagMenuConfig(
                    sourceName = presenter.source.name,
                    canSearchSource = presenter.source is CatalogueSource,
                    canSearchLocal = canSearchLocal,
                ),
            selectionMode = chapters.any { it.selected },
        )
    }

    private fun sourceText(
        context: Context,
        presenter: MangaDetailsPresenter,
    ): String {
        val enabledLanguages = presenter.preferences.enabledLanguages().get()
        val base = presenter.source.nameBasedOnEnabledLanguages(enabledLanguages)
        return if (presenter.source is SourceManager.StubSource &&
            presenter.source.name != presenter.source.id.toString()
        ) {
            "$base (${context.getString(R.string.source_not_installed)})"
        } else {
            base
        }
    }

    private fun descriptionText(
        context: Context,
        presenter: MangaDetailsPresenter,
        expanded: Boolean,
    ): String {
        val desc = presenter.manga.description
        return when {
            desc.isNullOrBlank() -> context.getString(R.string.no_description)
            expanded -> desc.trim()
            else -> DescriptionMarkdownParser.toPlainText(desc).ifEmpty { desc.trim() }
        }
    }

    private fun chaptersTitleText(
        context: Context,
        presenter: MangaDetailsPresenter,
        showMissingWarnings: Boolean,
    ): String {
        val count = presenter.chapters.size
        val base = context.resources.getQuantityString(R.plurals.chapters_plural, count, count)
        val missingCount =
            presenter.missingChapters
                .sumOf { it.count.toLong() }
                .coerceAtMost(Int.MAX_VALUE.toLong())
                .toInt()
        if (missingCount <= 0 || !showMissingWarnings) return base
        return "$base (${context.getString(R.string.missing_chapters_count, missingCount)})"
    }

    private fun startReadingText(
        context: Context,
        presenter: MangaDetailsPresenter,
    ): String {
        val nextChapter = presenter.getNextUnreadChapter()
        if (nextChapter == null) return context.getString(R.string.all_chapters_read)
        val number = decimalFormat.format(nextChapter.chapter_number.toDouble())
        return if (nextChapter.chapter_number > 0) {
            context.getString(
                if (nextChapter.last_page_read > 0) {
                    R.string.continue_reading_chapter_
                } else {
                    R.string.start_reading_chapter_
                },
                number,
            )
        } else {
            context.getString(
                if (nextChapter.last_page_read > 0) {
                    R.string.continue_reading
                } else {
                    R.string.start_reading
                },
            )
        }
    }
}

fun formatCompactCount(count: Long): String {
    val safe = count.coerceAtLeast(0L)
    if (safe < 1_000L) return safe.toString()
    val thousands = (safe / 100.0).roundToLong() / 10.0
    if (thousands < 1_000.0) return formatScaledNumber(thousands, "K")
    val millions = (safe / 100_000.0).roundToLong() / 10.0
    if (millions < 1_000.0) return formatScaledNumber(millions, "M")
    val billions = (safe / 100_000_000.0).roundToLong() / 10.0
    return formatScaledNumber(billions, "B")
}

private fun formatScaledNumber(
    value: Double,
    suffix: String,
): String =
    if (value % 1.0 == 0.0) {
        "${value.toLong()}$suffix"
    } else {
        String.format(Locale.US, "%.1f%s", value, suffix)
    }

fun formatMangaRating(rating: SManga.Rating): String? {
    if (!rating.value.isFinite() || !rating.scale.isFinite() || rating.scale <= 0.0 || rating.value < 0.0) {
        return null
    }
    val valueText = formatDecimalScore(rating.value)
    val scaleText = formatDecimalScore(rating.scale)
    val countSuffix =
        rating.count
            ?.takeIf { it > 0L }
            ?.let { " (${formatCompactCount(it)})" }
            .orEmpty()
    return "$valueText/$scaleText$countSuffix"
}

private fun formatDecimalScore(value: Double): String {
    val rounded = (value * 10.0).roundToLong() / 10.0
    return if (rounded % 1.0 == 0.0) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}

fun formatMangaStats(
    stats: SManga.Stats,
    followersLabel: String = "followers",
    viewsLabel: String = "views",
    likesLabel: String = "likes",
): String? {
    val parts =
        buildList {
            stats.followers?.takeIf { it >= 0L }?.let { add("${formatCompactCount(it)} $followersLabel") }
            stats.views?.takeIf { it >= 0L }?.let { add("${formatCompactCount(it)} $viewsLabel") }
            stats.likes?.takeIf { it >= 0L }?.let { add("${formatCompactCount(it)} $likesLabel") }
        }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}
