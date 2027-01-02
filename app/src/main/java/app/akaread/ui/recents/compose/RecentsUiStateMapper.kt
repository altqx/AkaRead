package app.akaread.ui.recents.compose

import android.content.Context
import app.akaread.R
import app.akaread.data.database.models.ChapterHistory
import app.akaread.data.download.model.Download
import app.akaread.data.image.coil.SourceImage
import app.akaread.data.preference.PreferencesHelper
import app.akaread.presentation.manga.ChapterAccessUiState
import app.akaread.presentation.manga.ChapterDownloadUiState
import app.akaread.presentation.recents.DownloadUiState
import app.akaread.presentation.recents.RecentChapterUiState
import app.akaread.presentation.recents.RecentsSectionType
import app.akaread.presentation.recents.RecentsSectionUiState
import app.akaread.presentation.recents.RecentsUiState
import app.akaread.presentation.recents.RecentsViewTab
import app.akaread.ui.recents.DateItem
import app.akaread.ui.recents.RecentMangaHeaderItem
import app.akaread.ui.recents.RecentMangaItem
import app.akaread.ui.recents.RecentsViewType
import app.akaread.ui.recents.UpdatesFilterState
import app.akaread.util.chapter.ChapterUtil.Companion.preferredChapterName
import app.akaread.util.chapter.formatScheduledUnlock
import app.akaread.util.isLocal
import app.akaread.util.system.relativeDayFromNow
import app.akaread.util.system.timeSpanFromNow
import eu.kanade.tachiyomi.source.model.SChapter
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Instant as KotlinInstant

const val RECENTS_EXTRA_PLACEHOLDER_ID = -1L

