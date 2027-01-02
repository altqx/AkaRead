package app.akaread.data.preference

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import com.fredporciuncula.flow.preferences.Preference
import com.fredporciuncula.flow.preferences.Serializer
import com.google.android.material.color.DynamicColors
import app.akaread.BuildConfig
import app.akaread.R
import app.akaread.data.database.models.Manga
import app.akaread.data.track.model.AutoTrackState
import app.akaread.data.updater.AppDownloadInstallJob
import app.akaread.extension.model.ContentFilterState
import app.akaread.extension.model.ContentRating
import app.akaread.extension.model.ContentWarning
import app.akaread.extension.model.InstalledExtensionsOrder
import app.akaread.extension.model.RepoMetadata
import app.akaread.extension.model.allowsNsfw
import app.akaread.extension.model.migrateLegacyShowNsfwSource
import app.akaread.extension.util.ExtensionInstaller
import app.akaread.presentation.browse.TriStateFilterState
import app.akaread.ui.library.LibraryItem
import app.akaread.ui.library.LibraryTrackerFilter
import app.akaread.ui.library.filter.FilterBottomSheet
import app.akaread.ui.migration.MigrationFlags
import app.akaread.ui.reader.AutoScrollSpeed
import app.akaread.ui.reader.settings.FlashColor
import app.akaread.ui.reader.settings.OrientationType
import app.akaread.ui.reader.settings.PageLayout
import app.akaread.ui.reader.settings.ReaderBottomButton
import app.akaread.ui.reader.settings.ReadingModeType
import app.akaread.ui.reader.settings.ScheduledColorFilter
import app.akaread.ui.reader.viewer.ViewerNavigation
import app.akaread.ui.reader.viewer.webgpu.WebGpuColorizationPreset
import app.akaread.ui.reader.viewer.webgpu.WebGpuEinkPreset
import app.akaread.ui.reader.viewer.webgpu.WebGpuShaderSettings
import app.akaread.ui.recents.RecentMangaAdapter
import app.akaread.ui.recents.RecentsPresenter
import app.akaread.ui.recents.UpdatesFilterState
import app.akaread.ui.source.searchhistory.SearchHistoryEntry
import app.akaread.util.lang.resolveUse24Hour
import app.akaread.util.lang.textDateFormatFor
import app.akaread.util.lang.textTimeFormatFor
import app.akaread.util.system.Themes
import app.akaread.util.system.WebViewUtil
import app.akaread.util.system.hasMiuiPackageInstaller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.DateFormat
import java.util.Locale
import app.akaread.data.preference.PreferenceKeys as Keys
import app.akaread.data.preference.PreferenceValues as Values

fun <T> Preference<T>.asImmediateFlow(block: (value: T) -> Unit): Flow<T> {
    block(get())
    return asFlow()
        .onEach { block(it) }
}

fun <T> Preference<T>.asImmediateFlowIn(
    scope: CoroutineScope,
    block: (value: T) -> Unit,
): Job {
    block(get())
    return asFlow()
        .onEach { block(it) }
        .launchIn(scope)
}

fun Preference<Boolean>.toggle() = set(!get())

operator fun <T> Preference<Set<T>>.plusAssign(item: T) {
    set(get() + item)
}

operator fun <T> Preference<Set<T>>.minusAssign(item: T) {
    set(get() - item)
}

operator fun <T> Preference<Set<T>>.plusAssign(item: Collection<T>) {
    set(get() + item)
}

operator fun <T> Preference<Set<T>>.minusAssign(item: Collection<T>) {
    set(get() - item)
}

