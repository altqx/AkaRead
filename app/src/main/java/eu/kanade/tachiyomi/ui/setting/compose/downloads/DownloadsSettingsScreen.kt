package eu.kanade.tachiyomi.ui.setting.compose.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.preference.PreferenceManager
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.preference.TypeSafeSharedPreferences
import eu.kanade.tachiyomi.data.storage.StorageManager
import eu.kanade.tachiyomi.ui.setting.compose.CategoryHeader
import eu.kanade.tachiyomi.ui.setting.compose.ListPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.SwitchPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.TextPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.collectAsState
import eu.kanade.tachiyomi.ui.setting.compose.rememberScrollToKeyEffect
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlin.math.roundToInt
import eu.kanade.tachiyomi.data.preference.PreferenceKeys as Keys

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
                UniFile.fromUri(context, downloadsDirectory.toUri()).filePath ?: downloadsDirectory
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
    val deleteRemovedValues = (0..2).toList()
    val deleteRemovedEntries =
        listOf(
            stringResource(R.string.ask_on_chapters_page),
            stringResource(R.string.always_keep),
            stringResource(R.string.always_delete),
        )

    var showRemoveAfterReadDialog by remember { mutableStateOf(false) }
    var showRemoveExcludeCategoriesDialog by remember { mutableStateOf(false) }
    var showDownloadNewCategoriesDialog by remember { mutableStateOf(false) }
    var showAutoDownloadDialog by remember { mutableStateOf(false) }
    var showDeleteRemovedDialog by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val keyToIndex =
        remember(removeAfterReadSlots, downloadNewChapters) {
            buildMap {
                var index = 0
                put(Keys.downloadsDirectory, index++)
                put(Keys.downloadOnlyOverWifi, index++)
                put("save_chapter_as_cbz", index++)
                put("split_tall_images", index++)
                put("save_comic_info", index++)
                put("concurrent_source_downloads", index++)
                put("parallel_chapter_downloads", index++)
                put("concurrent_page_downloads", index++)
                put("category_remove_after_read", index++)
                put(Keys.removeAfterMarkedAsRead, index++)
                put(Keys.removeAfterReadSlots, index++)
                if (removeAfterReadSlots != -1) {
                    put("remove_exclude_categories", index++)
                }
                put("pref_remove_bookmarked", index++)
                put("category_download_new_chapters", index++)
                put(Keys.downloadNew, index++)
                if (downloadNewChapters) {
                    put(Keys.downloadNewUnreadChaptersOnly, index++)
                    put("download_new_categories", index++)
                }
                put("category_download_ahead", index++)
                put("auto_download_while_reading", index++)
                put("download_ahead_info", index++)
                put("category_automatic_removal", index++)
                put(Keys.deleteRemovedChapters, index++)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val highlightedBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = Keys.downloadsDirectory) {
            TextPreferenceRow(
                modifier = if (highlightedKey == Keys.downloadsDirectory) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.download_location),
                value = downloadLocationSummary,
                onClick = if (usingUnifiedStorage) null else onDownloadLocationClick,
            )
        }
        item(key = Keys.downloadOnlyOverWifi) {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == Keys.downloadOnlyOverWifi) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.only_download_over_wifi),
                checked = downloadOnlyOverWifi,
                onCheckedChange = { downloadOnlyOverWifiPref.set(it) },
            )
        }
        item(key = "save_chapter_as_cbz") {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == "save_chapter_as_cbz") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.save_chapters_as_cbz),
                checked = saveChaptersAsCBZ,
                onCheckedChange = { preferences.saveChaptersAsCBZ().set(it) },
            )
        }
        item(key = "split_tall_images") {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == "split_tall_images") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.split_tall_images),
                summary = stringResource(R.string.split_tall_images_summary),
                checked = splitTallImages,
                onCheckedChange = { preferences.splitTallImages().set(it) },
            )
        }
        item(key = "save_comic_info") {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == "save_comic_info") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.save_comic_info),
                summary = stringResource(R.string.save_comic_info_summary),
                checked = saveComicInfo,
                onCheckedChange = { preferences.saveComicInfo().set(it) },
            )
        }
        item(key = "concurrent_source_downloads") {
            NumberSliderRow(
                modifier = if (highlightedKey == "concurrent_source_downloads") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.concurrent_source_downloads),
                value = numberOfConcurrentSourceDownloads,
                valueRange = 1..10,
                formattedValue =
                    pluralStringResource(R.plurals.num_sources, numberOfConcurrentSourceDownloads, numberOfConcurrentSourceDownloads),
                onValueChange = { preferences.numberOfConcurrentSourceDownloads().set(it) },
            )
        }
        item(key = "parallel_chapter_downloads") {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == "parallel_chapter_downloads") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.parallel_chapter_downloads),
                checked = parallelChapterDownloads,
                onCheckedChange = { preferences.parallelChapterDownloads().set(it) },
            )
        }
        item(key = "concurrent_page_downloads") {
            NumberSliderRow(
                modifier = if (highlightedKey == "concurrent_page_downloads") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.concurrent_page_downloads),
                summary = stringResource(R.string.concurrent_page_downloads_summary),
                value = numberOfConcurrentPageDownloads,
                valueRange = 1..15,
                formattedValue =
                    pluralStringResource(R.plurals.num_pages, numberOfConcurrentPageDownloads, numberOfConcurrentPageDownloads),
                onValueChange = { preferences.numberOfConcurrentPageDownloads().set(it) },
            )
        }

        item(key = "category_remove_after_read") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_remove_after_read") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.remove_after_read),
            )
        }
        item(key = Keys.removeAfterMarkedAsRead) {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == Keys.removeAfterMarkedAsRead) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.remove_when_marked_as_read),
                checked = removeAfterMarkedAsRead,
                onCheckedChange = { removeAfterMarkedAsReadPref.set(it) },
            )
        }
        item(key = Keys.removeAfterReadSlots) {
            ListPreferenceRow(
                modifier = if (highlightedKey == Keys.removeAfterReadSlots) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.remove_after_read),
                summary = removeAfterReadEntries.getOrNull(removeAfterReadValues.indexOf(removeAfterReadSlots)) ?: "",
                onClick = { showRemoveAfterReadDialog = true },
            )
        }
        if (removeAfterReadSlots != -1) {
            item(key = "remove_exclude_categories") {
                ListPreferenceRow(
                    modifier = if (highlightedKey == "remove_exclude_categories") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.pref_remove_exclude_categories),
                    summary = multiSelectSummary(categoryValues, categoryNames, removeExcludeCategories) ?: stringResource(R.string.none),
                    onClick = { showRemoveExcludeCategoriesDialog = true },
                )
            }
        }
        item(key = "pref_remove_bookmarked") {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == "pref_remove_bookmarked") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.allow_deleting_bookmarked_chapters),
                checked = removeBookmarkedChapters,
                onCheckedChange = { preferences.removeBookmarkedChapters().set(it) },
            )
        }

        item(key = "category_download_new_chapters") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_download_new_chapters") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.download_new_chapters),
            )
        }
        item(key = Keys.downloadNew) {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == Keys.downloadNew) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.download_new_chapters),
                checked = downloadNewChapters,
                onCheckedChange = { preferences.downloadNewChapters().set(it) },
            )
        }
        if (downloadNewChapters) {
            item(key = Keys.downloadNewUnreadChaptersOnly) {
                SwitchPreferenceRow(
                    modifier =
                        if (highlightedKey == Keys.downloadNewUnreadChaptersOnly) {
                            Modifier.background(highlightedBackground)
                        } else {
                            Modifier
                        },
                    title = stringResource(R.string.download_new_unread_chapters_only),
                    summary = stringResource(R.string.download_new_unread_chapters_only_summary),
                    checked = downloadNewUnreadChaptersOnly,
                    onCheckedChange = { preferences.downloadNewUnreadChaptersOnly().set(it) },
                )
            }
            item(key = "download_new_categories") {
                ListPreferenceRow(
                    modifier = if (highlightedKey == "download_new_categories") Modifier.background(highlightedBackground) else Modifier,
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
                )
            }
        }

        item(key = "category_download_ahead") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_download_ahead") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.download_ahead),
            )
        }
        item(key = "auto_download_while_reading") {
            ListPreferenceRow(
                modifier = if (highlightedKey == "auto_download_while_reading") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.auto_download_while_reading),
                summary = autoDownloadEntries.getOrNull(autoDownloadValues.indexOf(autoDownloadWhileReading)) ?: "",
                onClick = { showAutoDownloadDialog = true },
            )
        }
        item(key = "download_ahead_info") {
            InfoPreferenceRow(
                modifier = if (highlightedKey == "download_ahead_info") Modifier.background(highlightedBackground) else Modifier,
                text = stringResource(R.string.download_ahead_info),
            )
        }

        item(key = "category_automatic_removal") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_automatic_removal") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.automatic_removal),
            )
        }
        item(key = Keys.deleteRemovedChapters) {
            ListPreferenceRow(
                modifier = if (highlightedKey == Keys.deleteRemovedChapters) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.delete_removed_chapters),
                summary = deleteRemovedEntries.getOrNull(deleteRemovedValues.indexOf(deleteRemovedChapters)) ?: "",
                onClick = { showDeleteRemovedDialog = true },
            )
        }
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
    if (showDeleteRemovedDialog) {
        IntListDialog(
            title = stringResource(R.string.delete_removed_chapters),
            entries = deleteRemovedEntries,
            entryValues = deleteRemovedValues,
            selectedValue = deleteRemovedChapters,
            onSelect = { preferences.deleteRemovedChapters().set(it) },
            onDismiss = { showDeleteRemovedDialog = false },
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

@Composable
private fun NumberSliderRow(
    title: String,
    value: Int,
    valueRange: IntRange,
    formattedValue: String,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = formattedValue,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (!summary.isNullOrBlank()) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
            steps = (valueRange.last - valueRange.first - 1).coerceAtLeast(0),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun InfoPreferenceRow(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_info_outline_24dp),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}
