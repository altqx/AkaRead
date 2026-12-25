package app.akaread.ui.setting.compose.downloads

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.preference.PreferenceManager
import app.akaread.R
import app.akaread.data.download.DownloadScheduleCalculator
import app.akaread.data.download.ScheduledDownloadWorker
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.preference.TypeSafeSharedPreferences
import app.akaread.data.storage.StorageManager
import app.akaread.ui.setting.compose.ConnectedTogglePreferenceRow
import app.akaread.ui.setting.compose.InfoBannerCard
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.SegmentedPreferenceGroup
import app.akaread.ui.setting.compose.SliderPreferenceRow
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.TextPreferenceRow
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import app.akaread.util.storage.DiskUtil
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import com.hippo.unifile.UniFile
import kotlin.math.roundToInt
import app.akaread.data.preference.PreferenceKeys as Keys

@Composable
fun DownloadsSettingsScreen(
    preferences: PreferencesHelper,
    categoryNames: List<String>,
    categoryValues: List<String>,
    onDownloadLocationClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current

    val baseStorageDirectory by preferences.baseStorageDirectory().collectAsState()
    val downloadsDirectory by preferences.downloadsDirectory().collectAsState()
    val saveChaptersAsCBZ by preferences.saveChaptersAsCBZ().collectAsState()
    val splitTallImages by preferences.splitTallImages().collectAsState()
    val saveComicInfo by preferences.saveComicInfo().collectAsState()
    val numberOfConcurrentSourceDownloads by preferences.numberOfConcurrentSourceDownloads().collectAsState()
    val parallelChapterDownloads by preferences.parallelChapterDownloads().collectAsState()
    val numberOfConcurrentPageDownloads by preferences.numberOfConcurrentPageDownloads().collectAsState()
    val removeAfterReadSlots by preferences.removeAfterReadSlots().collectAsState()
    val removeExcludeCategories by preferences.removeExcludeCategories().collectAsState()
    val removeBookmarkedChapters by preferences.removeBookmarkedChapters().collectAsState()
    val downloadNewChapters by preferences.downloadNewChapters().collectAsState()
    val downloadNewUnreadChaptersOnly by preferences.downloadNewUnreadChaptersOnly().collectAsState()
    val downloadNewChaptersInCategories by preferences.downloadNewChaptersInCategories().collectAsState()
    val excludeCategoriesInDownloadNew by preferences.excludeCategoriesInDownloadNew().collectAsState()
    val autoDownloadWhileReading by preferences.autoDownloadWhileReading().collectAsState()
    val deleteRemovedChapters by preferences.deleteRemovedChapters().collectAsState()
    val offlineMode by preferences.offlineMode().collectAsState()
    val splitLocalTankobonArchives by preferences.splitLocalTankobonArchives().collectAsState()
    val scheduleEnabled by preferences.downloadScheduleEnabled().collectAsState()
    val scheduleStartMinutes by preferences.downloadScheduleStartMinutes().collectAsState()
    val scheduleEndMinutes by preferences.downloadScheduleEndMinutes().collectAsState()
    val scheduleRequireUnmetered by preferences.downloadScheduleRequireUnmetered().collectAsState()
    val scheduleRequireCharging by preferences.downloadScheduleRequireCharging().collectAsState()
    val scheduleRequireBatteryNotLow by preferences.downloadScheduleRequireBatteryNotLow().collectAsState()

    val flowPrefs =
        remember(context) {
            FlowSharedPreferences(TypeSafeSharedPreferences(PreferenceManager.getDefaultSharedPreferences(context)))
        }
    val downloadOnlyOverWifiPref = remember(flowPrefs) { flowPrefs.getBoolean(Keys.downloadOnlyOverWifi, true) }
    val downloadOnlyOverWifi by downloadOnlyOverWifiPref.collectAsState()
    val removeAfterMarkedAsReadPref = remember(flowPrefs) { flowPrefs.getBoolean(Keys.removeAfterMarkedAsRead, false) }
    val removeAfterMarkedAsRead by removeAfterMarkedAsReadPref.collectAsState()

    val usingUnifiedStorage = baseStorageDirectory.isNotBlank()
    val downloadLocationSummary =
        remember(baseStorageDirectory, downloadsDirectory) {
            if (usingUnifiedStorage) {
                "${DiskUtil.formattedPath(context, baseStorageDirectory)}/${StorageManager.DOWNLOADS_PATH}"
            } else {
                UniFile.fromUri(context, downloadsDirectory.toUri())?.filePath ?: downloadsDirectory
            }
        }

    val removeAfterReadValues = (-1..4).toList()
    val removeAfterReadEntries =
        listOf(
            stringResource(R.string.never),
            stringResource(R.string.last_read_chapter),
            stringResource(R.string.second_to_last),
            stringResource(R.string.third_to_last),
            stringResource(R.string.fourth_to_last),
            stringResource(R.string.fifth_to_last),
        )
    val autoDownloadValues = listOf(0, 2, 3, 5, 10)
    val autoDownloadEntries =
        listOf(
            stringResource(R.string.never),
            pluralStringResource(R.plurals.next_unread_chapters, 2, 2),
            pluralStringResource(R.plurals.next_unread_chapters, 3, 3),
            pluralStringResource(R.plurals.next_unread_chapters, 5, 5),
            pluralStringResource(R.plurals.next_unread_chapters, 10, 10),
        )
    val deleteRemovedOptions =
        listOf(
            0 to stringResource(R.string.ask_on_chapters_page),
            1 to stringResource(R.string.always_keep),
            2 to stringResource(R.string.always_delete),
        )

    var showRemoveAfterReadDialog by remember { mutableStateOf(false) }
    var showRemoveExcludeCategoriesDialog by remember { mutableStateOf(false) }
    var showDownloadNewCategoriesDialog by remember { mutableStateOf(false) }
    var showAutoDownloadDialog by remember { mutableStateOf(false) }
    var showScheduleStartDialog by remember { mutableStateOf(false) }
    var showScheduleEndDialog by remember { mutableStateOf(false) }
    val hourValues = remember { (0 until 24).map { it * 60 } }
    val hourEntries = remember { hourValues.map(DownloadScheduleCalculator::formatMinutes) }

    val listState = rememberLazyListState()
    val keyToIndex =
        remember {
            buildMap {
                put(Keys.downloadsDirectory, 0)
                put(Keys.downloadOnlyOverWifi, 0)
                put("save_chapter_as_cbz", 0)
                put("split_tall_images", 0)
                put("save_comic_info", 0)
                put("concurrent_source_downloads", 0)
                put("parallel_chapter_downloads", 0)
                put("concurrent_page_downloads", 0)
                put("category_remove_after_read", 1)
                put(Keys.removeAfterMarkedAsRead, 1)
                put(Keys.removeAfterReadSlots, 1)
                put("remove_exclude_categories", 1)
                put("pref_remove_bookmarked", 1)
                put("category_download_new_chapters", 2)
                put(Keys.downloadNew, 2)
                put(Keys.downloadNewUnreadChaptersOnly, 2)
                put("download_new_categories", 2)
                put("category_download_ahead", 3)
                put("auto_download_while_reading", 3)
                put("download_ahead_info", 4)
                put("category_automatic_removal", 5)
                put(Keys.deleteRemovedChapters, 5)
                put("category_download_schedule", 6)
                put(Keys.downloadScheduleEnabled, 6)
                put(Keys.offlineMode, 6)
                put(Keys.splitLocalTankobonArchives, 6)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
    ) {
        item(key = "group_downloads_core") {
            SegmentedPreferenceGroup {
                item { shapes ->
                    TextPreferenceRow(
                        title = stringResource(R.string.download_location),
                        value = downloadLocationSummary,
                        onClick = if (usingUnifiedStorage) null else onDownloadLocationClick,
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.downloadsDirectory,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.only_download_over_wifi),
                        checked = downloadOnlyOverWifi,
                        onCheckedChange = { downloadOnlyOverWifiPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.downloadOnlyOverWifi,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.save_chapters_as_cbz),
                        checked = saveChaptersAsCBZ,
                        onCheckedChange = { preferences.saveChaptersAsCBZ().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == "save_chapter_as_cbz",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.split_tall_images),
                        summary = stringResource(R.string.split_tall_images_summary),
                        checked = splitTallImages,
                        onCheckedChange = { preferences.splitTallImages().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == "split_tall_images",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.save_comic_info),
                        summary = stringResource(R.string.save_comic_info_summary),
                        checked = saveComicInfo,
                        onCheckedChange = { preferences.saveComicInfo().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == "save_comic_info",
                    )
                }
                item { shapes ->
                    SliderPreferenceRow(
                        title = stringResource(R.string.concurrent_source_downloads),
                        value = numberOfConcurrentSourceDownloads.toFloat(),
                        valueRange = 1f..10f,
                        steps = 8,
                        valueLabel =
                            pluralStringResource(
                                R.plurals.num_sources,
                                numberOfConcurrentSourceDownloads,
                                numberOfConcurrentSourceDownloads,
                            ),
                        onValueChange = { preferences.numberOfConcurrentSourceDownloads().set(it.roundToInt()) },
                        shapes = shapes,
                        highlighted = highlightedKey == "concurrent_source_downloads",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.parallel_chapter_downloads),
                        checked = parallelChapterDownloads,
                        onCheckedChange = { preferences.parallelChapterDownloads().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == "parallel_chapter_downloads",
                    )
                }
                item { shapes ->
                    SliderPreferenceRow(
                        title = stringResource(R.string.concurrent_page_downloads),
                        summary = stringResource(R.string.concurrent_page_downloads_summary),
                        value = numberOfConcurrentPageDownloads.toFloat(),
                        valueRange = 1f..15f,
                        steps = 13,
                        valueLabel =
                            pluralStringResource(
                                R.plurals.num_pages,
                                numberOfConcurrentPageDownloads,
                                numberOfConcurrentPageDownloads,
                            ),
                        onValueChange = { preferences.numberOfConcurrentPageDownloads().set(it.roundToInt()) },
                        shapes = shapes,
                        highlighted = highlightedKey == "concurrent_page_downloads",
                    )
                }
            }
        }

        item(key = "group_remove_after_read") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.remove_after_read),
                headerHighlighted = highlightedKey == "category_remove_after_read",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.remove_when_marked_as_read),
                        checked = removeAfterMarkedAsRead,
                        onCheckedChange = { removeAfterMarkedAsReadPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.removeAfterMarkedAsRead,
                    )
                }
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.remove_after_read),
                        summary = removeAfterReadEntries.getOrNull(removeAfterReadValues.indexOf(removeAfterReadSlots)).orEmpty(),
                        onClick = { showRemoveAfterReadDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.removeAfterReadSlots,
                    )
                }
                if (removeAfterReadSlots != -1) {
                    item { shapes ->
                        ListPreferenceRow(
                            title = stringResource(R.string.pref_remove_exclude_categories),
                            summary = multiSelectSummary(categoryValues, categoryNames, removeExcludeCategories) ?: stringResource(R.string.none),
                            onClick = { showRemoveExcludeCategoriesDialog = true },
                            shapes = shapes,
                            highlighted = highlightedKey == "remove_exclude_categories",
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.allow_deleting_bookmarked_chapters),
                        checked = removeBookmarkedChapters,
                        onCheckedChange = { preferences.removeBookmarkedChapters().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_remove_bookmarked",
                    )
                }
            }
        }

        item(key = "group_download_new") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.download_new_chapters),
                headerHighlighted = highlightedKey == "category_download_new_chapters",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.download_new_chapters),
                        checked = downloadNewChapters,
                        onCheckedChange = { preferences.downloadNewChapters().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.downloadNew,
                    )
                }
                if (downloadNewChapters) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.download_new_unread_chapters_only),
                            summary = stringResource(R.string.download_new_unread_chapters_only_summary),
                            checked = downloadNewUnreadChaptersOnly,
                            onCheckedChange = { preferences.downloadNewUnreadChaptersOnly().set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.downloadNewUnreadChaptersOnly,
                        )
                    }
                    item { shapes ->
                        ListPreferenceRow(
                            title = stringResource(R.string.categories),
                            summary =
                                triStateSummary(
                                    categoryValues = categoryValues,
                                    categoryNames = categoryNames,
                                    included = downloadNewChaptersInCategories,
                                    excluded = excludeCategoriesInDownloadNew,
                                    allLabel = stringResource(R.string.all),
                                    noneLabel = stringResource(R.string.none),
                                ),
                            onClick = { showDownloadNewCategoriesDialog = true },
                            shapes = shapes,
                            highlighted = highlightedKey == "download_new_categories",
                        )
                    }
                }
            }
        }

        item(key = "group_download_ahead") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.download_ahead),
                headerHighlighted = highlightedKey == "category_download_ahead",
            ) {
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.auto_download_while_reading),
                        summary = autoDownloadEntries.getOrNull(autoDownloadValues.indexOf(autoDownloadWhileReading)).orEmpty(),
                        onClick = { showAutoDownloadDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == "auto_download_while_reading",
                    )
                }
            }
        }

        item(key = "download_ahead_info") {
            InfoBannerCard(text = stringResource(R.string.download_ahead_info))
        }

        item(key = "group_automatic_removal") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.automatic_removal),
                headerHighlighted = highlightedKey == "category_automatic_removal",
            ) {
                item { shapes ->
                    ConnectedTogglePreferenceRow(
                        title = stringResource(R.string.delete_removed_chapters),
                        summary = stringResource(R.string.delete_downloaded_if_removed_online),
                        options = deleteRemovedOptions,
                        selectedValue = deleteRemovedChapters.coerceIn(0, 2),
                        onSelect = { preferences.deleteRemovedChapters().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.deleteRemovedChapters,
                    )
                }
            }
        }

        item(key = "group_download_schedule") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.storage_schedule_category),
                headerHighlighted = highlightedKey == "category_download_schedule",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.storage_schedule_enabled),
                        summary = stringResource(R.string.storage_schedule_enabled_summary),
                        checked = scheduleEnabled,
                        onCheckedChange = { enabled ->
                            preferences.downloadScheduleEnabled().set(enabled)
                            if (enabled) {
                                ScheduledDownloadWorker.scheduleNextWindow(context, preferences)
                            } else {
                                ScheduledDownloadWorker.cancel(context)
                            }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.downloadScheduleEnabled,
                    )
                }
                if (scheduleEnabled) {
                    item { shapes ->
                        ListPreferenceRow(
                            title = stringResource(R.string.storage_schedule_start_time),
                            summary = DownloadScheduleCalculator.formatMinutes(scheduleStartMinutes),
                            onClick = { showScheduleStartDialog = true },
                            shapes = shapes,
                        )
                    }
                    item { shapes ->
                        ListPreferenceRow(
                            title = stringResource(R.string.storage_schedule_end_time),
                            summary = DownloadScheduleCalculator.formatMinutes(scheduleEndMinutes),
                            onClick = { showScheduleEndDialog = true },
                            shapes = shapes,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.storage_schedule_require_unmetered),
                            checked = scheduleRequireUnmetered,
                            onCheckedChange = { preferences.downloadScheduleRequireUnmetered().set(it) },
                            shapes = shapes,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.storage_schedule_require_charging),
                            checked = scheduleRequireCharging,
                            onCheckedChange = { preferences.downloadScheduleRequireCharging().set(it) },
                            shapes = shapes,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.storage_schedule_require_battery_not_low),
                            checked = scheduleRequireBatteryNotLow,
                            onCheckedChange = { preferences.downloadScheduleRequireBatteryNotLow().set(it) },
                            shapes = shapes,
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.storage_offline_mode_title),
                        summary = stringResource(R.string.storage_offline_mode_summary),
                        checked = offlineMode,
                        onCheckedChange = { preferences.offlineMode().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.offlineMode,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.storage_tankobon_split_title),
                        summary = stringResource(R.string.storage_tankobon_split_summary),
                        checked = splitLocalTankobonArchives,
                        onCheckedChange = { preferences.splitLocalTankobonArchives().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.splitLocalTankobonArchives,
                    )
                }
            }
        }
    }

    if (showScheduleStartDialog) {
        IntListDialog(
            title = stringResource(R.string.storage_schedule_start_time),
            entries = hourEntries,
            entryValues = hourValues,
            selectedValue = scheduleStartMinutes,
            onSelect = {
                preferences.downloadScheduleStartMinutes().set(it)
                if (scheduleEnabled) ScheduledDownloadWorker.scheduleNextWindow(context, preferences)
            },
            onDismiss = { showScheduleStartDialog = false },
        )
    }
    if (showScheduleEndDialog) {
        IntListDialog(
            title = stringResource(R.string.storage_schedule_end_time),
            entries = hourEntries,
            entryValues = hourValues,
            selectedValue = scheduleEndMinutes,
            onSelect = {
                preferences.downloadScheduleEndMinutes().set(it)
                if (scheduleEnabled) ScheduledDownloadWorker.scheduleNextWindow(context, preferences)
            },
            onDismiss = { showScheduleEndDialog = false },
        )
    }

    if (showRemoveAfterReadDialog) {
        IntListDialog(
            title = stringResource(R.string.remove_after_read),
            entries = removeAfterReadEntries,
            entryValues = removeAfterReadValues,
            selectedValue = removeAfterReadSlots,
            onSelect = { preferences.removeAfterReadSlots().set(it) },
            onDismiss = { showRemoveAfterReadDialog = false },
        )
    }
    if (showRemoveExcludeCategoriesDialog) {
        MultiSelectDialog(
            title = stringResource(R.string.pref_remove_exclude_categories),
            entries = categoryNames,
            entryValues = categoryValues,
            selectedValues = removeExcludeCategories,
            onConfirm = { preferences.removeExcludeCategories().set(it) },
            onDismiss = { showRemoveExcludeCategoriesDialog = false },
        )
    }
    if (showDownloadNewCategoriesDialog) {
        TriStateCategoriesDialog(
            title = stringResource(R.string.categories),
            entries = categoryNames,
            entryValues = categoryValues,
            includedValues = downloadNewChaptersInCategories,
            excludedValues = excludeCategoriesInDownloadNew,
            allLabel = stringResource(R.string.all),
            onConfirm = { included, excluded ->
                preferences.downloadNewChaptersInCategories().set(included)
                preferences.excludeCategoriesInDownloadNew().set(excluded)
            },
            onDismiss = { showDownloadNewCategoriesDialog = false },
        )
    }
    if (showAutoDownloadDialog) {
        IntListDialog(
            title = stringResource(R.string.auto_download_while_reading),
            entries = autoDownloadEntries,
            entryValues = autoDownloadValues,
            selectedValue = autoDownloadWhileReading,
            onSelect = { preferences.autoDownloadWhileReading().set(it) },
            onDismiss = { showAutoDownloadDialog = false },
        )
    }
}