class PreferencesHelper(
    val context: Context,
) {
    private val prefs = TypeSafeSharedPreferences(PreferenceManager.getDefaultSharedPreferences(context))
    private val flowPrefs = FlowSharedPreferences(prefs)

    private val defaultDownloadsDir =
        Uri.fromFile(
            File(
                Environment.getExternalStorageDirectory().absolutePath + File.separator +
                    context.getString(R.string.app_name),
                "downloads",
            ),
        )

    private val defaultBackupDir =
        Uri.fromFile(
            File(
                Environment.getExternalStorageDirectory().absolutePath + File.separator +
                    context.getString(R.string.app_name),
                "backup",
            ),
        )

    fun getInt(
        key: String,
        default: Int,
    ) = flowPrefs.getInt(key, default)

    fun getStringPref(
        key: String,
        default: String = "",
    ) = flowPrefs.getString(key, default)

    fun getBooleanPref(
        key: String,
        default: Boolean = false,
    ) = flowPrefs.getBoolean(key, default)

    fun getStringSet(
        key: String,
        default: Set<String>,
    ) = flowPrefs.getStringSet(key, default)

    fun startingTab() = flowPrefs.getInt(Keys.startingTab, 0)

    fun backReturnsToStart() = flowPrefs.getBoolean(Keys.backToStart, true)

    fun hasShownNotifPermission() = flowPrefs.getBoolean("has_shown_notification_permission", false)

    fun hasDeniedA11FilePermission() = flowPrefs.getBoolean(Keys.deniedA11FilePermission, false)

    fun clear() = prefs.edit().clear().apply()

    fun nightMode() = flowPrefs.getInt(Keys.nightMode, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)

    fun themeDarkAmoled() = flowPrefs.getBoolean(Keys.themeDarkAmoled, false)

    private val supportsDynamic = DynamicColors.isDynamicColorAvailable()

    fun lightTheme() = flowPrefs.getEnum(Keys.lightTheme, if (supportsDynamic) Themes.MONET else Themes.DEFAULT)

    fun darkTheme() = flowPrefs.getEnum(Keys.darkTheme, if (supportsDynamic) Themes.MONET else Themes.DEFAULT)

    fun pageTransitions() = flowPrefs.getBoolean(Keys.enableTransitions, true)

    fun highQualityRenderer() = flowPrefs.getBoolean(Keys.highQualityRenderer, false)

    fun webgpuUpscaler() = flowPrefs.getString(Keys.webgpuUpscaler, "catmull_rom")

    fun webgpuDownscaler() = flowPrefs.getString(Keys.webgpuDownscaler, "box")

    fun webgpuTransitionAnimation() = flowPrefs.getString(Keys.webgpuTransitionAnimation, "basic")

    fun webgpuAnime4k() = flowPrefs.getBoolean(Keys.webgpuAnime4k, false)

    fun webgpuAutoLevels() = flowPrefs.getBoolean(Keys.webgpuAutoLevels, false)

    fun webgpuAutoLevelsWhiteThreshold() =
        flowPrefs.getInt(Keys.webgpuAutoLevelsWhiteThreshold, WebGpuShaderSettings.DEFAULT_AUTO_LEVELS_WHITE_THRESHOLD_PERCENT)

    fun webgpuAutoLevelsStrength() =
        flowPrefs.getInt(Keys.webgpuAutoLevelsStrength, WebGpuShaderSettings.DEFAULT_AUTO_LEVELS_STRENGTH_PERCENT)

    fun webgpuColorizationPreset() = flowPrefs.getString(Keys.webgpuColorizationPreset, WebGpuColorizationPreset.NONE.prefValue)

    fun webgpuEinkPreset() = flowPrefs.getString(Keys.webgpuEinkPreset, WebGpuEinkPreset.NONE.prefValue)

    fun pagerCutoutBehavior() = flowPrefs.getInt(Keys.pagerCutoutBehavior, 0)

    fun landscapeCutoutBehavior() = flowPrefs.getInt("landscape_cutout_behavior", 0)

    fun doubleTapAnimSpeed() = flowPrefs.getInt(Keys.doubleTapAnimationSpeed, 500)

    fun showPageNumber() = flowPrefs.getBoolean(Keys.showPageNumber, true)

    fun fullscreen() = flowPrefs.getBoolean(Keys.fullscreen, true)

    fun keepScreenOn() = flowPrefs.getBoolean(Keys.keepScreenOn, true)

    fun flashOnPageChange() = flowPrefs.getBoolean(Keys.flashOnPageChange, false)

    fun flashDurationMillis() = flowPrefs.getInt(Keys.flashDurationMillis, 100)

    fun flashPageInterval() = flowPrefs.getInt(Keys.flashPageInterval, 1)

    fun flashColor() = flowPrefs.getEnum(Keys.flashColor, FlashColor.BLACK)

    fun trueEinkMode() = flowPrefs.getBoolean(Keys.trueEinkMode, false)

    fun trueEinkBoldTypography() = flowPrefs.getBoolean(Keys.trueEinkBoldTypography, false)

    fun paginatedLibraryMode() = flowPrefs.getBoolean(Keys.paginatedLibraryMode, false)

    fun epdWaveformControl() = flowPrefs.getBoolean(Keys.epdWaveformControl, false)

    fun epdPreferRegal() = flowPrefs.getBoolean(Keys.epdPreferRegal, false)

    fun epdFullRefreshInterval() = flowPrefs.getInt(Keys.epdFullRefreshInterval, 6)

    fun frontlightEdgeGestures() = flowPrefs.getBoolean(Keys.frontlightEdgeGestures, false)

    fun readerBackgroundMusicEnabled() = flowPrefs.getBoolean(Keys.readerBackgroundMusicEnabled, true)

    fun readerBackgroundMusicVolume() = flowPrefs.getInt(Keys.readerBackgroundMusicVolume, 80)

    fun customBrightness() = flowPrefs.getBoolean(Keys.customBrightness, false)

    fun customBrightnessValue() = flowPrefs.getInt(Keys.customBrightnessValue, 0)

    fun colorFilter() = flowPrefs.getBoolean(Keys.colorFilter, false)

    fun colorFilterValue() = flowPrefs.getInt(Keys.colorFilterValue, 0)

    fun colorFilterMode() = flowPrefs.getInt(Keys.colorFilterMode, 0)

    fun scheduledColorFilter() = flowPrefs.getBoolean(Keys.scheduledColorFilter, false)

    fun scheduledColorFilterStart() = flowPrefs.getInt(Keys.scheduledColorFilterStart, ScheduledColorFilter.DEFAULT_START_MINUTES)

    fun scheduledColorFilterEnd() = flowPrefs.getInt(Keys.scheduledColorFilterEnd, ScheduledColorFilter.DEFAULT_END_MINUTES)

    fun defaultReadingMode() = prefs.getInt(Keys.defaultReadingMode, ReadingModeType.RIGHT_TO_LEFT.flagValue)

    fun readerFoldablePostures() = flowPrefs.getBoolean(Keys.readerFoldablePostures, true)

    fun readerKeymapJson() = flowPrefs.getString(Keys.readerKeymapJson, "")

    fun autoDetectWebtoonMode() = flowPrefs.getInt(Keys.autoDetectWebtoonMode, 0)

    fun autoWebtoonAspectThreshold() = flowPrefs.getFloat(Keys.autoWebtoonAspectThreshold, 2.0f)

    fun autoWebtoonOverrideSourceHint() = flowPrefs.getBoolean(Keys.autoWebtoonOverrideSourceHint, false)

    fun defaultOrientationType() = flowPrefs.getInt(Keys.defaultOrientationType, OrientationType.FREE.flagValue)

    fun imageScaleType() = flowPrefs.getInt(Keys.imageScaleType, 1)

    fun zoomStart() = flowPrefs.getInt(Keys.zoomStart, 1)

    fun readerTheme() = flowPrefs.getInt(Keys.readerTheme, 2)

    fun ambientEdgeBackground() = flowPrefs.getBoolean(Keys.ambientEdgeBackground, false)

    fun magnifyingLoupeEnabled() = flowPrefs.getBoolean(Keys.magnifyingLoupeEnabled, false)

    fun magnifyingLoupeZoom() = flowPrefs.getFloat(Keys.magnifyingLoupeZoom, 2.5f)

    fun bookFoldShadowEnabled() = flowPrefs.getBoolean(Keys.bookFoldShadowEnabled, false)

    fun bookFoldShadowIntensity() = flowPrefs.getInt(Keys.bookFoldShadowIntensity, 55)

    fun doublePageSpreadGapDp() = flowPrefs.getInt(Keys.doublePageSpreadGapDp, 0)

    fun virtualBlankPageAtStart() = flowPrefs.getBoolean(Keys.virtualBlankPageAtStart, false)

    fun readerMicroStatusBar() = flowPrefs.getBoolean(Keys.readerMicroStatusBar, false)

    fun readerMicroStatusBatteryThreshold() = flowPrefs.getInt(Keys.readerMicroStatusBatteryThreshold, 25)

    fun readerBackToPreviousPage() = flowPrefs.getBoolean(Keys.readerBackToPreviousPage, false)

    fun cropBorders() = flowPrefs.getBoolean(Keys.cropBorders, false)

    fun cropBordersWebtoon() = flowPrefs.getBoolean(Keys.cropBordersWebtoon, false)

    fun navigateToPan() = flowPrefs.getBoolean("navigate_pan", true)

    fun landscapeZoom() = flowPrefs.getBoolean("landscape_zoom", false)

    fun grayscale() = flowPrefs.getBoolean("pref_grayscale", false)

    fun invertedColors() = flowPrefs.getBoolean("pref_inverted_colors", false)

    fun webtoonSidePadding() = flowPrefs.getInt(Keys.webtoonSidePadding, 0)

    fun webtoonDoubleTapZoomEnabled() = flowPrefs.getBoolean(Keys.webtoonDoubleTapZoomEnabled, true)

    fun webtoonEnableZoomOut() = flowPrefs.getBoolean(Keys.webtoonEnableZoomOut, false)

    fun readWithLongTap() = flowPrefs.getBoolean(Keys.readWithLongTap, true)

    fun readerShowFullMenuOnTap() = flowPrefs.getBoolean(Keys.readerShowFullMenuOnTap, false)

    fun autoScrollSpeed() = flowPrefs.getFloat(Keys.autoScrollSpeed, AutoScrollSpeed.DEFAULT_SPEED)

    fun autoScrollControls() = flowPrefs.getBoolean(Keys.autoScrollControls, true)

    fun readWithVolumeKeys() = flowPrefs.getBoolean(Keys.readWithVolumeKeys, false)

    fun readWithVolumeKeysInverted() = flowPrefs.getBoolean(Keys.readWithVolumeKeysInverted, false)

    fun navigationModePager() = flowPrefs.getInt(Keys.navigationModePager, 0)

    fun navigationModeWebtoon() = flowPrefs.getInt(Keys.navigationModeWebtoon, 0)

    fun pagerNavInverted() = flowPrefs.getEnum(Keys.pagerNavInverted, ViewerNavigation.TappingInvertMode.NONE)

    fun webtoonNavInverted() = flowPrefs.getEnum(Keys.webtoonNavInverted, ViewerNavigation.TappingInvertMode.NONE)

    fun pageLayout() = flowPrefs.getInt(Keys.pageLayout, PageLayout.AUTOMATIC.value)

    fun automaticSplitsPage() = flowPrefs.getBoolean(Keys.automaticSplitsPage, false)

    fun invertDoublePages() = flowPrefs.getBoolean(Keys.invertDoublePages, false)

    fun dualPageRotateToFit() = flowPrefs.getBoolean(Keys.dualPageRotateToFit, false)

    fun dualPageRotateToFitInvert() = flowPrefs.getBoolean(Keys.dualPageRotateToFitInvert, false)

    fun webtoonPageLayout() = flowPrefs.getInt(Keys.webtoonPageLayout, PageLayout.SINGLE_PAGE.value)

    fun webtoonReaderHideThreshold() = flowPrefs.getEnum("reader_hide_threshold", Values.ReaderHideThreshold.LOW)

    fun webtoonInvertDoublePages() = flowPrefs.getBoolean(Keys.webtoonInvertDoublePages, false)

    fun dualPageRotateToFitWebtoon() = flowPrefs.getBoolean(Keys.dualPageRotateToFitWebtoon, false)

    fun dualPageRotateToFitInvertWebtoon() = flowPrefs.getBoolean(Keys.dualPageRotateToFitInvertWebtoon, false)

    fun readerBottomButtons() =
        flowPrefs.getStringSet(
            Keys.readerBottomButtons,
            ReaderBottomButton.BUTTONS_DEFAULTS,
        )

    fun readerVerticalSeekbarModes() =
        flowPrefs.getStringSet(
            Keys.readerVerticalSeekbarModes,
            setOf(
                ReadingModeType.VERTICAL.prefValue.toString(),
                ReadingModeType.WEBTOON.prefValue.toString(),
                ReadingModeType.CONTINUOUS_VERTICAL.prefValue.toString(),
            ),
        )

    fun readerVerticalSeekbarDockLeft() = flowPrefs.getBoolean(Keys.readerVerticalSeekbarDockLeft, false)

    fun readerVerticalSeekbarHeightPercent() = flowPrefs.getInt(Keys.readerVerticalSeekbarHeightPercent, 65)

    fun showNavigationOverlayNewUser() = flowPrefs.getBoolean(Keys.showNavigationOverlayNewUser, true)

    fun showNavigationOverlayNewUserWebtoon() = flowPrefs.getBoolean(Keys.showNavigationOverlayNewUserWebtoon, true)

    fun showNavigationOverlayOnStart() = flowPrefs.getBoolean(Keys.showNavigationOverlayOnStart, false)

    fun showReadingMode() = flowPrefs.getBoolean(Keys.showReadingMode, true)

    fun preloadSize() = flowPrefs.getInt(Keys.preloadSize, 6)

    fun loadAheadOnlyOverWifi() = flowPrefs.getBoolean(Keys.loadAheadOnlyOverWifi, false)

    fun autoUpdateTrack() = prefs.getBoolean(Keys.autoUpdateTrack, true)

    fun trackMarkedAsRead() = prefs.getBoolean(Keys.trackMarkedAsRead, false)

    fun autoUpdateTrackOnMarkRead(): Preference<AutoTrackState> {
        if (!prefs.contains(Keys.autoUpdateTrackOnMarkRead)) {
            val migrated =
                AutoTrackState.fromLegacyBoolean(prefs.getBoolean(Keys.trackMarkedAsRead, false))
            prefs.edit().putString(Keys.autoUpdateTrackOnMarkRead, migrated.name).apply()
        }
        return flowPrefs.getEnum(Keys.autoUpdateTrackOnMarkRead, AutoTrackState.NEVER)
    }

    fun twowaySyncTracking() = prefs.getBoolean(Keys.twowaySyncTracking, false)

    fun autoBindTrackers() = flowPrefs.getBoolean(Keys.autoBindTrackers, true)

    fun trackingsToAddOnline() = flowPrefs.getStringSet(Keys.trackingsToAddOnline, emptySet())

    fun lastUsedCatalogueSource() = flowPrefs.getLong(Keys.lastUsedCatalogueSource, -1)

    fun lastUsedCategory() = flowPrefs.getInt(Keys.lastUsedCategory, 0)

    /** Whether [lastUsedCategory] was the first header actually rendered in the library the last time it was saved. */
    fun lastUsedCategoryAtTop() = flowPrefs.getBoolean(Keys.lastUsedCategoryAtTop, true)

    fun lastUsedSources() = flowPrefs.getStringSet("last_used_sources", emptySet())

    fun lastVersionCode() = flowPrefs.getInt("last_version_code", 0)

    fun shownOnboardingFlow() = flowPrefs.getBoolean(Keys.shownOnboardingFlow, false)

    fun browseAsList() = flowPrefs.getBoolean(Keys.catalogueAsList, false)

    fun enabledLanguages() =
        flowPrefs.getStringSet(
            Keys.enabledLanguages,
            setOfNotNull("all", "en", Locale.getDefault().language.takeIf { !it.startsWith("en") }),
        )

    fun sourceSorting() = flowPrefs.getInt(Keys.sourcesSort, 0)

    fun anilistScoreType() = flowPrefs.getString("anilist_score_type", "POINT_10")

    fun kitsuScoreType() = flowPrefs.getString("kitsu_score_type", "advanced")

    fun mangabakaDefaultStatus() = flowPrefs.getString("mangabaka_default_status", "plan_to_read")

    fun backupsDirectory() = flowPrefs.getString(Keys.backupDirectory, defaultBackupDir.toString())

    fun dateFormat(format: String = flowPrefs.getString(Keys.dateFormat, "").get()): DateFormat =
        textDateFormatFor(format, Locale.getDefault())

    fun dateFormatPref() = flowPrefs.getString(Keys.dateFormat, "")

    fun timeFormatPref() = flowPrefs.getEnum(Keys.timeFormat, Values.TimeFormat.FOLLOW_LANGUAGE)

    fun timeFormat(
        format: Values.TimeFormat = timeFormatPref().get(),
        locale: Locale = Locale.getDefault(),
        is24HourSystem: Boolean =
            android.text.format.DateFormat
                .is24HourFormat(context),
    ): DateFormat {
        val use24Hours =
            resolveUse24Hour(
                isFollowLanguage = format == Values.TimeFormat.FOLLOW_LANGUAGE,
                isFollowSystem = format == Values.TimeFormat.FOLLOW_SYSTEM,
                is24HourSystem = is24HourSystem,
                force24Hour = format == Values.TimeFormat.HOURS_24,
            )
        val bestPattern =
            use24Hours?.let {
                android.text.format.DateFormat
                    .getBestDateTimePattern(locale, if (it) "Hm" else "hm")
            }
        return textTimeFormatFor(use24Hours, locale, bestPattern)
    }

    fun relativeTime() = flowPrefs.getInt(Keys.relativeTime, Values.RelativeTime.LONG)

    fun appLanguage() = flowPrefs.getString("app_language", "")

    fun downloadsDirectory() = flowPrefs.getString(Keys.downloadsDirectory, defaultDownloadsDir.toString())

    fun baseStorageDirectory() = flowPrefs.getString(Keys.baseStorageDirectory, "")

    fun disallowNonAsciiFilenames() = flowPrefs.getBoolean(Keys.disallowNonAsciiFilenames, false)

    fun enableChapterNameHash() = flowPrefs.getBoolean(Keys.enableChapterNameHash, false)

    fun autoClearChapterCache() = flowPrefs.getBoolean(Keys.autoClearChapterCache, false)

    fun downloadOnlyOverWifi() = prefs.getBoolean(Keys.downloadOnlyOverWifi, true)

    fun folderPerManga() = flowPrefs.getBoolean("create_folder_per_manga", false)

    fun librarySearchSuggestion() = flowPrefs.getString(Keys.librarySearchSuggestion, "")

    fun showLibrarySearchSuggestions() = flowPrefs.getBoolean(Keys.showLibrarySearchSuggestions, false)

    fun lastLibrarySuggestion() = flowPrefs.getLong("last_library_suggestion", 0L)

    fun numberOfBackups() = flowPrefs.getInt(Keys.numberOfBackups, 2)

    fun backupInterval() = flowPrefs.getInt(Keys.backupInterval, 0)

    fun lastAutoBackupTimestamp() = flowPrefs.getLong(Keys.lastAutoBackupTimestamp, 0L)

    fun removeAfterReadSlots() = flowPrefs.getInt(Keys.removeAfterReadSlots, -1)

    fun removeAfterMarkedAsRead() = prefs.getBoolean(Keys.removeAfterMarkedAsRead, false)

    fun libraryUpdateInterval() = flowPrefs.getInt(Keys.libraryUpdateInterval, 24)

    fun libraryUpdateLastTimestamp() = flowPrefs.getLong("library_update_last_timestamp", 0L)

    fun lastSeenUpdatesTimestamp() = flowPrefs.getLong(Keys.lastSeenUpdatesTimestamp, 0L)

    fun unseenUpdatesCount() = flowPrefs.getInt(Keys.unseenUpdatesCount, 0)

    fun libraryUpdateDeviceRestriction() = flowPrefs.getStringSet("library_update_restriction", setOf(DEVICE_ONLY_ON_WIFI))

    fun libraryUpdateMangaRestriction() =
        flowPrefs.getStringSet("library_update_manga_restriction", setOf(MANGA_HAS_UNREAD, MANGA_NON_COMPLETED, MANGA_NON_READ))

    fun markDuplicateReadChapterAsRead() = flowPrefs.getStringSet("mark_duplicate_read_chapter_read", emptySet())

    fun libraryUpdateCategories() = flowPrefs.getStringSet("library_update_categories", emptySet())

    fun libraryUpdateCategoriesExclude() = flowPrefs.getStringSet("library_update_categories_exclude", emptySet())

    fun libraryLayout() = flowPrefs.getInt(Keys.libraryLayout, LibraryItem.LAYOUT_COMFORTABLE_GRID)

    fun libraryCategoryTabs() = flowPrefs.getBoolean(Keys.libraryCategoryTabs, false)

    fun gridSize() = flowPrefs.getFloat(Keys.gridSize, 1f)

    fun portraitColumns() = flowPrefs.getInt(Keys.portraitColumns, 0)

    fun landscapeColumns() = flowPrefs.getInt(Keys.landscapeColumns, 0)

    fun uniformGrid() = flowPrefs.getBoolean(Keys.uniformGrid, true)

    fun outlineOnCovers() = flowPrefs.getBoolean(Keys.outlineOnCovers, true)

    fun downloadBadge() = flowPrefs.getBoolean(Keys.downloadBadge, false)

    fun localBadge() = flowPrefs.getBoolean(Keys.localBadge, true)

    fun languageBadge() = flowPrefs.getBoolean(Keys.languageBadge, false)

    fun sourceBadge() = flowPrefs.getBoolean(Keys.sourceBadge, false)

    fun filterDownloaded() = flowPrefs.getInt(Keys.filterDownloaded, 0)

    fun filterUnread() = flowPrefs.getInt(Keys.filterUnread, 0)

    fun filterCompleted() = flowPrefs.getInt(Keys.filterCompleted, 0)

    fun filterBookmarked() = flowPrefs.getInt("pref_filter_bookmarked_key", 0)

    fun filterTracked() = flowPrefs.getInt(Keys.filterTracked, 0)

    fun filterTracking(trackerId: Int) = flowPrefs.getInt(LibraryTrackerFilter.prefKey(trackerId), TriStateFilterState.IGNORE.rawValue)

    fun filterTrackingStates(trackerIds: Collection<Int>): Map<Int, TriStateFilterState> =
        trackerIds.associateWith { TriStateFilterState.fromRawValue(filterTracking(it).get()) }

    fun hasActiveTrackerFilters(trackerIds: Collection<Int>): Boolean =
        LibraryTrackerFilter.hasActive(filterTracked().get(), filterTrackingStates(trackerIds))

    fun clearTrackerFilters(trackerIds: Collection<Int>) {
        filterTracked().set(TriStateFilterState.IGNORE.rawValue)
        trackerIds.forEach { filterTracking(it).set(TriStateFilterState.IGNORE.rawValue) }
    }

    fun filterMangaType() = flowPrefs.getInt(Keys.filterMangaType, 0)

    fun showEmptyCategoriesWhileFiltering() = flowPrefs.getBoolean(Keys.showEmptyCategoriesFiltering, false)

    fun librarySortingMode() = flowPrefs.getInt("library_sorting_mode", 0)

    fun librarySortingAscending() = flowPrefs.getBoolean("library_sorting_ascending", true)

    fun randomSortSeed() = flowPrefs.getInt(Keys.randomSortSeed, 0)

    fun automaticExtUpdates() = flowPrefs.getBoolean(Keys.automaticExtUpdates, true)

    fun extensionRepos() = flowPrefs.getStringSet("extension_repos", emptySet())

    /**
     * Cached display metadata (proper name, website, discord) for extension repos, keyed by
     * the repo's literal index URL (exactly as stored in [extensionRepos]). Populated as a
     * side effect whenever a repo's store metadata is fetched, since the legacy
     * index.min.json format carries none of this itself.
     */
    fun extensionRepoMetadata() =
        flowPrefs.getObject(
            "extension_repo_metadata",
            object : Serializer<Map<String, RepoMetadata>> {
                private val metadataJson = Json { ignoreUnknownKeys = true }

                override fun serialize(value: Map<String, RepoMetadata>): String = metadataJson.encodeToString(value)

                override fun deserialize(serialized: String): Map<String, RepoMetadata> =
                    try {
                        metadataJson.decodeFromString(serialized)
                    } catch (e: Exception) {
                        emptyMap()
                    }
            },
            emptyMap(),
        )

    fun installedExtensionsOrder() = flowPrefs.getInt(Keys.installedExtensionsOrder, InstalledExtensionsOrder.Name.value)

    fun showBrowseSearchHistory() = flowPrefs.getBoolean(Keys.showBrowseSearchHistory, true)

    /** Recent browse queries, newest first. Global search and per source search share the one list. */
    fun browseSearchHistory() =
        flowPrefs.getObject(
            Keys.browseSearchHistory,
            object : Serializer<List<SearchHistoryEntry>> {
                override fun serialize(value: List<SearchHistoryEntry>): String = Json.encodeToString(value)

                override fun deserialize(serialized: String): List<SearchHistoryEntry> =
                    try {
                        Json.decodeFromString(serialized)
                    } catch (e: Exception) {
                        emptyList()
                    }
            },
            emptyList(),
        )

    /** User-named, permanently saved query/filter presets - unlike [browseSearchHistory], never auto-trimmed. */
    fun savedSearches() =
        flowPrefs.getObject(
            Keys.savedSearches,
            object : Serializer<List<SearchHistoryEntry>> {
                override fun serialize(value: List<SearchHistoryEntry>): String = Json.encodeToString(value)

                override fun deserialize(serialized: String): List<SearchHistoryEntry> =
                    try {
                        Json.decodeFromString(serialized)
                    } catch (e: Exception) {
                        emptyList()
                    }
            },
            emptyList(),
        )

    fun migrationSourceOrder() = flowPrefs.getInt("migration_source_order", Values.MigrationSourceOrder.Alphabetically.value)

    fun collapsedCategories() = flowPrefs.getStringSet("collapsed_categories", mutableSetOf())

    fun collapsedDynamicCategories() = flowPrefs.getStringSet("collapsed_dynamic_categories", mutableSetOf())

    fun collapsedDynamicAtBottom() = flowPrefs.getBoolean("collapsed_dynamic_at_bottom", false)

    fun hiddenSources() = flowPrefs.getStringSet("hidden_catalogues", mutableSetOf())

    fun pinnedCatalogues() = flowPrefs.getStringSet("pinned_catalogues", mutableSetOf())

    fun saveChaptersAsCBZ() = flowPrefs.getBoolean("save_chapter_as_cbz", true)

    fun inMemoryCbzPacking() = flowPrefs.getBoolean(Keys.inMemoryCbzPacking, true)

    fun migrateDownloadsInPlace() = flowPrefs.getBoolean(Keys.migrateDownloadsInPlace, true)

    fun splitTallImages() = flowPrefs.getBoolean("split_tall_images", true)

    fun saveComicInfo() = flowPrefs.getBoolean("save_comic_info", true)

    fun numberOfConcurrentSourceDownloads() = flowPrefs.getInt("concurrent_source_downloads", 5)

    fun parallelChapterDownloads() = flowPrefs.getBoolean("parallel_chapter_downloads", true)

    fun numberOfConcurrentPageDownloads() = flowPrefs.getInt("concurrent_page_downloads", 5)

    fun downloadNewChapters() = flowPrefs.getBoolean(Keys.downloadNew, false)

    fun downloadNewUnreadChaptersOnly() = flowPrefs.getBoolean(Keys.downloadNewUnreadChaptersOnly, false)

    fun downloadNewChaptersInCategories() = flowPrefs.getStringSet("download_new_categories", emptySet())

    fun excludeCategoriesInDownloadNew() = flowPrefs.getStringSet("download_new_categories_exclude", emptySet())

    fun autoDownloadWhileReading() = flowPrefs.getInt("auto_download_while_reading", 0)

    fun defaultCategory() = prefs.getInt(Keys.defaultCategory, -2)

    fun skipRead() = prefs.getBoolean(Keys.skipRead, false)

    fun skipFiltered() = prefs.getBoolean(Keys.skipFiltered, true)

    fun skipDupe() = flowPrefs.getBoolean("skip_dupe", false)

    fun useBiometrics() = flowPrefs.getBoolean(Keys.useBiometrics, false)

    fun lockAfter() = flowPrefs.getInt(Keys.lockAfter, 0)

    fun lastUnlock() = flowPrefs.getLong(Keys.lastUnlock, 0)

    fun secureScreen() = flowPrefs.getEnum("secure_screen_v2", Values.SecureScreenMode.INCOGNITO)

    fun hideNotificationContent() = prefs.getBoolean(Keys.hideNotificationContent, false)

    fun removeArticles() = flowPrefs.getBoolean(Keys.removeArticles, false)

    fun migrateFlags() = flowPrefs.getInt("migrate_flags", MigrationFlags.DEFAULT)

    fun trustedExtensions() = flowPrefs.getStringSet("trusted_extensions", emptySet())

    // using string instead of set so it is ordered
    fun migrationSources() = flowPrefs.getString("migrate_sources", "")

    fun useSourceWithMost() = flowPrefs.getBoolean("use_source_with_most", false)

    fun migrationDeepSearch() = flowPrefs.getBoolean("migration_deep_search", false)

    fun migrationHideUnmatched() = flowPrefs.getBoolean("migration_hide_unmatched", false)

    fun migrationHideWithoutUpdates() = flowPrefs.getBoolean("migration_hide_without_updates", false)

    fun skipPreMigration() = flowPrefs.getBoolean(Keys.skipPreMigration, false)

    fun defaultMangaOrder() = flowPrefs.getString("default_manga_order", "")

    fun refreshCoversToo() = flowPrefs.getBoolean(Keys.refreshCoversToo, true)

    fun autoUpdateMetadata() = flowPrefs.getBoolean(Keys.autoUpdateMetadata, false)

    fun autoUpdateMangaTitles() = flowPrefs.getBoolean(Keys.autoUpdateMangaTitles, false)

    fun notifyHiatusReturnAndFinale() = flowPrefs.getBoolean(Keys.notifyHiatusReturnAndFinale, true)

    fun extensionUpdatesCount() = flowPrefs.getInt("ext_updates_count", 0)

    fun recentsViewType() = flowPrefs.getInt("recents_view_type", 0)

    fun showRecentsDownloads() = flowPrefs.getEnum(Keys.showDLsInRecents, RecentMangaAdapter.ShowRecentsDLs.All)

    fun showRecentsRemHistory() = flowPrefs.getBoolean(Keys.showRemHistoryInRecents, true)

    fun showReadInAllRecents() = flowPrefs.getBoolean(Keys.showReadInAllRecents, false)

    fun showUpdatedTime() = flowPrefs.getBoolean(Keys.showUpdatedTime, false)

    fun sortFetchedTime() = flowPrefs.getBoolean("sort_fetched_time", false)

    fun collapseGroupedUpdates() = flowPrefs.getBoolean("group_chapters_updates", false)

    fun groupChaptersHistory() = flowPrefs.getEnum("group_chapters_history_type", RecentsPresenter.GroupType.ByWeek)

    fun collapseGroupedHistory() = flowPrefs.getBoolean("collapse_group_history", true)

    fun showTitleFirstInRecents() = flowPrefs.getBoolean(Keys.showTitleFirstInRecents, false)

    fun showChapterThumbnailsInRecents() = flowPrefs.getBoolean(Keys.showChapterThumbnailsInRecents, true)

    fun filterUpdatesDownloaded() = flowPrefs.getEnum(Keys.filterUpdatesDownloaded, TriStateFilterState.IGNORE)

    fun filterUpdatesUnread() = flowPrefs.getEnum(Keys.filterUpdatesUnread, TriStateFilterState.IGNORE)

    fun filterUpdatesStarted() = flowPrefs.getEnum(Keys.filterUpdatesStarted, TriStateFilterState.IGNORE)

    fun filterUpdatesBookmarked() = flowPrefs.getEnum(Keys.filterUpdatesBookmarked, TriStateFilterState.IGNORE)

    fun updatesFilterState() =
        UpdatesFilterState(
            downloaded = filterUpdatesDownloaded().get(),
            unread = filterUpdatesUnread().get(),
            started = filterUpdatesStarted().get(),
            bookmarked = filterUpdatesBookmarked().get(),
        )

    fun swipeChapterToEndAction() = flowPrefs.getEnum(Keys.swipeChapterToEndAction, ChapterSwipeAction.DEFAULT_TO_END)

    fun swipeChapterToStartAction() = flowPrefs.getEnum(Keys.swipeChapterToStartAction, ChapterSwipeAction.DEFAULT_TO_START)

    fun lastExtCheck() = flowPrefs.getLong("last_ext_check", 0)

    fun lastAppCheck() = flowPrefs.getLong("last_app_check", 0)

    fun skipUpdateVersion() = flowPrefs.getString(Keys.skipUpdateVersion, "")

    fun confirmMassDownload() = flowPrefs.getBoolean(Keys.confirmMassDownload, true)

    fun checkForBetas() = flowPrefs.getBoolean("check_for_betas", BuildConfig.BETA)

    fun unreadBadgeType() = flowPrefs.getInt("unread_badge_type", 2)

    fun categoryNumberOfItems() = flowPrefs.getBoolean(Keys.categoryNumberOfItems, false)

    fun hideStartReadingButton() = flowPrefs.getBoolean("hide_reading_button", false)

    fun alwaysShowChapterTransition() = flowPrefs.getBoolean(Keys.alwaysShowChapterTransition, true)

    fun showChapterDiscussions() = flowPrefs.getBoolean(Keys.showChapterDiscussions, false)

    fun deleteRemovedChapters() = flowPrefs.getInt(Keys.deleteRemovedChapters, 0)

    fun removeBookmarkedChapters() = flowPrefs.getBoolean("pref_remove_bookmarked", false)

    fun removeExcludeCategories() = flowPrefs.getStringSet("remove_exclude_categories", emptySet())

    fun showAllCategories() = flowPrefs.getBoolean("show_all_categories", true)

    fun showAllCategoriesWhenSearchingSingleCategory() = flowPrefs.getBoolean("show_all_categories_when_searching_single_category", false)

    fun hopperGravity() = flowPrefs.getInt("hopper_gravity", 0)

    fun filterOrder() = flowPrefs.getString("filter_order", FilterBottomSheet.Filters.DEFAULT_ORDER)

    fun hopperLongPressAction() = flowPrefs.getInt(Keys.hopperLongPress, 0)

    fun hideHopper() = flowPrefs.getBoolean("hide_hopper", false)

    fun autohideHopper() = flowPrefs.getBoolean(Keys.autoHideHopper, true)

    fun groupLibraryBy() = flowPrefs.getInt("group_library_by", 0)

    fun showCategoryInTitle() = flowPrefs.getBoolean("category_in_title", false)

    fun onlySearchPinned() = flowPrefs.getBoolean(Keys.onlySearchPinned, false)

    fun fetchMangaChapters() = flowPrefs.getBoolean(Keys.fetchMangaChapters, false)

    fun onlySearchWithResults() = flowPrefs.getBoolean(Keys.onlySearchWithResults, false)

    fun hideInLibraryItems() = flowPrefs.getBoolean("browse_hide_in_library_items", false)

    fun showDuplicateInLibraryItems() = flowPrefs.getBoolean("browse_show_duplicate_in_library_items", false)

    fun expandSourceMangaDescription() = flowPrefs.getBoolean(Keys.expandSourceMangaDescription, false)

    // Tutorial preferences
    fun shownFilterTutorial() = flowPrefs.getBoolean("shown_filter_tutorial", false)

    fun shownChapterSwipeTutorial() = flowPrefs.getBoolean("shown_swipe_tutorial", false)

    fun shownDownloadQueueTutorial() = flowPrefs.getBoolean("shown_download_queue", false)

    fun shownLongPressCategoryTutorial() = flowPrefs.getBoolean("shown_long_press_category", false)

    fun shownHopperSwipeTutorial() = flowPrefs.getBoolean("shown_hopper_swipe", false)

    fun shownDownloadSwipeTutorial() = flowPrefs.getBoolean("shown_download_tutorial", false)

    fun hideBottomNavOnScroll() = flowPrefs.getBoolean(Keys.hideBottomNavOnScroll, true)

    fun sideNavIconAlignment() = flowPrefs.getInt(Keys.sideNavIconAlignment, 1)

    fun sideNavExpanded() = flowPrefs.getBoolean(Keys.sideNavExpanded, true)

    fun showNsfwSources() = flowPrefs.getBoolean(Keys.showNsfwSource, true)

    fun maxContentRating() = flowPrefs.getEnum(Keys.maxContentRating, ContentRating.Adults)

    fun enabledContentWarnings() = flowPrefs.getStringSet(Keys.enabledContentWarnings, ContentWarning.ALL_NAMES)

    fun applyContentWarningsToInstalled() = flowPrefs.getBoolean(Keys.applyContentWarningsToInstalled, true)

    fun getEnabledContentWarnings(): Set<ContentWarning> = ContentWarning.fromNames(enabledContentWarnings().get())

    fun migrateContentRatingPreferences() {
        if (maxContentRating().isSet() || enabledContentWarnings().isSet()) return
        val legacyPref = showNsfwSources()
        if (!legacyPref.isSet()) return
        val migrated = migrateLegacyShowNsfwSource(legacyPref.get())
        maxContentRating().set(migrated.maxContentRating)
        enabledContentWarnings().set(migrated.enabledContentWarnings.mapTo(linkedSetOf()) { it.name })
    }

    fun syncLegacyShowNsfwSource() {
        val state =
            ContentFilterState(
                maxContentRating = maxContentRating().get(),
                enabledContentWarnings = getEnabledContentWarnings(),
            )
        showNsfwSources().set(state.allowsNsfw())
    }

    fun themeMangaDetails() = prefs.getBoolean(Keys.themeMangaDetails, true)

    fun renderDescriptionImages() = flowPrefs.getBoolean(Keys.renderDescriptionImages, true)

    fun showChapterMissingWarnings() = flowPrefs.getBoolean(Keys.showChapterMissingWarnings, true)

    fun useLargeToolbar() = flowPrefs.getBoolean("use_large_toolbar", true)

    fun blurBarsEnabled() = flowPrefs.getBoolean("blur_bars", false)

    fun dohProvider() = prefs.getInt(Keys.dohProvider, -1)

    fun verboseLogging() = flowPrefs.getBoolean(Keys.verboseLogging, BuildConfig.DEBUG)

    fun redactSensitiveHeaders() = flowPrefs.getBoolean(Keys.redactSensitiveHeaders, true)

    private val userAgent by lazy { flowPrefs.getString("default_user_agent", WebViewUtil.getDefaultUserAgent()) }

    fun defaultUserAgent() = userAgent

    fun showSeriesInShortcuts() = prefs.getBoolean(Keys.showSeriesInShortcuts, true)

    fun showSourcesInShortcuts() = prefs.getBoolean(Keys.showSourcesInShortcuts, true)

    fun openChapterInShortcuts() = prefs.getBoolean(Keys.openChapterInShortcuts, true)

    fun incognitoMode() = flowPrefs.getBoolean(Keys.incognitoMode, false)

    /** Package names of extensions that have per-extension incognito mode enabled. */
    fun incognitoExtensions() = flowPrefs.getStringSet(Keys.incognitoExtensions, mutableSetOf())

    fun hasPromptedBeforeUpdateAll() = flowPrefs.getBoolean("has_prompted_update_all", false)

    fun sideNavMode() = flowPrefs.getInt(Keys.sideNavMode, 0)

    fun appShouldAutoUpdate() = prefs.getInt(Keys.shouldAutoUpdate, AppDownloadInstallJob.ONLY_ON_UNMETERED)

    fun autoUpdateExtensions() = prefs.getInt(Keys.autoUpdateExtensions, AppDownloadInstallJob.ONLY_ON_UNMETERED)

    fun extensionInstaller() =
        flowPrefs.getInt(
            "extension_installer",
            if (context.hasMiuiPackageInstaller) {
                ExtensionInstaller.LEGACY
            } else {
                ExtensionInstaller.PACKAGE_INSTALLER
            },
        )

    fun forceBypassCloudflare() = prefs.getBoolean(Keys.forceBypassCloudflare, false)

    fun flareSolverrUrl() = prefs.getString(Keys.flareSolverrUrl, "").orEmpty().trim()

    fun useFlareSolverr() = prefs.getBoolean(Keys.useFlareSolverr, false)

    fun filterChapterByRead() = flowPrefs.getInt(Keys.defaultChapterFilterByRead, Manga.SHOW_ALL)

    fun filterChapterByDownloaded() = flowPrefs.getInt(Keys.defaultChapterFilterByDownloaded, Manga.SHOW_ALL)

    fun filterChapterByBookmarked() = flowPrefs.getInt(Keys.defaultChapterFilterByBookmarked, Manga.SHOW_ALL)

    fun filterChapterByAccess() = flowPrefs.getInt(Keys.defaultChapterFilterByAccess, Manga.SHOW_ALL)

    fun sortChapterOrder() = flowPrefs.getInt(Keys.defaultChapterSortBySourceOrNumber, Manga.CHAPTER_SORTING_SOURCE)

    fun hideChapterTitlesByDefault() = flowPrefs.getBoolean(Keys.hideChapterTitles, false)

    fun showChapterThumbnailsByDefault() = flowPrefs.getBoolean(Keys.showChapterThumbnailsByDefault, true)

    fun chaptersDescAsDefault() = flowPrefs.getBoolean(Keys.chaptersDescAsDefault, true)

    fun sortChapterByAscendingOrDescending() = prefs.getInt(Keys.defaultChapterSortByAscendingOrDescending, Manga.CHAPTER_SORT_DESC)

    fun coverRatios() = flowPrefs.getStringSet(Keys.coverRatios, emptySet())

    fun coverColors() = flowPrefs.getStringSet(Keys.coverColors, emptySet())

    fun useStaggeredGrid() = flowPrefs.getBoolean("use_staggered_grid", false)

    fun separateBackupsDirectory() = flowPrefs.getString(Keys.separateBackupsDirectory, "")

    fun backupEncryptionEnabled() = flowPrefs.getBoolean(Keys.backupEncryptionEnabled, false)

    fun backupEncryptionPassphrase() = flowPrefs.getString(Keys.backupEncryptionPassphrase, "")

    fun syncExcludeDevicePreferences() = flowPrefs.getBoolean(Keys.syncExcludeDevicePreferences, true)

    fun syncDeviceSkipKeys() = flowPrefs.getStringSet(Keys.syncDeviceSkipKeys, emptySet())

    fun syncYomiHost() = flowPrefs.getString(Keys.syncYomiHost, "")

    fun syncYomiApiKey() = flowPrefs.getString(Keys.syncYomiApiKey, "")

    fun syncYomiCursor() = flowPrefs.getString(Keys.syncYomiCursor, "")

    fun syncDeviceId() = flowPrefs.getString(Keys.syncDeviceId, "")

    fun webDavUrl() = flowPrefs.getString(Keys.webDavUrl, "")

    fun webDavUsername() = flowPrefs.getString(Keys.webDavUsername, "")

    fun webDavPassword() = flowPrefs.getString(Keys.webDavPassword, "")

    fun webDavRemotePath() = flowPrefs.getString(Keys.webDavRemotePath, "akaread-sync.akabk")

    fun webDavLastEtag() = flowPrefs.getString(Keys.webDavLastEtag, "")

    fun googleDriveClientId() = flowPrefs.getString(Keys.googleDriveClientId, "")

    fun googleDriveAccessToken() = flowPrefs.getString(Keys.googleDriveAccessToken, "")

    fun googleDriveRefreshToken() = flowPrefs.getString(Keys.googleDriveRefreshToken, "")

    fun koSyncServerUrl() = flowPrefs.getString(Keys.koSyncServerUrl, "")

    fun koSyncUsername() = flowPrefs.getString(Keys.koSyncUsername, "")

    fun koSyncPasswordHash() = flowPrefs.getString(Keys.koSyncPasswordHash, "")

    fun koSyncDeviceName() = flowPrefs.getString(Keys.koSyncDeviceName, "")

    fun excludeBlankScanlators() = flowPrefs.getBoolean(Keys.excludeBlankScanlators, false)

    fun syncReadAcrossDuplicateChapters() = flowPrefs.getBoolean(Keys.syncReadAcrossDuplicateChapters, true)

    fun enableDownloadFallback() = flowPrefs.getBoolean(Keys.enableDownloadFallback, true)

    fun freezeFinishedSeriesStats() = flowPrefs.getBoolean(Keys.freezeFinishedSeriesStats, false)

    fun dailyReadingGoalMinutes() = flowPrefs.getInt(Keys.dailyReadingGoalMinutes, 15)

    fun readerShowPageDogEar() = flowPrefs.getBoolean(Keys.readerShowPageDogEar, true)

    fun readerDefaultBookmarkTag() = flowPrefs.getString(Keys.readerDefaultBookmarkTag, "favorite")

    fun readerThumbnailGridColumns() = flowPrefs.getInt(Keys.readerThumbnailGridColumns, 3)

    fun groupChaptersByVolume() = flowPrefs.getBoolean(Keys.groupChaptersByVolume, false)

    fun guidedViewEnabled() = flowPrefs.getBoolean(Keys.guidedViewEnabled, false)

    fun smartWebtoonGutterSplit() = flowPrefs.getBoolean(Keys.smartWebtoonGutterSplit, true)

    fun owOcrEndpointUrl() = flowPrefs.getString(Keys.owOcrEndpointUrl, "")

    fun pdfRenderScale() = flowPrefs.getFloat(Keys.pdfRenderScale, 2.0f)

    fun offlineMode(): Preference<Boolean> = flowPrefs.getBoolean(Keys.offlineMode, false)

    fun liveUpdateNotifications(): Preference<Boolean> = flowPrefs.getBoolean(Keys.liveUpdateNotifications, true)

    fun themeColoredAmoled(): Preference<Boolean> = flowPrefs.getBoolean(Keys.themeColoredAmoled, false)

    fun customThemesJson(): Preference<String> = flowPrefs.getString(Keys.customThemesJson, "")

    fun activeLightCustomThemeId(): Preference<String> = flowPrefs.getString(Keys.activeLightCustomThemeId, "")

    fun activeDarkCustomThemeId(): Preference<String> = flowPrefs.getString(Keys.activeDarkCustomThemeId, "")

    fun downloadScheduleEnabled() = flowPrefs.getBoolean(Keys.downloadScheduleEnabled, false)

    fun downloadScheduleStartMinutes() = flowPrefs.getInt(Keys.downloadScheduleStartMinutes, 23 * 60)

    fun downloadScheduleEndMinutes() = flowPrefs.getInt(Keys.downloadScheduleEndMinutes, 6 * 60)

    fun downloadScheduleRequireCharging() = flowPrefs.getBoolean(Keys.downloadScheduleRequireCharging, false)

    fun downloadScheduleRequireBatteryNotLow() = flowPrefs.getBoolean(Keys.downloadScheduleRequireBatteryNotLow, true)

    fun downloadScheduleRequireUnmetered() = flowPrefs.getBoolean(Keys.downloadScheduleRequireUnmetered, true)

    fun splitLocalTankobonArchives() = flowPrefs.getBoolean(Keys.splitLocalTankobonArchives, true)

    fun ereaderExportPreset() = flowPrefs.getString(Keys.ereaderExportPreset, "ORIGINAL")

    fun downloadIndexMigrated() = flowPrefs.getBoolean(Keys.downloadIndexMigrated, false)

    fun calibreLastHost() = flowPrefs.getString(Keys.calibreLastHost, "")

    fun calibreLastPort() = flowPrefs.getInt(Keys.calibreLastPort, 9090)

    fun calibreWirelessPassword() = flowPrefs.getString(Keys.calibreWirelessPassword, "")

    fun calibreAllowRemoteDelete() = flowPrefs.getBoolean(Keys.calibreAllowRemoteDelete, false)

    fun castReceiverPort() = flowPrefs.getInt(Keys.castReceiverPort, 8765)

    fun castFitMode() = flowPrefs.getString(Keys.castFitMode, "fit_screen")

    fun castOrientation() = flowPrefs.getString(Keys.castOrientation, "normal")
}
