package app.akaread.ui.manga.compose

import android.content.Context
import androidx.compose.ui.graphics.Color
import app.akaread.R
import app.akaread.data.download.model.Download
import app.akaread.data.image.coil.SourceImage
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
import app.akaread.ui.reader.viewer.ChapterGap
import app.akaread.util.chapter.ChapterUtil
import app.akaread.util.chapter.formatScheduledUnlock
import app.akaread.util.isLocal
import app.akaread.util.lang.relativeDayDifference
import app.akaread.util.manga.ReleaseScheduleFormatter
import app.akaread.util.system.clipboardHasImage
import java.text.DateFormat
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.time.Clock

object MangaDetailsUiMapper {
    fun visibleChapters(
        presenter: MangaDetailsPresenter,
        query: String,
    ): List<ChapterItem> = visibleChapters(presenter.chapters, query)

    fun visibleChapters(
        chapters: List<ChapterItem>,
        query: String,
    ): List<ChapterItem> =
        if (query.isBlank()) {
            chapters
        } else {
            chapters.filter {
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
        clipboardHasImage: Boolean? = null,
    ): MangaDetailsUiState =
        buildWithSnapshot(
            context = context,
            presenter = presenter,
            accentArgb = accentArgb,
            selectedChapterIds = selectedChapterIds,
            query = query,
            descriptionExpanded = descriptionExpanded,
            isRefreshing = isRefreshing,
            errorMessage = errorMessage,
            scrollOffsetPx = scrollOffsetPx,
            collapsedProgress = collapsedProgress,
            canSearchLocal = canSearchLocal,
            clipboardHasImage = clipboardHasImage,
            chaptersSnapshot = presenter.chapters,
            missingChaptersSnapshot = presenter.missingChapters,
        )

    internal fun buildWithSnapshot(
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
        clipboardHasImage: Boolean? = null,
        chaptersSnapshot: List<ChapterItem> = presenter.chapters,
        missingChaptersSnapshot: List<ChapterGap> = presenter.missingChapters,
    ): MangaDetailsUiState {
        val manga = presenter.manga
        val locked = presenter.headerItem.isLocked
        val visible = visibleChapters(chaptersSnapshot, query)
        val showMissingWarnings = presenter.preferences.showChapterMissingWarnings().get()
        val showChapterThumbnails = manga.showChapterThumbnails(presenter.preferences)
        val hideChapterTitle = manga.hideChapterTitle(presenter.preferences)
        val isLocalManga = manga.isLocal()
        val hasMultipleChapterLanguages = presenter.availableChapterLanguages.size > 1
        val sourceLang =
            normalizeLanguageTag(presenter.source.language)
                ?.takeUnless { it == "mul" || it == "und" }
                ?: normalizeLanguageTag(manga.language)
        val viewsLabel = context.getString(R.string.manga_stats_views)
        val likesLabel = context.getString(R.string.manga_stats_likes)
        val gapsByPosition =
            if (query.isEmpty() && showMissingWarnings && missingChaptersSnapshot.isNotEmpty()) {
                missingChaptersSnapshot.associateBy { it.position }
            } else {
                emptyMap()
            }

        val now = Clock.System.now()
        val relativeDays = presenter.preferences.relativeTime().get()
        val zoneId = ZoneId.systemDefault()
        val today = java.time.Instant.ofEpochMilli(now.toEpochMilliseconds()).atZone(zoneId).toLocalDate()
        val dateFormatter =
            ChapterDateFormatter(
                relativeDays = relativeDays,
                dateFormat = presenter.preferences.dateFormat(),
                zoneId = zoneId,
                today = today,
                todayText = if (relativeDays > 0) context.getString(R.string.relative_time_today) else null,
                formatUpcoming = { days ->
                    context.resources.getQuantityString(R.plurals.upcoming_relative_time, days, days)
                },
                formatPast = { days ->
                    context.resources.getQuantityString(R.plurals.relative_time, days, days)
                },
            )
        val numberFormat =
            DecimalFormat(
                "#.###",
                DecimalFormatSymbols().apply { decimalSeparator = '.' },
            )
        val hasSelected = selectedChapterIds.isNotEmpty()
        var anySelected = false

        val chapters =
            ArrayList<ChapterUiState>(visible.size).apply {
                for (visibleIndex in visible.indices) {
                    val item = visible[visibleIndex]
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
                                            formatScheduledUnlock(context, access.unlockAt, now, zoneId),
                                        )
                                    } else {
                                        ChapterAccessUiState.Open
                                    }
                            }
                        }
                    val isRestricted =
                        contentAccess is ChapterAccessUiState.Locked ||
                            contentAccess is ChapterAccessUiState.Scheduled
                    val gap = if (gapsByPosition.isNotEmpty()) gapsByPosition[visibleIndex] else null
                    val isSelected = hasSelected && item.id != null && item.id in selectedChapterIds
                    if (isSelected) anySelected = true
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
                    val scanlatorText = chapter.scanlator?.takeIf { it.isNotBlank() }
                    val subtitle =
                        when {
                            pagesText != null && scanlatorText != null -> "$pagesText • $scanlatorText"
                            pagesText != null -> pagesText
                            else -> scanlatorText
                        }
                    val preferredTitle =
                        if (hideChapterTitle) {
                            formatPreferredChapterNumber(chapter, numberFormat)?.let {
                                context.getString(R.string.chapter_, it)
                            } ?: chapter.name
                        } else {
                            chapter.name
                        }
                    val displayTitle =
                        preferredTitle.ifBlank {
                            formatPreferredChapterNumber(chapter, numberFormat)?.let {
                                context.getString(R.string.chapter_, it)
                            } ?: chapter.name
                        }
                    val thumbnail = chapter.thumbnail
                    val thumbnailUrl =
                        thumbnail?.url?.takeIf { it.isNotBlank() }
                            ?: chapter.thumbnail_url?.takeIf { it.isNotBlank() }
                    val thumbnailModel =
                        if (showChapterThumbnails && thumbnailUrl != null) {
                            SourceImage(thumbnailUrl, manga.source)
                        } else {
                            null
                        }
                    val thumbnailAspectRatio =
                        thumbnail?.aspectRatio?.toFloat()?.takeIf { it.isFinite() && it > 0f } ?: 1f
                    val volumeLabel =
                        if (itemLocked) {
                            null
                        } else {
                            formatChapterVolumeLabel(chapter.volume, displayTitle)
                        }
                    val languageTag =
                        if (itemLocked) {
                            null
                        } else {
                            formatChapterLanguageTag(
                                chapterLanguage = chapter.language,
                                sourceLanguage = sourceLang,
                                hasMultipleChapterLanguages = hasMultipleChapterLanguages,
                            )
                        }
                    val note = if (itemLocked) null else chapter.note?.trim()?.takeIf { it.isNotEmpty() }
                    val statsText =
                        if (itemLocked) {
                            null
                        } else {
                            formatChapterStats(
                                stats = chapter.stats,
                                viewsLabel = viewsLabel,
                                likesLabel = likesLabel,
                            )
                        }