private fun multiSelectSummary(
    entryValues: List<String>,
    entries: List<String>,
    selected: Set<String>,
): String? {
    val values =
        selected
            .mapNotNull { value -> entryValues.indexOf(value).takeUnless { it == -1 } }
            .sorted()
            .map { entries[it] }
    return values.takeIf { it.isNotEmpty() }?.joinToString()
}

@Composable
private fun triStateSummary(
    categoryValues: List<String>,
    categoryNames: List<String>,
    included: Set<String>,
    excluded: Set<String>,
    allLabel: String,
    noneLabel: String,
): String {
    val includedStrings =
        included
            .mapNotNull { value -> categoryValues.indexOf(value).takeUnless { it == -1 } }
            .sorted()
            .map { categoryNames[it] }
            .takeIf { it.isNotEmpty() }
            ?: listOf(allLabel)
    val excludedStrings =
        excluded
            .mapNotNull { value -> categoryValues.indexOf(value).takeUnless { it == -1 } }
            .sorted()
            .map { categoryNames[it] }
            .takeIf { it.isNotEmpty() }
            ?: listOf(noneLabel)
    val includeLine = stringResource(R.string.include_, includedStrings.joinToString())
    val excludeLine = stringResource(R.string.exclude_, excludedStrings.joinToString())
    return includeLine + "\n" + excludeLine
}
