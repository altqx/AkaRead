package app.akaread.ui.manga.compose

import android.content.Context
import androidx.compose.ui.graphics.Color
import app.akaread.R
import app.akaread.data.download.model.Download
import app.akaread.presentation.manga.ChapterAccessUiState
import app.akaread.presentation.manga.ChapterDownloadUiState
import app.akaread.presentation.manga.ChapterUiState
import app.akaread.presentation.manga.DescriptionMarkdownParser
import app.akaread.presentation.manga.MangaCoverMenuConfig
import app.akaread.presentation.manga.MangaDetailsHeaderUiState
import app.akaread.presentation.manga.MangaDetailsUiState
import app.akaread.presentation.manga.MangaTagMenuConfig
import app.akaread.presentation.manga.MangaTextMenuConfig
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

        return MangaDetailsUiState(
            header =
                MangaDetailsHeaderUiState(
                    coverModel = manga,
                    backdropModel = manga,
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
                    description = descriptionText(context, presenter, descriptionExpanded),
                    descriptionRaw =
                        presenter.manga.description
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() },
                    renderDescriptionImages = presenter.preferences.renderDescriptionImages().get(),
                    descriptionLabel = context.getString(R.string.about_this_, manga.seriesType(context)),
                    notes = manga.notes,
                    genres = manga.genres,
                    accentColor = accentColor,
                ),
            chapters = chapters,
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