                    add(
                        ChapterUiState(
                            id = item.id ?: chapter.hashCode().toLong(),
                            title = displayTitle,
                            dateText = dateFormatter.format(chapter.date_upload),
                            subtitleText = subtitle,
                            thumbnailModel = thumbnailModel,
                            thumbnailAspectRatio = thumbnailAspectRatio,
                            showThumbnail = showChapterThumbnails,
                            volumeLabel = volumeLabel,
                            languageTag = languageTag,
                            note = note,
                            statsText = statsText,
                            selected = isSelected,
                            bookmarked = chapter.bookmark && !itemLocked,
                            hasMusic = chapter.hasMusic,
                            contentAccess = contentAccess,
                            read = chapter.read && !itemLocked,
                            downloadState = downloadState,
                            downloadProgress = downloadProgress,
                            enabled = true,
                            showDownloadButton = !isLocalManga && !itemLocked && !isRestricted,
                            missingGap = gap != null,
                            missingGapText =
                                gap?.let {
                                    context.resources.getQuantityString(R.plurals.missing_chapters, it.count, it.count)
                                },
                        ),
                    )
                }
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
        val bannerModel = manga.banner?.takeIf { it.isNotBlank() }?.let { SourceImage(it, manga.source) }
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
                    bannerModel = bannerModel,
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
                    languageBadgeText =
                        formatMangaLanguages(
                            language = manga.language,
                            originalLanguage = manga.originalLanguage,
                            originalLabel = context.getString(R.string.original_language_label),
                        ),
                    statsText =
                        formatMangaStats(
                            stats = manga.stats,
                            followersLabel = context.getString(R.string.manga_stats_followers),
                            viewsLabel = viewsLabel,
                            likesLabel = likesLabel,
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
            chaptersTitleText = chaptersTitleText(context, chaptersSnapshot.size, missingChaptersSnapshot, showMissingWarnings),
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
            showShareButton = !isLocalManga,
            showEditButton = manga.favorite && !presenter.isLockedFromSearch,
            showNotesButton = manga.id != null && !presenter.isLockedFromSearch,
            showWebViewButton = presenter.source is HttpSource && !isLocalManga,
            showDiscussionsButton = presenter.preferences.showChapterDiscussions().get() && !presenter.isLockedFromSearch,
            startReadingText =
                if (chaptersSnapshot.isEmpty() || locked || query.isNotEmpty()) {
                    null
                } else {
                    startReadingText(context, presenter)
                },
            descriptionExpanded = descriptionExpanded,
            scrollOffsetPx = scrollOffsetPx,
            collapsedProgress = collapsedProgress,
            coverMenuConfig =
                MangaCoverMenuConfig(
                    canPaste = manga.favorite && (clipboardHasImage ?: context.clipboardHasImage()),
                    canEdit = manga.favorite && !presenter.isLockedFromSearch,
                ),
            textMenuConfig = MangaTextMenuConfig(canSearchLocal = canSearchLocal),
            tagMenuConfig =
                MangaTagMenuConfig(
                    sourceName = presenter.source.name,
                    canSearchSource = presenter.source is CatalogueSource,
                    canSearchLocal = canSearchLocal,
                ),
            selectionMode = anySelected,
        )
    }

    private fun formatPreferredChapterNumber(
        chapter: SChapter,
        decimalFormat: DecimalFormat,
    ): String? {
        val rawNumber = chapter.number?.trim()?.takeIf(String::isNotEmpty)
        if (rawNumber != null) {
            val defaultFloatFormatted =
                chapter.chapter_number.takeIf { it >= 0f }?.let { value ->
                    if (value == value.toLong().toFloat()) value.toLong().toString() else value.toString()
                }
            if (chapter.chapter_number < 0f || rawNumber != defaultFloatFormatted) {
                return rawNumber
            }
        }
        return chapter.chapter_number.takeIf { it >= 0f }?.let { decimalFormat.format(it.toDouble()) }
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
        count: Int,
        missingChapters: List<ChapterGap>,
        showMissingWarnings: Boolean,
    ): String {
        val base = context.resources.getQuantityString(R.plurals.chapters_plural, count, count)
        val missingCount =
            missingChapters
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
        val number =
            ChapterUtil.preferredChapterNumberLabel(nextChapter)?.takeUnless {
                nextChapter.chapter_number == 0f && it == "0"
            }
        return if (number != null) {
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

private fun normalizeLanguageTag(tag: String?): String? =
    tag?.trim()?.takeIf(String::isNotEmpty)?.replace('_', '-')?.lowercase(Locale.ROOT)

fun formatLanguageDisplayName(
    tag: String,
    displayLocale: Locale = Locale.getDefault(),
): String {
    val normalized = tag.trim().replace('_', '-')
    if (normalized.isEmpty()) return ""
    val locale = Locale.forLanguageTag(normalized)
    val displayName = locale.getDisplayName(displayLocale).trim()
    return if (
        displayName.isNotEmpty() &&
        !displayName.equals(normalized, ignoreCase = true) &&
        !displayName.equals("und", ignoreCase = true)
    ) {
        displayName.replaceFirstChar { it.titlecase(displayLocale) }
    } else {
        normalized.uppercase(Locale.ROOT)
    }
}

fun formatMangaLanguages(
    language: String?,
    originalLanguage: String?,
    originalLabel: String = "Original",
    displayLocale: Locale = Locale.getDefault(),
): String? {
    val normLang = normalizeLanguageTag(language)
    val normOrig = normalizeLanguageTag(originalLanguage)
    val langName = normLang?.let { formatLanguageDisplayName(it, displayLocale) }
    val origName = normOrig?.let { formatLanguageDisplayName(it, displayLocale) }
    return when {
        langName != null && origName != null && normLang != normOrig -> "$langName • $originalLabel: $origName"
        langName != null -> langName
        origName != null -> "$originalLabel: $origName"
        else -> null
    }
}

internal class ChapterDateFormatter(
    private val relativeDays: Int,
    private val dateFormat: DateFormat,
    private val zoneId: ZoneId,
    private val today: LocalDate,
    private val todayText: String?,
    private val formatUpcoming: (Int) -> String,
    private val formatPast: (Int) -> String,
) {
    private val reusableDate = Date()
    private val minRelativeEpochMillis: Long =
        if (relativeDays > 0) {
            today.minusDays((relativeDays - 1).toLong()).atStartOfDay(zoneId).toInstant().toEpochMilli()
        } else {
            Long.MAX_VALUE
        }
    private val maxRelativeEpochMillis: Long =
        if (relativeDays > 0) {
            today.plusDays(relativeDays.toLong()).atStartOfDay(zoneId).toInstant().toEpochMilli()
        } else {
            Long.MIN_VALUE
        }

    fun format(dateUpload: Long): String? {
        if (dateUpload <= 0L) return null
        if (relativeDays > 0 && dateUpload >= minRelativeEpochMillis && dateUpload < maxRelativeEpochMillis) {
            val targetDate = java.time.Instant.ofEpochMilli(dateUpload).atZone(zoneId).toLocalDate()
            val dayDiff = relativeDayDifference(targetDate, today, relativeDays)
            if (dayDiff != null) {
                return when {
                    dayDiff < 0 -> formatUpcoming((-dayDiff).toInt())
                    dayDiff == 0L -> todayText ?: formatPast(0)
                    else -> formatPast(dayDiff.toInt())
                }
            }
        }
        reusableDate.time = dateUpload
        return dateFormat.format(reusableDate)
    }
}

fun formatChapterVolumeLabel(
    volume: String?,
    displayedTitle: String,
): String? {
    val raw = volume?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val alreadyInTitle =
        if (raw.startsWith("vol", ignoreCase = true) || raw.startsWith("v.", ignoreCase = true)) {
            displayedTitle.contains(raw, ignoreCase = true)
        } else {
            containsVolumeTokenInTitle(displayedTitle, raw)
        }
    if (alreadyInTitle) return null
    return if (raw.first().isDigit()) "Vol. $raw" else raw
}

private fun isAsciiWordChar(c: Char): Boolean = (c in 'a'..'z') || (c in 'A'..'Z') || (c in '0'..'9') || c == '_'

private fun isRegexWhitespace(c: Char): Boolean =
    c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\u000C' || c == '\r'

private fun matchesVolumeAfterPrefix(
    title: String,
    prefixEnd: Int,
    raw: String,
): Boolean {
    val titleLen = title.length
    var q = prefixEnd
    while (q < titleLen && isRegexWhitespace(title[q])) q++
    val rawLen = raw.length
    if (q + rawLen > titleLen) return false
    if (!title.regionMatches(q, raw, 0, rawLen, ignoreCase = true)) return false
    val end = q + rawLen
    val prevIsWord = isAsciiWordChar(title[end - 1])
    val nextIsWord = end < titleLen && isAsciiWordChar(title[end])
    return prevIsWord != nextIsWord
}

private fun containsVolumeTokenInTitle(
    title: String,
    raw: String,
): Boolean {
    val titleLen = title.length
    val maxStart = titleLen - 3 - raw.length
    if (maxStart < 0) return false
    var i = 0
    while (i <= maxStart) {
        val c = title[i]
        if ((c == 'v' || c == 'V') && (i == 0 || !isAsciiWordChar(title[i - 1]))) {
            if (title.regionMatches(i, "vol", 0, 3, ignoreCase = true)) {
                if (i + 6 <= titleLen &&
                    title.regionMatches(i + 3, "ume", 0, 3, ignoreCase = true) &&
                    matchesVolumeAfterPrefix(title, i + 6, raw)
                ) {
                    return true
                }
                if (i + 4 <= titleLen &&
                    title[i + 3] == '.' &&
                    matchesVolumeAfterPrefix(title, i + 4, raw)
                ) {
                    return true
                }
                if (matchesVolumeAfterPrefix(title, i + 3, raw)) {
                    return true
                }
            }
        }
        i++
    }
    return false
}

fun formatChapterLanguageTag(
    chapterLanguage: String?,
    sourceLanguage: String?,
    hasMultipleChapterLanguages: Boolean,
): String? {
    val raw = chapterLanguage?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val normChapter = normalizeLanguageTag(raw) ?: return null
    val normSource = normalizeLanguageTag(sourceLanguage)
    val differsFromSource =
        normSource == null ||
            (normChapter != normSource && !normChapter.startsWith("$normSource-"))
    return if (hasMultipleChapterLanguages || differsFromSource) {
        raw.replace('_', '-').uppercase(Locale.ROOT)
    } else {
        null
    }
}

fun formatChapterStats(
    stats: SChapter.Stats,
    viewsLabel: String = "views",
    likesLabel: String = "likes",
): String? {
    val parts =
        buildList {
            stats.views?.takeIf { it >= 0L }?.let { add("${formatCompactCount(it)} $viewsLabel") }
            stats.likes?.takeIf { it >= 0L }?.let { add("${formatCompactCount(it)} $likesLabel") }
        }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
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