class RecentsUiStateMapper(
    private val context: Context,
    private val preferences: PreferencesHelper,
) {
    private val decimalFormat =
        DecimalFormat(
            "#.###",
            DecimalFormatSymbols().apply { decimalSeparator = '.' },
        )
    private val systemZone: ZoneId = ZoneId.systemDefault()

    internal data class DownloadMapping(
        val state: ChapterDownloadUiState?,
        val progress: Float,
    )

    fun collapseGrouped(viewType: RecentsViewType): Boolean =
        if (viewType.isHistory) {
            preferences.collapseGroupedHistory().get()
        } else {
            preferences.collapseGroupedUpdates().get()
        }

    fun expandedKey(
        item: RecentMangaItem,
        dateFormat: SimpleDateFormat,
    ): String {
        val formattedDate = synchronized(dateFormat) { dateFormat.format(item.mch.history.last_read) }
        return "${item.mch.manga} - $formattedDate"
    }

    fun expandedFor(
        item: RecentMangaItem,
        viewType: RecentsViewType,
        expandedSectionsMap: Map<String, Boolean>,
        alwaysExpanded: Boolean,
        dateFormat: SimpleDateFormat,
    ): Boolean {
        if (alwaysExpanded) return true
        val invertDefault = !collapseGrouped(viewType)
        return expandedSectionsMap[expandedKey(item, dateFormat)]?.xor(invertDefault) ?: invertDefault
    }

    fun map(
        items: List<RecentMangaItem>,
        viewType: RecentsViewType,
        isLoading: Boolean,
        isRefreshing: Boolean,
        emptyMessage: String?,
        lastUpdatedTime: Long,
        expandedSectionsMap: Map<String, Boolean>,
        alwaysExpanded: Boolean,
        dateFormat: SimpleDateFormat,
        downloadsQueue: List<Download>,
        downloadsPaused: Boolean,
        downloadsSheetVisible: Boolean,
        isIndexingDownloads: Boolean = false,
        updatesFilter: UpdatesFilterState = UpdatesFilterState.DEFAULT,
        updatesFilterSheetVisible: Boolean = false,
    ): RecentsUiState {
        val showTitleFirst = preferences.showTitleFirstInRecents().get()
        val showRemoveHistoryPref = preferences.showRecentsRemHistory().get()
        val showUpdatedTime = preferences.showUpdatedTime().get()
        val sortByFetched = preferences.sortFetchedTime().get()
        val showDLs = preferences.showRecentsDownloads().get()
        val showChapterThumbnails = preferences.showChapterThumbnailsInRecents().get()
        val isSmallUpdates = viewType.isUpdates && !showUpdatedTime
        val nowMillis = System.currentTimeMillis()
        val nowInstant = Clock.System.now()
        val showRemoveHistoryPrefCached = showRemoveHistoryPref

        val builders = linkedMapOf<String, SectionBuilder>()
        val flatItems = mutableListOf<RecentChapterUiState>()

        fun builderFor(
            id: String,
            headerText: String?,
            type: RecentsSectionType,
        ): SectionBuilder = builders.getOrPut(id) { SectionBuilder(id, headerText, type) }

        for (item in items) {
            val manga = item.mch.manga
            if (manga.id == null) {
                val recentsType = (item.header as? RecentMangaHeaderItem)?.recentsType
                val (sectionId, headerText, sectionType, footerText) =
                    footerSection(recentsType)
                builderFor(sectionId, headerText, sectionType).footerText = footerText
                continue
            }
            val expanded =
                expandedFor(item, viewType, expandedSectionsMap, alwaysExpanded, dateFormat)
            val ui =
                mapMain(
                    item = item,
                    viewType = viewType,
                    expanded = expanded,
                    isSmallUpdates = isSmallUpdates,
                    showTitleFirst = showTitleFirst,
                    showRemoveHistoryPref = showRemoveHistoryPrefCached,
                    sortByFetched = sortByFetched,
                    showDLs = showDLs,
                    showChapterThumbnails = showChapterThumbnails,
                    nowMillis = nowMillis,
                    nowInstant = nowInstant,
                )
            when (val header = item.header) {
                is RecentMangaHeaderItem -> {
                    val (sectionId, headerText, sectionType, _) =
                        footerSection(header.recentsType)
                    builderFor(sectionId, headerText, sectionType).items += ui
                }
                is DateItem -> {
                    builderFor(
                        "date-${header.date.time}",
                        dateHeaderText(header),
                        RecentsSectionType.Date,
                    ).items += ui
                }
                else -> flatItems += ui
            }
        }

        var sections =
            builders.values.map {
                RecentsSectionUiState(
                    id = it.id,
                    headerText = it.headerText,
                    type = it.type,
                    footerText = it.footerText,
                    items = it.items.toList(),
                )
            }
        if (sections.isNotEmpty() && flatItems.isNotEmpty()) {
            val last = sections.last()
            sections =
                sections.dropLast(1) + last.copy(items = last.items + flatItems)
        }

        val lastUpdatedText =
            if (lastUpdatedTime > 0L && sections.any { it.type == RecentsSectionType.Date }) {
                context.timeSpanFromNow(R.string.updates_last_update_info, lastUpdatedTime, preferences, includeTime = true)
            } else {
                null
            }

        return RecentsUiState(
            viewType = RecentsViewTab.fromMainValue(viewType.mainValue),
            sections = sections,
            items = if (sections.isEmpty()) flatItems else emptyList(),
            isLoading = isLoading,
            isRefreshing = isRefreshing,
            emptyMessage = emptyMessage,
            errorMessage = null,
            lastUpdatedText = lastUpdatedText,
            downloadsSheetVisible = downloadsSheetVisible,
            downloads = mapDownloads(downloadsQueue),
            downloadsPaused = downloadsPaused,
            isIndexingDownloads = isIndexingDownloads,
            updatesFilter = updatesFilter,
            updatesFilterSheetVisible = updatesFilterSheetVisible,
        )
    }

    fun mapDownloads(queue: List<Download>): List<DownloadUiState> =
        queue.map { download ->
            val pages = download.pages
            DownloadUiState(
                id = download.chapter.id ?: 0L,
                mangaTitle = download.manga.title,
                chapterTitle =
                    download.chapter.preferredChapterName(context, download.manga, preferences),
                progress =
                    pages?.let {
                        if (it.isEmpty()) {
                            0f
                        } else {
                            (download.pageProgress / (it.size * 100f)).coerceIn(0f, 1f)
                        }
                    },
                progressText = pages?.let { "${download.downloadedImages}/${it.size}" },
                status = mapDownloadState(download.status),
                mangaId = download.manga.id ?: 0L,
                sourceId = download.source.id,
                sourceName = download.source.name,
            )
        }

    fun patchDownload(
        state: RecentsUiState,
        mangaId: Long?,
        chapterId: Long,
        status: Download.State,
        progressInt: Int,
        read: Boolean,
        isLocal: Boolean,
    ): RecentsUiState? {
        val mapping =
            downloadMapping(
                status = status,
                progressInt = progressInt,
                read = read,
                isLocal = isLocal,
                showDLs = preferences.showRecentsDownloads().get(),
            )
        var changed = false

        fun patchItem(item: RecentChapterUiState): RecentChapterUiState {
            if (item.mangaId == mangaId && item.id == chapterId) {
                changed = true
                val isRestricted = item.contentAccess.isRestricted()
                return item.copy(
                    downloadState = if (isRestricted) null else mapping.state,
                    downloadProgress = mapping.progress,
                    showDownloadButton = mapping.state != null && !isRestricted,
                )
            }
            if (item.extraChapters.isEmpty()) return item
            var extrasChanged = false
            val extras =
                item.extraChapters.map { extra ->
                    val updated = patchItem(extra)
                    if (updated !== extra) extrasChanged = true
                    updated
                }
            return if (extrasChanged) item.copy(extraChapters = extras) else item
        }

        fun patchList(list: List<RecentChapterUiState>): List<RecentChapterUiState> {
            var listChanged = false
            val updated =
                list.map { item ->
                    val next = patchItem(item)
                    if (next !== item) listChanged = true
                    next
                }
            return if (listChanged) updated else list
        }

        var sectionsChanged = false
        val newSections =
            state.sections.map { section ->
                val newItems = patchList(section.items)
                if (newItems !== section.items) {
                    sectionsChanged = true
                    section.copy(items = newItems)
                } else {
                    section
                }
            }
        val newFlatItems = patchList(state.items)
        return if (changed) {
            state.copy(
                sections = if (sectionsChanged) newSections else state.sections,
                items = if (newFlatItems !== state.items) newFlatItems else state.items,
            )
        } else {
            null
        }
    }

    private fun mapMain(
        item: RecentMangaItem,
        viewType: RecentsViewType,
        expanded: Boolean,
        isSmallUpdates: Boolean,
        showTitleFirst: Boolean,
        showRemoveHistoryPref: Boolean,
        sortByFetched: Boolean,
        showDLs: app.akaread.ui.recents.RecentMangaAdapter.ShowRecentsDLs,
        showChapterThumbnails: Boolean,
        nowMillis: Long,
        nowInstant: KotlinInstant,
    ): RecentChapterUiState {
        val manga = item.mch.manga
        val chapter = item.chapter
        val chapterName = chapter.preferredChapterName(context, manga, preferences)
        val contentAccess = mapContentAccess(chapter.contentAccess, nowInstant)
        val isRestricted = contentAccess.isRestricted()
        val mapping =
            downloadMapping(
                status = item.status,
                progressInt = item.progress,
                read = chapter.read,
                isLocal = manga.isLocal(),
                showDLs = showDLs,
            )
        val chapterThumbnailModel =
            if (showChapterThumbnails) {
                chapter.thumbnail_url?.takeIf { it.isNotBlank() }?.let { SourceImage(it, manga.source) }
            } else {
                null
            }
        return RecentChapterUiState(
            id = chapter.id ?: 0L,
            mangaId = manga.id,
            coverModel = manga,
            titleText = if (showTitleFirst) manga.title else chapterName,
            subtitleText = if (showTitleFirst) chapterName else manga.title,
            timestampText =
                mainTimestamp(
                    item = item,
                    viewType = viewType,
                    expanded = expanded,
                    isSmallUpdates = isSmallUpdates,
                    sortByFetched = sortByFetched,
                ),
            read = chapter.read,
            bookmarked = chapter.bookmark,
            downloadState = if (isRestricted) null else mapping.state,
            downloadProgress = mapping.progress,
            showDownloadButton = mapping.state != null && !isRestricted,
            extraChapters =
                mappedExtras(
                    item = item,
                    viewType = viewType,
                    isSmallUpdates = isSmallUpdates,
                    showDLs = showDLs,
                    showRemoveHistoryPref = showRemoveHistoryPref,
                    showChapterThumbnails = showChapterThumbnails,
                    nowMillis = nowMillis,
                    nowInstant = nowInstant,
                ),
            extraChaptersExpanded = expanded,
            showRemoveHistory = showRemoveHistoryPref && item.mch.history.id != null,
            smallCover = isSmallUpdates,
            isFavorite = manga.favorite,
            chapterThumbnailModel = chapterThumbnailModel,
            chapterThumbnailAspectRatio = chapter.thumbnail?.aspectRatio?.toFloat() ?: 1f,
            hasMusic = chapter.hasMusic,
            contentAccess = contentAccess,
        )
    }

    private fun mapExtra(
        item: RecentMangaItem,
        extra: ChapterHistory,
        viewType: RecentsViewType,
        isSmallUpdates: Boolean,
        showDLs: app.akaread.ui.recents.RecentMangaAdapter.ShowRecentsDLs,
        showRemoveHistoryPref: Boolean,
        showChapterThumbnails: Boolean,
        nowMillis: Long,
        nowInstant: KotlinInstant,
    ): RecentChapterUiState {
        val manga = item.mch.manga
        val contentAccess = mapContentAccess(extra.contentAccess, nowInstant)
        val isRestricted = contentAccess.isRestricted()
        val info = item.downloadInfo.find { it.chapterId == extra.id }
        val mapping =
            if (info == null) {
                DownloadMapping(null, 0f)
            } else {
                downloadMapping(
                    status = info.status,
                    progressInt = info.progress,
                    read = extra.read,
                    isLocal = manga.isLocal(),
                    showDLs = showDLs,
                )
            }
        val chapterThumbnailModel =
            if (showChapterThumbnails) {
                extra.thumbnail_url?.takeIf { it.isNotBlank() }?.let { SourceImage(it, manga.source) }
            } else {
                null
            }
        return RecentChapterUiState(
            id = extra.id ?: 0L,
            mangaId = manga.id,
            coverModel = manga,
            titleText = extra.preferredChapterName(context, manga, preferences),
            subtitleText = subSubtitle(item, extra, viewType, nowMillis),
            timestampText = null,
            read = extra.read,
            bookmarked = extra.bookmark,
            downloadState = if (isRestricted) null else mapping.state,
            downloadProgress = mapping.progress,
            showDownloadButton = mapping.state != null && !isRestricted,
            showRemoveHistory =
                showRemoveHistoryPref && extra.history?.id != null,
            smallCover = isSmallUpdates,
            chapterThumbnailModel = chapterThumbnailModel,
            chapterThumbnailAspectRatio = extra.thumbnail?.aspectRatio?.toFloat() ?: 1f,
            hasMusic = extra.hasMusic,
            contentAccess = contentAccess,
        )
    }

    private fun ChapterAccessUiState.isRestricted(): Boolean =
        this is ChapterAccessUiState.Locked || this is ChapterAccessUiState.Scheduled

    private fun mapContentAccess(
        access: SChapter.ContentAccess,
        now: KotlinInstant,
    ): ChapterAccessUiState =
        when (access) {
            SChapter.ContentAccess.Open -> ChapterAccessUiState.Open
            SChapter.ContentAccess.Unlocked -> ChapterAccessUiState.Unlocked
            SChapter.ContentAccess.Locked -> ChapterAccessUiState.Locked
            is SChapter.ContentAccess.Scheduled ->
                if (access.unlockAt > now) {
                    ChapterAccessUiState.Scheduled(formatScheduledUnlock(context, access.unlockAt, now))
                } else {
                    ChapterAccessUiState.Open
                }
        }

    private fun mappedExtras(
        item: RecentMangaItem,
        viewType: RecentsViewType,
        isSmallUpdates: Boolean,
        showDLs: app.akaread.ui.recents.RecentMangaAdapter.ShowRecentsDLs,
        showRemoveHistoryPref: Boolean,
        showChapterThumbnails: Boolean,
        nowMillis: Long,
        nowInstant: KotlinInstant,
    ): List<RecentChapterUiState> {
        val extraChapterMaxSize = if (viewType.isHistory) 20 else 10
        val raw = item.mch.extraChapters
        val shorter: List<ChapterHistory?> =
            if (raw.size > extraChapterMaxSize + 1) {
                mutableListOf<ChapterHistory?>().apply {
                    addAll(raw.take(extraChapterMaxSize / 2))
                    add(null)
                    addAll(raw.takeLast(extraChapterMaxSize / 2))
                }
            } else {
                raw
            }
        return shorter.map { extra ->
            if (extra == null) {
                val hiddenCount = raw.size - extraChapterMaxSize
                RecentChapterUiState(
                    id = RECENTS_EXTRA_PLACEHOLDER_ID,
                    mangaId = item.mch.manga.id,
                    coverModel = item.mch.manga,
                    titleText =
                        context.resources.getQuantityString(
                            R.plurals.notification_and_n_more,
                            hiddenCount,
                            hiddenCount,
                        ),
                    downloadState = null,
                    showDownloadButton = false,
                    smallCover = isSmallUpdates,
                    isPlaceholder = true,
                )
            } else {
                mapExtra(
                    item = item,
                    extra = extra,
                    viewType = viewType,
                    isSmallUpdates = isSmallUpdates,
                    showDLs = showDLs,
                    showRemoveHistoryPref = showRemoveHistoryPref,
                    showChapterThumbnails = showChapterThumbnails,
                    nowMillis = nowMillis,
                    nowInstant = nowInstant,
                )
            }
        }
    }

    private fun mainTimestamp(
        item: RecentMangaItem,
        viewType: RecentsViewType,
        expanded: Boolean,
        isSmallUpdates: Boolean,
        sortByFetched: Boolean,
    ): String? {
        val scanlator =
            item.chapter.scanlator?.takeIf { expanded && hasScanlatorConflict(item, viewType) }
        if (scanlator != null && isSmallUpdates) return scanlator
        if (isSmallUpdates) return null
        val baseText =
            when {
                item.mch.chapter.id == null ->
                    context.timeSpanFromNow(R.string.added_, item.mch.manga.date_added, preferences, includeTime = true)
                item.mch.history.id == null -> {
                    if (viewType.isUpdates) {
                        if (sortByFetched) {
                            context.timeSpanFromNow(R.string.fetched_, item.chapter.date_fetch, preferences, includeTime = true)
                        } else {
                            context.timeSpanFromNow(R.string.updated_, item.chapter.date_upload, preferences, includeTime = true)
                        }
                    } else {
                        context.timeSpanFromNow(R.string.fetched_, item.chapter.date_fetch, preferences, includeTime = true) +
                            "\n" +
                            context.timeSpanFromNow(R.string.updated_, item.chapter.date_upload, preferences, includeTime = true)
                    }
                }
                item.chapter.id != item.mch.chapter.id -> readLastText(item, !expanded)
                item.chapter.pages_left > 0 && !item.chapter.read ->
                    context.timeSpanFromNow(R.string.read_, item.mch.history.last_read, preferences, includeTime = true) +
                        "\n" +
                        context.resources.getQuantityString(
                            R.plurals.pages_left,
                            item.chapter.pages_left,
                            item.chapter.pages_left,
                        )
                else -> context.timeSpanFromNow(R.string.read_, item.mch.history.last_read, preferences, includeTime = true)
            }
        val andMoreText =
            context.resources
                .getQuantityString(
                    R.plurals.notification_and_n_more,
                    item.mch.extraChapters.size,
                    item.mch.extraChapters.size,
                ).takeIf {
                    !expanded && viewType.isUpdates && item.mch.extraChapters.isNotEmpty()
                }
        val extraLine = scanlator ?: andMoreText
        val text =
            if (extraLine != null) {
                "${baseText.substringBefore("\n")}\n$extraLine"
            } else {
                baseText
            }
        return text.takeIf { it.isNotBlank() }
    }

    private fun hasScanlatorConflict(
        item: RecentMangaItem,
        viewType: RecentsViewType,
    ): Boolean =
        viewType.isUpdates &&
            !item.chapter.scanlator.isNullOrBlank() &&
            item.mch.extraChapters.any {
                it.isRecognizedNumber &&
                    it.chapter_number == item.chapter.chapter_number &&
                    !it.scanlator.isNullOrBlank()
            }

    private fun readLastText(
        item: RecentMangaItem,
        show: Boolean,
    ): String {
        val notValidNum = item.mch.chapter.chapter_number <= 0
        return if (item.chapter.id != item.mch.chapter.id) {
            if (show) {
                context.timeSpanFromNow(R.string.read_, item.mch.history.last_read, preferences, includeTime = true) + "\n"
            } else {
                ""
            } +
                context.getString(
                    if (notValidNum) R.string.last_read_ else R.string.last_read_chapter_,
                    if (notValidNum) item.mch.chapter.name else decimalFormat.format(item.mch.chapter.chapter_number),
                )
        } else {
            ""
        }
    }

    private fun subSubtitle(
        item: RecentMangaItem,
        extra: ChapterHistory,
        viewType: RecentsViewType,
        nowMillis: Long,
    ): String? {
        val notReadYet = item.chapter.id != item.mch.chapter.id && item.mch.history.id != null
        var subtitle =
            extra.history?.let { history ->
                context
                    .timeSpanFromNow(R.string.read_, history.last_read, preferences, includeTime = true)
                    .takeIf {
                        nowMillis - history.last_read < TimeUnit.DAYS.toMillis(1) ||
                            notReadYet ||
                            Instant.ofEpochMilli(history.last_read).atZone(systemZone).toLocalDate() !=
                            Instant.ofEpochMilli(item.mch.history.last_read).atZone(systemZone).toLocalDate()
                    }
            } ?: ""
        val scanlator = extra.scanlator
        if (viewType.isUpdates &&
            extra.isRecognizedNumber &&
            extra.chapter_number == item.chapter.chapter_number &&
            !scanlator.isNullOrBlank()
        ) {
            subtitle = scanlator ?: subtitle
        }
        return subtitle.takeIf { it.isNotBlank() }
    }

    private fun downloadMapping(
        status: Download.State,
        progressInt: Int,
        read: Boolean,
        isLocal: Boolean,
        showDLs: app.akaread.ui.recents.RecentMangaAdapter.ShowRecentsDLs,
    ): DownloadMapping {
        val visible =
            !isLocal &&
                when (showDLs) {
                    app.akaread.ui.recents.RecentMangaAdapter.ShowRecentsDLs.None -> false
                    app.akaread.ui.recents.RecentMangaAdapter.ShowRecentsDLs.OnlyUnread ->
                        !read
                    app.akaread.ui.recents.RecentMangaAdapter.ShowRecentsDLs.OnlyDownloaded, app.akaread.ui.recents.RecentMangaAdapter.ShowRecentsDLs.UnreadOrDownloaded ->
                        status !in
                            Download.State.CHECKED..Download.State.NOT_DOWNLOADED ||
                            (
                                showDLs ==
                                    app.akaread.ui.recents.RecentMangaAdapter.ShowRecentsDLs.UnreadOrDownloaded &&
                                    !read
                            )
                    app.akaread.ui.recents.RecentMangaAdapter.ShowRecentsDLs.All -> true
                }
        return DownloadMapping(
            state = if (visible) mapDownloadState(status) else null,
            progress = (progressInt / 100f).coerceIn(0f, 1f),
        )
    }

    private fun mapDownloadState(status: Download.State): ChapterDownloadUiState =
        when (status) {
            Download.State.CHECKED -> ChapterDownloadUiState.Checked
            Download.State.NOT_DOWNLOADED -> ChapterDownloadUiState.NotDownloaded
            Download.State.QUEUE -> ChapterDownloadUiState.Queued
            Download.State.DOWNLOADING -> ChapterDownloadUiState.Downloading
            Download.State.DOWNLOADED -> ChapterDownloadUiState.Downloaded
            Download.State.ERROR -> ChapterDownloadUiState.Error
            Download.State.PENDING -> ChapterDownloadUiState.Pending
        }

    private fun footerSection(recentsType: Int?): SectionSpec =
        when (recentsType) {
            RecentMangaHeaderItem.CONTINUE_READING ->
                SectionSpec(
                    "continue_reading",
                    context.getString(R.string.continue_reading),
                    RecentsSectionType.ContinueReading,
                    context.getString(R.string.view_history),
                )
            RecentMangaHeaderItem.NEW_CHAPTERS ->
                SectionSpec(
                    "new_chapters",
                    context.getString(R.string.new_chapters),
                    RecentsSectionType.NewChapters,
                    context.getString(R.string.view_all_updates),
                )
            RecentMangaHeaderItem.NEWLY_ADDED ->
                SectionSpec(
                    "newly_added",
                    context.getString(R.string.newly_added),
                    RecentsSectionType.NewlyAdded,
                    null,
                )
            else ->
                SectionSpec(
                    "continue_reading",
                    context.getString(R.string.continue_reading),
                    RecentsSectionType.ContinueReading,
                    context.getString(R.string.view_history),
                )
        }

    private fun dateHeaderText(item: DateItem): String {
        val dateString = item.date.time.relativeDayFromNow(context, preferences)
        return if (item.addedString) {
            context.getString(R.string.fetched_, dateString)
        } else {
            dateString
        }
    }

    private data class SectionSpec(
        val id: String,
        val headerText: String?,
        val type: RecentsSectionType,
        val footerText: String?,
    )

    private class SectionBuilder(
        val id: String,
        val headerText: String?,
        val type: RecentsSectionType,
    ) {
        var footerText: String? = null
        val items = mutableListOf<RecentChapterUiState>()
    }
}
