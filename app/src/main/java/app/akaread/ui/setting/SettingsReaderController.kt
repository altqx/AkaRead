package app.akaread.ui.setting

import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.getSystemService
import androidx.preference.PreferenceScreen
import app.akaread.R
import app.akaread.data.ocr.SrsVocabBuilder
import app.akaread.data.preference.PreferenceValues
import app.akaread.data.preference.asImmediateFlow
import app.akaread.data.preference.asImmediateFlowIn
import app.akaread.di.AppGraph
import app.akaread.ui.reader.ocr.ReaderOcrCoordinator
import app.akaread.ui.reader.settings.AutoWebtoonMode
import app.akaread.ui.reader.settings.FlashColor
import app.akaread.ui.reader.settings.OrientationType
import app.akaread.ui.reader.settings.PageLayout
import app.akaread.ui.reader.settings.ReaderBackgroundColor
import app.akaread.ui.reader.settings.ReaderBottomButton
import app.akaread.ui.reader.settings.ReadingModeType
import app.akaread.ui.reader.settings.ScheduledColorFilter
import app.akaread.ui.reader.viewer.ViewerNavigation
import app.akaread.ui.reader.viewer.webgpu.WebGpuColorizationPreset
import app.akaread.ui.reader.viewer.webgpu.WebGpuDownscaler
import app.akaread.ui.reader.viewer.webgpu.WebGpuEinkPreset
import app.akaread.ui.reader.viewer.webgpu.WebGpuTransitionAnimation
import app.akaread.ui.reader.viewer.webgpu.WebGpuUpscaler
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.readersettings.ReaderSettingsScreen
import app.akaread.util.lang.addBetaTag
import app.akaread.util.system.isTablet
import app.akaread.util.system.toast
import app.akaread.util.view.activityBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.akaread.data.preference.PreferenceKeys as Keys

class SettingsReaderController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.reader

    @Composable
    override fun ComposeContent() {
        val context = LocalContext.current
        val coroutineScope = rememberCoroutineScope()
        val yomitanDictionaryStore = remember { AppGraph.get().yomitanDictionaryStore }
        val srsVocabBuilder = remember { AppGraph.get().srsVocabBuilder }
        var loadedDictCount by remember { mutableIntStateOf(yomitanDictionaryStore.loadedDictionaries.size) }
        var loadedTermCount by remember { mutableIntStateOf(yomitanDictionaryStore.termCount) }
        var srsCardCount by remember { mutableIntStateOf(srsVocabBuilder.getCards().size) }

        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) {
                ReaderOcrCoordinator.reloadPersistedDictionaries(context, yomitanDictionaryStore)
            }
            loadedDictCount = yomitanDictionaryStore.loadedDictionaries.size
            loadedTermCount = yomitanDictionaryStore.termCount
        }

        val importYomitanLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        val meta =
                            context.contentResolver.openInputStream(uri)?.use { stream ->
                                ReaderOcrCoordinator.persistAndImportZip(context, yomitanDictionaryStore, stream)
                            } ?: error("Unable to read selected dictionary archive")
                        val dictCount = yomitanDictionaryStore.loadedDictionaries.size
                        val termCount = yomitanDictionaryStore.termCount
                        withContext(Dispatchers.Main) {
                            loadedDictCount = dictCount
                            loadedTermCount = termCount
                            context.toast("Imported ${meta.title} ($termCount terms)")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        withContext(Dispatchers.Main) {
                            context.toast("Dictionary import failed: ${e.message ?: "Unknown error"}")
                        }
                    }
                }
            }

        val exportSrsTsvLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/tab-separated-values")) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        val cards = srsVocabBuilder.getCards()
                        val tsv = SrsVocabBuilder.exportAnkiTsv(cards)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(tsv.toByteArray(Charsets.UTF_8))
                        } ?: error("Unable to open export file")
                        withContext(Dispatchers.Main) {
                            srsCardCount = cards.size
                            context.toast("Exported ${cards.size} SRS cards")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        withContext(Dispatchers.Main) {
                            context.toast("SRS export failed: ${e.message ?: "Unknown error"}")
                        }
                    }
                }
            }

        val yomitanSummary =
            if (loadedDictCount > 0) {
                "$loadedDictCount loaded ($loadedTermCount terms)"
            } else {
                "Import a Yomitan .zip dictionary"
            }
        val srsSummary =
            if (srsCardCount > 0) {
                "$srsCardCount saved cards ready to export"
            } else {
                "No saved vocabulary cards yet"
            }

        ReaderSettingsScreen(
            preferences = preferences,
            yomitanDictionarySummary = yomitanSummary,
            onImportYomitanDictionaryClick = {
                importYomitanLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            },
            hasLoadedYomitanDictionaries = loadedDictCount > 0,
            onClearYomitanDictionariesClick = {
                coroutineScope.launch(Dispatchers.IO) {
                    try {
                        ReaderOcrCoordinator.clearPersistedDictionaries(context, yomitanDictionaryStore)
                        val dictCount = yomitanDictionaryStore.loadedDictionaries.size
                        val termCount = yomitanDictionaryStore.termCount
                        withContext(Dispatchers.Main) {
                            loadedDictCount = dictCount
                            loadedTermCount = termCount
                            context.toast("Cleared Yomitan dictionaries")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        withContext(Dispatchers.Main) {
                            context.toast("Failed to clear dictionaries: ${e.message ?: "Unknown error"}")
                        }
                    }
                }
            },
            srsDeckSummary = srsSummary,
            onExportSrsAnkiTsvClick = {
                val count = srsVocabBuilder.getCards().size
                srsCardCount = count
                if (count == 0) {
                    context.toast("No SRS cards to export")
                } else {
                    exportSrsTsvLauncher.launch("akaread_srs_vocab.tsv")
                }
            },
            contentPadding = contentPaddingValues(),
        )
    }

    // Settings search indexes via setupPreferenceScreen; the Compose UI path never calls it.
    override fun setupPreferenceScreen(screen: PreferenceScreen) =
        screen.apply {
            titleRes = R.string.reader

            preferenceCategory {
                titleRes = R.string.general
                intListPreference(activity) {
                    key = Keys.defaultReadingMode
                    titleRes = R.string.default_reading_mode
                    entriesRes =
                        ReadingModeType.entries
                            .drop(1)
                            .map { value -> value.stringRes }
                            .toTypedArray()
                    entryValues =
                        ReadingModeType.entries
                            .drop(1)
                            .map { value -> value.flagValue }
                    defaultValue = 2
                }
                intListPreference(activity) {
                    key = Keys.autoDetectWebtoonMode
                    titleRes = R.string.posture_auto_webtoon_title
                    entriesRes = AutoWebtoonMode.entries.map { it.stringRes }.toTypedArray()
                    entryValues = AutoWebtoonMode.entries.map { it.prefValue }
                    defaultValue = AutoWebtoonMode.OFF.prefValue
                }
                preference {
                    key = Keys.autoWebtoonAspectThreshold
                    titleRes = R.string.posture_auto_webtoon_threshold
                }
                switchPreference {
                    key = Keys.autoWebtoonOverrideSourceHint
                    titleRes = R.string.posture_auto_webtoon_override_source
                    summaryRes = R.string.posture_auto_webtoon_override_source_summary
                    defaultValue = false
                }
                intListPreference(activity) {
                    key = Keys.doubleTapAnimationSpeed
                    titleRes = R.string.double_tap_anim_speed
                    entries =
                        listOf(
                            context.getString(R.string.no_animation),
                            context.getString(
                                R.string.fast,
                            ),
                            context.getString(R.string.normal),
                        )
                    entryValues = listOf(1, 250, 500) // using a value of 0 breaks the image viewer, so
                    // min is 1
                    defaultValue = 500
                }
                switchPreference {
                    key = Keys.showNavigationOverlayOnStart
                    titleRes = R.string.pref_show_navigation_mode
                    summaryRes = R.string.pref_show_navigation_mode_summary
                    defaultValue = false
                }
                switchPreference {
                    key = Keys.enableTransitions
                    titleRes = R.string.animate_page_transitions
                    defaultValue = true
                }
                switchPreference {
                    bindTo(preferences.highQualityRenderer())
                    titleRes = R.string.high_quality_renderer
                    summaryRes = R.string.high_quality_renderer_summary
                }
                listPreference(activity) {
                    bindTo(preferences.webgpuUpscaler())
                    titleRes = R.string.webgpu_upscaler
                    entriesRes =
                        arrayOf(
                            R.string.webgpu_sampler_catmull_rom,
                            R.string.webgpu_sampler_box,
                        )
                    entryValues = WebGpuUpscaler.entries.map { it.prefValue }
                    visibleIf(preferences.highQualityRenderer()) { it }
                }
                listPreference(activity) {
                    bindTo(preferences.webgpuDownscaler())
                    titleRes = R.string.webgpu_downscaler
                    entriesRes =
                        arrayOf(
                            R.string.webgpu_sampler_box,
                            R.string.webgpu_sampler_catmull_rom,
                        )
                    entryValues = WebGpuDownscaler.entries.map { it.prefValue }
                    visibleIf(preferences.highQualityRenderer()) { it }
                }
                listPreference(activity) {
                    bindTo(preferences.webgpuTransitionAnimation())
                    titleRes = R.string.webgpu_transition_animation
                    entriesRes =
                        arrayOf(
                            R.string.webgpu_transition_basic,
                            R.string.webgpu_transition_flip,
                            R.string.webgpu_transition_flip_left,
                            R.string.webgpu_transition_flip_right,
                            R.string.webgpu_transition_stack_left,
                            R.string.webgpu_transition_stack_right,
                            R.string.webgpu_transition_stack_up,
                            R.string.webgpu_transition_stack_down,
                            R.string.webgpu_transition_sphere,
                            R.string.webgpu_transition_cube_inside,
                            R.string.webgpu_transition_cube_outside,
                            R.string.webgpu_transition_fade,
                            R.string.webgpu_transition_fade_white,
                            R.string.webgpu_transition_none,
                        )
                    entryValues = WebGpuTransitionAnimation.entries.map { it.prefValue }
                    visibleIf(preferences.highQualityRenderer()) { it }
                }
                switchPreference {
                    bindTo(preferences.webgpuAnime4k())
                    titleRes = R.string.webgpu_anime4k
                    summaryRes = R.string.webgpu_anime4k_summary
                    visibleIf(preferences.highQualityRenderer()) { it }
                }
                switchPreference {
                    bindTo(preferences.webgpuAutoLevels())
                    titleRes = R.string.webgpu_auto_levels
                    summaryRes = R.string.webgpu_auto_levels_summary
                    visibleIf(preferences.highQualityRenderer()) { it }
                }
                sliderPreference {
                    bindTo(preferences.webgpuAutoLevelsWhiteThreshold())
                    titleRes = R.string.webgpu_auto_levels_white_threshold
                    entryValues = (76..100 step 2).toList()
                    valueFormatter = { "$it%" }
                    visibleIf(preferences.highQualityRenderer()) { it }
                }
                sliderPreference {
                    bindTo(preferences.webgpuAutoLevelsStrength())
                    titleRes = R.string.webgpu_auto_levels_strength
                    entryValues = (10..100 step 10).toList()
                    valueFormatter = { "$it%" }
                    visibleIf(preferences.highQualityRenderer()) { it }
                }
                listPreference(activity) {
                    bindTo(preferences.webgpuColorizationPreset())
                    titleRes = R.string.webgpu_colorization_preset
                    entriesRes =
                        arrayOf(
                            R.string.webgpu_colorization_none,
                            R.string.webgpu_colorization_pale_yellow_brown,
                            R.string.webgpu_colorization_blue_carnation,
                            R.string.webgpu_colorization_violet_brown,
                        )
                    entryValues = WebGpuColorizationPreset.entries.map { it.prefValue }
                    visibleIf(preferences.highQualityRenderer()) { it }
                }
                listPreference(activity) {
                    bindTo(preferences.webgpuEinkPreset())
                    titleRes = R.string.webgpu_eink_preset
                    entriesRes =
                        arrayOf(
                            R.string.webgpu_eink_none,
                            R.string.webgpu_eink_kaleido_3,
                            R.string.webgpu_eink_grayscale_dither,
                        )
                    entryValues = WebGpuEinkPreset.entries.map { it.prefValue }
                    visibleIf(preferences.highQualityRenderer()) { it }
                }
                switchPreference {
                    key = Keys.readerShowFullMenuOnTap
                    titleRes = R.string.show_full_menu_on_tap
                    summaryRes = R.string.show_full_menu_on_tap_summary
                    defaultValue = false
                }
                multiSelectListPreferenceMat(activity) {
                    key = Keys.readerBottomButtons
                    titleRes = R.string.display_buttons_bottom_reader
                    val enumConstants = ReaderBottomButton.entries
                    entriesRes = ReaderBottomButton.entries.map { it.stringRes }.toTypedArray()
                    entryValues = enumConstants.map { it.value }
                    allSelectionRes = R.string.display_options
                    allIsAlwaysSelected = true
                    showAllLast = true
                    val defaults = ReaderBottomButton.BUTTONS_DEFAULTS.toMutableList()
                    if (context.isTablet()) {
                        defaults.add(ReaderBottomButton.ShiftDoublePage.value)
                    }
                    defaultValue = defaults
                }
                infoPreference(R.string.certain_buttons_can_be_found)
            }

            preferenceCategory {
                titleRes = R.string.display

                intListPreference(activity) {
                    key = Keys.defaultOrientationType
                    titleRes = R.string.default_orientation
                    val enumConstants = OrientationType.entries.drop(1)
                    entriesRes = enumConstants.map { it.stringRes }.toTypedArray()
                    entryValues = enumConstants.map { value -> value.flagValue }
                    defaultValue = OrientationType.FREE.flagValue
                }
                intListPreference(activity) {
                    key = Keys.readerTheme
                    titleRes = R.string.background_color
                    val enumConstants = ReaderBackgroundColor.entries
                    entriesRes = enumConstants.map { it.longStringRes ?: it.stringRes }.toTypedArray()
                    entryValues = enumConstants.map { it.prefValue }
                    defaultValue = ReaderBackgroundColor.SMART_PAGE.prefValue
                }
                switchPreference {
                    key = Keys.fullscreen
                    titleRes = R.string.fullscreen
                    defaultValue = true
                }
                switchPreference {
                    key = Keys.keepScreenOn
                    titleRes = R.string.keep_screen_on
                    defaultValue = true
                }
                switchPreference {
                    key = Keys.showPageNumber
                    titleRes = R.string.show_page_number
                    defaultValue = true
                }
                switchPreference {
                    key = Keys.readerFoldablePostures
                    titleRes = R.string.posture_foldable_enable
                    summaryRes = R.string.posture_foldable_enable_summary
                    defaultValue = true
                }
                intListPreference(activity) {
                    bindTo(preferences.landscapeCutoutBehavior())
                    title = "${context.getString(R.string.cutout_area_behavior)} (${context.getString(R.string.landscape)})"
                    entriesRes =
                        arrayOf(
                            R.string.pad_cutout_areas,
                            R.string.ignore_cutout_areas,
                        )
                    entryRange = 0..1
                    defaultValue = 0
                    isVisible =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            activity
                                ?.getSystemService<DisplayManager>()
                                ?.getDisplay(Display.DEFAULT_DISPLAY)
                                ?.cutout != null
                        } else {
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                        }
                }
                switchPreference {
                    bindTo(preferences.scheduledColorFilter())
                    titleRes = R.string.scheduled_night_color_filter
                    summaryRes = R.string.scheduled_night_color_filter_summary
                }
                val scheduleOptions = ScheduledColorFilter.halfHourOptions()
                intListPreference(activity) {
                    bindTo(preferences.scheduledColorFilterStart())
                    titleRes = R.string.scheduled_night_color_filter_start
                    entries = scheduleOptions.map { it.second }
                    entryValues = scheduleOptions.map { it.first }
                    visibleIf(preferences.scheduledColorFilter()) { it }
                }
                intListPreference(activity) {
                    bindTo(preferences.scheduledColorFilterEnd())
                    titleRes = R.string.scheduled_night_color_filter_end
                    entries = scheduleOptions.map { it.second }
                    entryValues = scheduleOptions.map { it.first }
                    visibleIf(preferences.scheduledColorFilter()) { it }
                }
            }

            preferenceCategory {
                titleRes = R.string.e_ink

                switchPreference {
                    bindTo(preferences.flashOnPageChange())
                    titleRes = R.string.flash_page_on_change
                    summaryRes = R.string.flash_page_on_change_summary
                }
                sliderPreference {
                    bindTo(preferences.flashDurationMillis())
                    titleRes = R.string.flash_duration
                    entryValues = (100..1500 step 100).toList()
                    valueFormatter = { "${it}ms" }
                    visibleIf(preferences.flashOnPageChange()) { it }
                }
                sliderPreference {
                    bindTo(preferences.flashPageInterval())
                    titleRes = R.string.flash_page_interval
                    entryValues = (1..10).toList()
                    valueFormatter = { context.resources.getQuantityString(R.plurals.pages_plural, it, it) }
                    visibleIf(preferences.flashOnPageChange()) { it }
                }
                listPreference(activity) {
                    bindTo(preferences.flashColor())
                    titleRes = R.string.flash_with
                    entriesRes =
                        arrayOf(
                            R.string.flash_black,
                            R.string.flash_white,
                            R.string.flash_white_then_black,
                        )
                    entryValues =
                        listOf(
                            FlashColor.BLACK.name,
                            FlashColor.WHITE.name,
                            FlashColor.WHITE_BLACK.name,
                        )
                    visibleIf(preferences.flashOnPageChange()) { it }
                }
                switchPreference {
                    bindTo(preferences.epdWaveformControl())
                    titleRes = R.string.epd_waveform_control
                    summaryRes = R.string.epd_waveform_control_summary
                }
                switchPreference {
                    bindTo(preferences.epdPreferRegal())
                    titleRes = R.string.epd_prefer_regal
                    summaryRes = R.string.epd_prefer_regal_summary
                    visibleIf(preferences.epdWaveformControl()) { it }
                }
                sliderPreference {
                    bindTo(preferences.epdFullRefreshInterval())
                    titleRes = R.string.epd_full_refresh_interval
                    entryValues = (0..20).toList()
                    valueFormatter = { count ->
                        if (count == 0) {
                            context.getString(R.string.epd_full_refresh_off)
                        } else {
                            context.resources.getQuantityString(R.plurals.pages_plural, count, count)
                        }
                    }
                    visibleIf(preferences.epdWaveformControl()) { it }
                }
                switchPreference {
                    bindTo(preferences.frontlightEdgeGestures())
                    titleRes = R.string.frontlight_edge_gestures
                    summaryRes = R.string.frontlight_edge_gestures_summary
                }
            }

            preferenceCategory {
                titleRes = R.string.background_music

                switchPreference {
                    bindTo(preferences.readerBackgroundMusicEnabled())
                    titleRes = R.string.background_music
                    summaryRes = R.string.background_music_summary
                }
                sliderPreference {
                    bindTo(preferences.readerBackgroundMusicVolume())
                    titleRes = R.string.background_music_volume
                    entryValues = (0..100 step 5).toList()
                    valueFormatter = { "$it%" }
                    visibleIf(preferences.readerBackgroundMusicEnabled()) { it }
                }
            }

            preferenceCategory {
                titleRes = R.string.reading

                switchPreference {
                    key = Keys.skipRead
                    titleRes = R.string.skip_read_chapters
                    defaultValue = false
                }
                switchPreference {
                    key = Keys.skipFiltered
                    titleRes = R.string.skip_filtered_chapters
                    defaultValue = true
                }
                switchPreference {
                    bindTo(preferences.skipDupe())
                    titleRes = R.string.skip_dupe_chapters
                }
                switchPreference {
                    key = Keys.alwaysShowChapterTransition
                    titleRes = R.string.always_show_chapter_transition
                    summaryRes = R.string.if_disabled_transition_will_skip
                    defaultValue = true
                }
            }

            preferenceCategory {
                titleRes = R.string.paged

                intListPreference(activity) {
                    key = Keys.navigationModePager
                    titleRes = R.string.tap_zones
                    entries =
                        context.resources
                            .getStringArray(R.array.reader_nav)
                            .also { values ->
                                entryRange = 0..values.size
                            }.toList()
                    defaultValue = "0"
                }
                listPreference(activity) {
                    key = Keys.pagerNavInverted
                    titleRes = R.string.invert_tapping
                    entriesRes =
                        arrayOf(
                            R.string.none,
                            R.string.horizontally,
                            R.string.vertically,
                            R.string.both_axes,
                        )
                    entryValues =
                        listOf(
                            ViewerNavigation.TappingInvertMode.NONE.name,
                            ViewerNavigation.TappingInvertMode.HORIZONTAL.name,
                            ViewerNavigation.TappingInvertMode.VERTICAL.name,
                            ViewerNavigation.TappingInvertMode.BOTH.name,
                        )
                    defaultValue = ViewerNavigation.TappingInvertMode.NONE.name
                }

                intListPreference(activity) {
                    key = Keys.imageScaleType
                    titleRes = R.string.scale_type
                    entriesRes =
                        arrayOf(
                            R.string.fit_screen,
                            R.string.stretch,
                            R.string.fit_width,
                            R.string.fit_height,
                            R.string.original_size,
                            R.string.smart_fit,
                        )
                    entryRange = 1..6
                    defaultValue = 1
                }

                intListPreference(activity) {
                    key = Keys.pagerCutoutBehavior
                    titleRes = R.string.cutout_area_behavior
                    entriesRes =
                        arrayOf(
                            R.string.pad_cutout_areas,
                            R.string.start_past_cutout,
                            R.string.ignore_cutout_areas,
                        )
                    summaryRes = R.string.cutout_behavior_only_applies
                    entryRange = 0..2
                    defaultValue = 0
                    isVisible =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            activityBinding
                                ?.root
                                ?.rootWindowInsets
                                ?.displayCutout
                                ?.safeInsetTop != null ||
                                activityBinding
                                    ?.root
                                    ?.rootWindowInsets
                                    ?.displayCutout
                                    ?.safeInsetBottom != null
                        } else {
                            false
                        }
                }
                switchPreference {
                    bindTo(preferences.landscapeZoom())
                    titleRes = R.string.zoom_double_page_spreads
                    visibleIf(preferences.imageScaleType()) { it == 1 }
                }
                intListPreference(activity) {
                    key = Keys.zoomStart
                    titleRes = R.string.zoom_start_position
                    entriesRes =
                        arrayOf(
                            R.string.automatic,
                            R.string.left,
                            R.string.right,
                            R.string.center,
                        )
                    entryRange = 1..4
                    defaultValue = 1
                }
                switchPreference {
                    key = Keys.cropBorders
                    titleRes = R.string.crop_borders
                    defaultValue = false
                }
                switchPreference {
                    bindTo(preferences.navigateToPan())
                    titleRes = R.string.navigate_pan
                }
                intListPreference(activity) {
                    key = Keys.pageLayout
                    title = context.getString(R.string.page_layout).addBetaTag(context)
                    dialogTitleRes = R.string.page_layout
                    val enumConstants = PageLayout.entries
                    entriesRes = enumConstants.map { it.fullStringRes }.toTypedArray()
                    entryValues = enumConstants.map { it.value }
                    defaultValue = PageLayout.AUTOMATIC.value
                }
                infoPreference(R.string.automatic_can_still_switch).apply {
                    preferences.pageLayout().asImmediateFlowIn(viewScope) { isVisible = it == PageLayout.AUTOMATIC.value }
                }
                switchPreference {
                    key = Keys.automaticSplitsPage
                    titleRes = R.string.split_double_pages_portrait
                    defaultValue = false
                    preferences.pageLayout().asImmediateFlowIn(viewScope) { isVisible = it == PageLayout.AUTOMATIC.value }
                }
                switchPreference {
                    key = Keys.invertDoublePages
                    titleRes = R.string.invert_double_pages
                    defaultValue = false
                    preferences.pageLayout().asImmediateFlowIn(viewScope) { isVisible = it != PageLayout.SINGLE_PAGE.value }
                }
                switchPreference {
                    bindTo(preferences.dualPageRotateToFit())
                    titleRes = R.string.pref_page_rotate
                }
                switchPreference {
                    bindTo(preferences.dualPageRotateToFitInvert())
                    titleRes = R.string.pref_page_rotate_invert
                    visibleIf(preferences.dualPageRotateToFit()) { it }
                }
                switchPreference {
                    bindTo(preferences.guidedViewEnabled())
                    title = "Guided view"
                    summary = "Detect manga panels and step panel-by-panel"
                }
            }
            preferenceCategory {
                titleRes = R.string.long_strip

                intListPreference(activity) {
                    key = Keys.navigationModeWebtoon
                    titleRes = R.string.tap_zones
                    entries =
                        context.resources
                            .getStringArray(R.array.reader_nav)
                            .also { values ->
                                entryRange = 0..values.size
                            }.toList()
                    defaultValue = "0"
                }
                listPreference(activity) {
                    key = Keys.webtoonNavInverted
                    titleRes = R.string.invert_tapping
                    entriesRes =
                        arrayOf(
                            R.string.none,
                            R.string.horizontally,
                            R.string.vertically,
                            R.string.both_axes,
                        )
                    entryValues =
                        listOf(
                            ViewerNavigation.TappingInvertMode.NONE.name,
                            ViewerNavigation.TappingInvertMode.HORIZONTAL.name,
                            ViewerNavigation.TappingInvertMode.VERTICAL.name,
                            ViewerNavigation.TappingInvertMode.BOTH.name,
                        )
                    defaultValue = ViewerNavigation.TappingInvertMode.NONE.name
                }
                listPreference(activity) {
                    bindTo(preferences.webtoonReaderHideThreshold())
                    titleRes = R.string.pref_hide_threshold
                    val enumValues = PreferenceValues.ReaderHideThreshold.entries
                    entriesRes = enumValues.map { it.titleResId }.toTypedArray()
                    entryValues = enumValues.map { it.name }
                }
                switchPreference {
                    key = Keys.cropBordersWebtoon
                    titleRes = R.string.crop_borders
                    defaultValue = false
                }

                sliderPreference {
                    bindTo(preferences.webtoonSidePadding())
                    titleRes = R.string.pref_webtoon_side_padding
                    entryValues = (0..30 step 5).toList()
                    valueFormatter = { if (it == 0) context.getString(R.string.none) else "$it%" }
                }

                intListPreference(activity) {
                    key = Keys.webtoonPageLayout
                    title = context.getString(R.string.page_layout)
                    dialogTitleRes = R.string.page_layout
                    val enumConstants = arrayOf(PageLayout.SINGLE_PAGE, PageLayout.SPLIT_PAGES)
                    entriesRes = enumConstants.map { it.fullStringRes }.toTypedArray()
                    entryValues = enumConstants.map { it.webtoonValue }
                    defaultValue = PageLayout.SINGLE_PAGE.value
                }

                switchPreference {
                    key = Keys.webtoonInvertDoublePages
                    titleRes = R.string.invert_double_pages
                    defaultValue = false
                    preferences.webtoonPageLayout().asImmediateFlowIn(viewScope) { isVisible = it != PageLayout.SINGLE_PAGE.webtoonValue }
                }

                switchPreference {
                    bindTo(preferences.dualPageRotateToFitWebtoon())
                    titleRes = R.string.pref_page_rotate
                }

                switchPreference {
                    bindTo(preferences.dualPageRotateToFitInvertWebtoon())
                    titleRes = R.string.pref_page_rotate_invert
                    visibleIf(preferences.dualPageRotateToFitWebtoon()) { it }
                }

                switchPreference {
                    key = Keys.webtoonDoubleTapZoomEnabled
                    titleRes = R.string.pref_double_tap_zoom
                    defaultValue = true
                }

                switchPreference {
                    key = Keys.webtoonEnableZoomOut
                    titleRes = R.string.enable_zoom_out
                    defaultValue = false
                }
            }
            preferenceCategory {
                titleRes = R.string.navigation

                switchPreference {
                    key = Keys.readWithVolumeKeys
                    titleRes = R.string.volume_keys
                    defaultValue = false
                }
                switchPreference {
                    key = Keys.readWithVolumeKeysInverted
                    titleRes = R.string.invert_volume_keys
                    defaultValue = false

                    preferences.readWithVolumeKeys().asImmediateFlow { isVisible = it }.launchIn(viewScope)
                }
                switchPreference {
                    bindTo(preferences.readerBackToPreviousPage())
                    titleRes = R.string.pref_reader_back_to_previous_page
                    summaryRes = R.string.pref_reader_back_to_previous_page_summary
                }
                preference {
                    key = Keys.readerKeymapJson
                    titleRes = R.string.posture_keymap_title
                    summaryRes = R.string.posture_keymap_enable_summary
                }
                multiSelectListPreferenceMat(activity) {
                    key = Keys.readerVerticalSeekbarModes
                    titleRes = R.string.vertical_seekbar
                    val modes = ReadingModeType.entries.filter { it != ReadingModeType.DEFAULT }
                    entriesRes = modes.map { it.stringRes }.toTypedArray()
                    entryValues = modes.map { it.prefValue.toString() }
                    defaultValue = preferences.readerVerticalSeekbarModes().defaultValue.toList()
                    noSelectionRes = R.string.none
                }
                sliderPreference {
                    bindTo(preferences.readerVerticalSeekbarHeightPercent())
                    titleRes = R.string.vertical_seekbar_height
                    entryValues = (60..100 step 5).toList()
                    valueFormatter = { "$it%" }
                    preferences.readerVerticalSeekbarModes().asImmediateFlowIn(viewScope) { isVisible = it.isNotEmpty() }
                }
                twoButtonPreference {
                    bindTo(preferences.readerVerticalSeekbarDockLeft())
                    inverted = true
                    forceDirection = true
                    titleRes = R.string.vertical_seekbar_dock_left
                    startTextRes = R.string.left
                    endTextRes = R.string.right
                    preferences.readerVerticalSeekbarModes().asImmediateFlowIn(viewScope) { isVisible = it.isNotEmpty() }
                }
            }

            preferenceCategory {
                titleRes = R.string.downloading

                sliderPreference {
                    bindTo(preferences.preloadSize())
                    titleRes = R.string.page_preload_amount
                    summaryRes = R.string.amount_of_pages_to_preload
                    entryValues = (4..20 step 2).toList()
                    valueFormatter = { context.resources.getQuantityString(R.plurals.pages_plural, it, it) }
                }
                switchPreference {
                    bindTo(preferences.loadAheadOnlyOverWifi())
                    titleRes = R.string.pref_load_ahead_only_over_wifi
                    summaryRes = R.string.pref_load_ahead_only_over_wifi_summary
                }
            }

            preferenceCategory {
                titleRes = R.string.actions

                switchPreference {
                    key = Keys.readWithLongTap
                    titleRes = R.string.show_on_long_press
                    defaultValue = true
                }
                switchPreference {
                    bindTo(preferences.folderPerManga())
                    titleRes = R.string.save_pages_separately
                    summaryRes = R.string.create_folders_by_manga_title
                }
            }

            preferenceCategory {
                title = "OCR & Dictionary"

                preference {
                    key = "import_yomitan_dictionary"
                    title = "Import Yomitan dictionary (.zip)"
                    summary = "Import a Yomitan .zip dictionary"
                }
                preference {
                    key = "clear_yomitan_dictionaries"
                    title = "Clear Yomitan dictionaries"
                    summary = "Remove imported dictionaries from device"
                }
                preference {
                    key = "export_srs_anki_tsv"
                    title = "Export SRS deck (Anki TSV)"
                    summary = "Export saved vocabulary cards as Anki TSV"
                }
                preference {
                    key = Keys.owOcrEndpointUrl
                    title = "OwOCR server URL"
                    summary = "HTTP endpoint for bubble OCR fallback"
                }
            }
        }
}
