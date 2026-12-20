package app.akaread.ui.setting.compose.librarysettings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.akaread.R
import app.akaread.data.database.models.Category
import app.akaread.data.preference.ChapterSwipeAction
import app.akaread.data.preference.DEVICE_BATTERY_NOT_LOW
import app.akaread.data.preference.DEVICE_CHARGING
import app.akaread.data.preference.DEVICE_NETWORK_NOT_METERED
import app.akaread.data.preference.DEVICE_ONLY_ON_WIFI
import app.akaread.data.preference.MANGA_HAS_UNREAD
import app.akaread.data.preference.MANGA_NON_COMPLETED
import app.akaread.data.preference.MANGA_NON_READ
import app.akaread.data.preference.MANGA_OUTSIDE_RELEASE_PERIOD
import app.akaread.data.preference.MARK_DUPLICATE_CHAPTER_READ_EXISTING
import app.akaread.data.preference.MARK_DUPLICATE_CHAPTER_READ_NEW
import app.akaread.data.preference.PreferencesHelper
import app.akaread.ui.library.LibraryGridColumns
import app.akaread.ui.setting.compose.AnimatedPreferenceVisibility
import app.akaread.ui.setting.compose.CategoryHeader
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.system.setTriStateItems
import app.akaread.widget.TriStateCheckBox
import app.akaread.data.preference.PreferenceKeys as Keys

@Composable
fun SettingsLibraryScreen(
    preferences: PreferencesHelper,
    dbCategories: List<Category>,
    onSearchSuggestionsChange: (Boolean) -> Unit,
    onDisplayOptionsClick: () -> Unit,
    onEditCategoriesClick: () -> Unit,
    onLibraryUpdateIntervalChange: (Int) -> Unit,
    onLibraryUpdateDeviceRestrictionChange: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current
    val categories = listOf(Category.createDefault(context)) + dbCategories

    val removeArticles by preferences.removeArticles().collectAsState()
    val showSearchSuggestions by preferences.showLibrarySearchSuggestions().collectAsState()
    val portraitColumns by preferences.portraitColumns().collectAsState()
    val landscapeColumns by preferences.landscapeColumns().collectAsState()
    val useCategoryTabs by preferences.libraryCategoryTabs().collectAsState()
    val hideHopper by preferences.hideHopper().collectAsState()
    val autohideHopper by preferences.autohideHopper().collectAsState()
    val hopperGravity by preferences.hopperGravity().collectAsState()
    val markDuplicateReadChapterAsRead by preferences.markDuplicateReadChapterAsRead().collectAsState()
    val showChapterThumbnailsByDefault by preferences.showChapterThumbnailsByDefault().collectAsState()
    val showChapterThumbnailsInRecents by preferences.showChapterThumbnailsInRecents().collectAsState()
    val swipeToEndAction by preferences.swipeChapterToEndAction().collectAsState()
    val swipeToStartAction by preferences.swipeChapterToStartAction().collectAsState()
    val defaultCategory by preferences.getInt(Keys.defaultCategory, -2).collectAsState()
    val libraryUpdateInterval by preferences.libraryUpdateInterval().collectAsState()
    val libraryUpdateDeviceRestriction by preferences.libraryUpdateDeviceRestriction().collectAsState()
    val libraryUpdateMangaRestriction by preferences.libraryUpdateMangaRestriction().collectAsState()
    val libraryUpdateCategories by preferences.libraryUpdateCategories().collectAsState()
    val libraryUpdateCategoriesExclude by preferences.libraryUpdateCategoriesExclude().collectAsState()
    val refreshCoversToo by preferences.refreshCoversToo().collectAsState()
    val autoUpdateMetadata by preferences.autoUpdateMetadata().collectAsState()
    val autoUpdateMangaTitles by preferences.autoUpdateMangaTitles().collectAsState()

    val markDuplicateEntries =
        listOf(
            stringResource(R.string.pref_mark_duplicate_read_chapter_read_existing),
            stringResource(R.string.pref_mark_duplicate_read_chapter_read_new),
        )
    val markDuplicateEntryValues =
        listOf(MARK_DUPLICATE_CHAPTER_READ_EXISTING, MARK_DUPLICATE_CHAPTER_READ_NEW)

    val swipeActionEntries = ChapterSwipeAction.entries.map { stringResource(it.titleResId) }

    val categoryName: (Int) -> String = { catId ->
        when (catId) {
            -2 -> context.getString(R.string.last_used)
            -1 -> context.getString(R.string.always_ask)
            else -> categories.find { it.id == catId }?.name ?: context.getString(R.string.last_used)
        }
    }
    val defaultCategoryEntries =
        listOf(context.getString(R.string.last_used), context.getString(R.string.always_ask)) +
            categories.map { it.name }
    val defaultCategoryEntryValues = listOf(-2, -1) + categories.mapNotNull { it.id }

    val updateIntervalEntriesRes =
        listOf(
            R.string.manual,
            R.string.every_12_hours,
            R.string.daily,
            R.string.every_2_days,
            R.string.every_3_days,
            R.string.weekly,
        )
    val updateIntervalEntryValues = listOf(0, 12, 24, 48, 72, 168)
    val updateIntervalSelectedIndex = updateIntervalEntryValues.indexOf(libraryUpdateInterval)

    val deviceRestrictionEntryValues =
        listOf(
            DEVICE_ONLY_ON_WIFI,
            DEVICE_NETWORK_NOT_METERED,
            DEVICE_CHARGING,
            DEVICE_BATTERY_NOT_LOW,
        )
    val deviceRestrictionEntries =
        listOf(
            stringResource(R.string.wifi),
            stringResource(R.string.network_not_metered),
            stringResource(R.string.charging),
            stringResource(R.string.battery_not_low),
        )

    val mangaRestrictionEntryValues =
        listOf(
            MANGA_HAS_UNREAD,
            MANGA_NON_READ,
            MANGA_NON_COMPLETED,
            MANGA_OUTSIDE_RELEASE_PERIOD,
        )
    val mangaRestrictionEntries =
        listOf(
            stringResource(R.string.pref_update_only_completely_read),
            stringResource(R.string.pref_update_only_started),
            stringResource(R.string.pref_update_only_non_completed),
            stringResource(R.string.pref_update_only_in_release_period),
        )

    val triStateEntries = categories.map { it.name }
    val triStateEntryValues = categories.map { it.id.toString() }

    val columnEntryValues = (LibraryGridColumns.AUTO..LibraryGridColumns.MAX_COLUMNS).toList()
    val columnEntries =
        columnEntryValues.map { count ->
            if (count == LibraryGridColumns.AUTO) {
                context.getString(R.string.columns_auto)
            } else {
                context.getString(R.string._per_row, count)
            }
        }

    val listState = rememberLazyListState()
    val keyToIndex =
        remember {
            buildMap {
                var index = 0
                put("category_general", index++)
                put(Keys.removeArticles, index++)
                put(Keys.showLibrarySearchSuggestions, index++)
                put("library_display_options", index++)
                put(Keys.portraitColumns, index++)
                put(Keys.landscapeColumns, index++)
                put("mark_duplicate_read_chapter_read", index++)
                put(Keys.showChapterThumbnailsByDefault, index++)
                put(Keys.showChapterThumbnailsInRecents, index++)
                put("category_chapter_swipes", index++)
                put(Keys.swipeChapterToEndAction, index++)
                put(Keys.swipeChapterToStartAction, index++)
                put("category_categories", index++)
                put("edit_categories", index++)
                put(Keys.defaultCategory, index++)
                put(Keys.libraryCategoryTabs, index++)
                put("hide_hopper", index++)
                put(Keys.autoHideHopper, index++)
                put("hopper_gravity", index++)
                put("category_global_updates", index++)
                put(Keys.libraryUpdateInterval, index++)
                put("library_update_restriction", index++)
                put("library_update_manga_restriction", index++)
                put("library_update_categories", index++)
                put(Keys.refreshCoversToo, index++)
                put(Keys.autoUpdateMetadata, index++)
                put(Keys.autoUpdateMangaTitles, index++)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val highlightedBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "category_general") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_general") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.general),
            )
        }
        item(key = Keys.removeArticles) {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == Keys.removeArticles) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.sort_by_ignoring_articles),
                summary = stringResource(R.string.when_sorting_ignore_articles),
                checked = removeArticles,
                onCheckedChange = { preferences.removeArticles().set(it) },
            )
        }
        item(key = Keys.showLibrarySearchSuggestions) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey ==
                        Keys.showLibrarySearchSuggestions
                    ) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.search_suggestions),
                summary = stringResource(R.string.search_tips_show_periodically),
                checked = showSearchSuggestions,
                onCheckedChange = { value ->
                    preferences.showLibrarySearchSuggestions().set(value)
                    onSearchSuggestionsChange(value)
                },
            )
        }
        item(key = "library_display_options") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "library_display_options") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.display_options),
                summary = stringResource(R.string.can_be_found_in_library_filters),
                onClick = onDisplayOptionsClick,
            )
        }
        item(key = Keys.portraitColumns) {
            val selectedIndex = columnEntryValues.indexOf(portraitColumns).takeIf { it >= 0 } ?: 0
            ListPreferenceRow(
                modifier = if (highlightedKey == Keys.portraitColumns) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.portrait_columns),
                summary = columnEntries[selectedIndex],
                onClick = {
                    showSingleChoiceDialog(
                        context = context,
                        title = context.getString(R.string.portrait_columns),
                        entries = columnEntries,
                        selectedIndex = selectedIndex,
                    ) { pos ->
                        preferences.portraitColumns().set(columnEntryValues[pos])
                    }
                },
            )
        }
        item(key = Keys.landscapeColumns) {
            val selectedIndex = columnEntryValues.indexOf(landscapeColumns).takeIf { it >= 0 } ?: 0
            ListPreferenceRow(
                modifier = if (highlightedKey == Keys.landscapeColumns) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.landscape_columns),
                summary = columnEntries[selectedIndex],
                onClick = {
                    showSingleChoiceDialog(
                        context = context,
                        title = context.getString(R.string.landscape_columns),
                        entries = columnEntries,
                        selectedIndex = selectedIndex,
                    ) { pos ->
                        preferences.landscapeColumns().set(columnEntryValues[pos])
                    }
                },
            )
        }
        item(key = "mark_duplicate_read_chapter_read") {
            ListPreferenceRow(
                modifier =
                    if (highlightedKey ==
                        "mark_duplicate_read_chapter_read"
                    ) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.pref_mark_duplicate_read_chapter_read),
                summary =
                    multiSelectionSummary(
                        context = context,
                        entries = markDuplicateEntries,
                        entryValues = markDuplicateEntryValues,
                        selected = markDuplicateReadChapterAsRead,
                        noSelectionText = context.getString(R.string.never),
                    ),
                onClick = {
                    showMultiChoiceDialog(
                        context = context,
                        title = context.getString(R.string.pref_mark_duplicate_read_chapter_read),
                        entries = markDuplicateEntries,
                        entryValues = markDuplicateEntryValues,
                        initial = markDuplicateReadChapterAsRead,
                    ) { preferences.markDuplicateReadChapterAsRead().set(it) }
                },
            )
        }
        item(key = Keys.showChapterThumbnailsByDefault) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey == Keys.showChapterThumbnailsByDefault) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.show_chapter_thumbnails),
                summary = stringResource(R.string.show_chapter_thumbnails_summary),
                checked = showChapterThumbnailsByDefault,
                onCheckedChange = { preferences.showChapterThumbnailsByDefault().set(it) },
            )
        }
        item(key = Keys.showChapterThumbnailsInRecents) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey == Keys.showChapterThumbnailsInRecents) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.show_chapter_thumbnails_recents),
                checked = showChapterThumbnailsInRecents,
                onCheckedChange = { preferences.showChapterThumbnailsInRecents().set(it) },
            )
        }
        item(key = "category_chapter_swipes") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_chapter_swipes") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.chapter_swipe_actions),
            )
        }
        item(key = Keys.swipeChapterToEndAction) {
            ListPreferenceRow(
                modifier = if (highlightedKey == Keys.swipeChapterToEndAction) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.pref_chapter_swipe_right),
                summary = stringResource(swipeToEndAction.titleResId),
                onClick = {
                    showSingleChoiceDialog(
                        context = context,
                        title = context.getString(R.string.pref_chapter_swipe_right),
                        entries = swipeActionEntries,
                        selectedIndex = ChapterSwipeAction.entries.indexOf(swipeToEndAction),
                    ) { pos ->
                        preferences.swipeChapterToEndAction().set(ChapterSwipeAction.entries[pos])
                    }
                },
            )
        }
        item(key = Keys.swipeChapterToStartAction) {
            ListPreferenceRow(
                modifier = if (highlightedKey == Keys.swipeChapterToStartAction) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.pref_chapter_swipe_left),
                summary = stringResource(swipeToStartAction.titleResId),
                onClick = {
                    showSingleChoiceDialog(
                        context = context,
                        title = context.getString(R.string.pref_chapter_swipe_left),
                        entries = swipeActionEntries,
                        selectedIndex = ChapterSwipeAction.entries.indexOf(swipeToStartAction),
                    ) { pos ->
                        preferences.swipeChapterToStartAction().set(ChapterSwipeAction.entries[pos])
                    }
                },
            )
        }
        item(key = "category_categories") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_categories") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.categories),
            )
        }
        item(key = "edit_categories") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "edit_categories") Modifier.background(highlightedBackground) else Modifier,
                title =
                    stringResource(
                        if (dbCategories.isNotEmpty()) R.string.edit_categories else R.string.add_categories,
                    ),
                summary =
                    if (dbCategories.isNotEmpty()) {
                        context.resources.getQuantityString(
                            R.plurals.category_plural,
                            dbCategories.size,
                            dbCategories.size,
                        )
                    } else {
                        null
                    },
                onClick = onEditCategoriesClick,
            )
        }
        item(key = Keys.defaultCategory) {
            ListPreferenceRow(
                modifier = if (highlightedKey == Keys.defaultCategory) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.default_category),
                summary = categoryName(defaultCategory),
                onClick = {
                    showSingleChoiceDialog(
                        context = context,
                        title = context.getString(R.string.default_category),
                        entries = defaultCategoryEntries,
                        selectedIndex = defaultCategoryEntryValues.indexOf(defaultCategory),
                    ) { pos ->
                        preferences.getInt(Keys.defaultCategory, -2).set(defaultCategoryEntryValues[pos])
                    }
                },
            )
        }
        item(key = Keys.libraryCategoryTabs) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey == Keys.libraryCategoryTabs) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.show_category_tabs),
                summary = stringResource(R.string.show_category_tabs_summary),
                checked = useCategoryTabs,
                onCheckedChange = { preferences.libraryCategoryTabs().set(it) },
            )
        }
        item(key = "hide_hopper") {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey == "hide_hopper") {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.show_category_hopper),
                checked = !hideHopper,
                enabled = !useCategoryTabs,
                onCheckedChange = { preferences.hideHopper().set(!it) },
            )
        }
        item(key = Keys.autoHideHopper) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey == Keys.autoHideHopper) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.hide_hopper_on_scroll),
                checked = autohideHopper,
                enabled = !useCategoryTabs && !hideHopper,
                onCheckedChange = { preferences.autohideHopper().set(it) },
            )
        }
        item(key = "hopper_gravity") {
            val hopperPositionEntries =
                listOf(
                    stringResource(R.string.right),
                    stringResource(R.string.left),
                )
            val hopperPositionIndex = if (hopperGravity == 2) 1 else 0
            ListPreferenceRow(
                modifier =
                    if (highlightedKey == "hopper_gravity") {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.category_hopper_position),
                summary = hopperPositionEntries[hopperPositionIndex],
                enabled = !useCategoryTabs && !hideHopper,
                onClick = {
                    showSingleChoiceDialog(
                        context = context,
                        title = context.getString(R.string.category_hopper_position),
                        entries = hopperPositionEntries,
                        selectedIndex = hopperPositionIndex,
                    ) { pos ->
                        preferences.hopperGravity().set(if (pos == 1) 2 else 0)
                    }
                },
            )
        }
        item(key = "category_global_updates") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_global_updates") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.global_updates),
            )
        }
        item(key = Keys.libraryUpdateInterval) {
            ListPreferenceRow(
                modifier = if (highlightedKey == Keys.libraryUpdateInterval) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.library_update_frequency),
                summary =
                    updateIntervalSelectedIndex
                        .takeIf { it != -1 }
                        ?.let { stringResource(updateIntervalEntriesRes[it]) }
                        ?: "",
                onClick = {
                    showSingleChoiceDialog(
                        context = context,
                        title = context.getString(R.string.library_update_frequency),
                        entries = updateIntervalEntriesRes.map { context.getString(it) },
                        selectedIndex = updateIntervalSelectedIndex,
                    ) { pos ->
                        val value = updateIntervalEntryValues[pos]
                        preferences.libraryUpdateInterval().set(value)
                        onLibraryUpdateIntervalChange(value)
                    }
                },
            )
        }
        item(key = "library_update_restriction") {
            AnimatedPreferenceVisibility(visible = libraryUpdateInterval > 0) {
                ListPreferenceRow(
                    modifier = if (highlightedKey == "library_update_restriction") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.library_update_restriction),
                    summary =
                        context.getString(
                            R.string.restrictions_,
                            multiSelectionSummary(
                                context = context,
                                entries = deviceRestrictionEntries,
                                entryValues = deviceRestrictionEntryValues,
                                selected = libraryUpdateDeviceRestriction,
                                noSelectionText = context.getString(R.string.none),
                            ),
                        ),
                    onClick = {
                        showMultiChoiceDialog(
                            context = context,
                            title = context.getString(R.string.library_update_restriction),
                            entries = deviceRestrictionEntries,
                            entryValues = deviceRestrictionEntryValues,
                            initial = libraryUpdateDeviceRestriction,
                        ) { value ->
                            preferences.libraryUpdateDeviceRestriction().set(value)
                            onLibraryUpdateDeviceRestrictionChange()
                        }
                    },
                )
            }
        }
        item(key = "library_update_manga_restriction") {
            ListPreferenceRow(
                modifier =
                    if (highlightedKey ==
                        "library_update_manga_restriction"
                    ) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.pref_library_update_manga_restriction),
                summary =
                    multiSelectionSummary(
                        context = context,
                        entries = mangaRestrictionEntries,
                        entryValues = mangaRestrictionEntryValues,
                        selected = libraryUpdateMangaRestriction,
                        noSelectionText = context.getString(R.string.none),
                    ),
                onClick = {
                    showMultiChoiceDialog(
                        context = context,
                        title = context.getString(R.string.pref_library_update_manga_restriction),
                        entries = mangaRestrictionEntries,
                        entryValues = mangaRestrictionEntryValues,
                        initial = libraryUpdateMangaRestriction,
                    ) { preferences.libraryUpdateMangaRestriction().set(it) }
                },
            )
        }
        item(key = "library_update_categories") {
            ListPreferenceRow(
                modifier = if (highlightedKey == "library_update_categories") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.categories),
                summary =
                    triStateSummary(
                        context = context,
                        entries = triStateEntries,
                        entryValues = triStateEntryValues,
                        included = libraryUpdateCategories,
                        excluded = libraryUpdateCategoriesExclude,
                    ),
                onClick = {
                    showTriStateDialog(
                        context = context,
                        title = context.getString(R.string.categories),
                        entries = triStateEntries,
                        entryValues = triStateEntryValues,
                        included = libraryUpdateCategories,
                        excluded = libraryUpdateCategoriesExclude,
                    ) { included, excluded ->
                        preferences.libraryUpdateCategories().set(included)
                        preferences.libraryUpdateCategoriesExclude().set(excluded)
                    }
                },
            )
        }
        item(key = Keys.refreshCoversToo) {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == Keys.refreshCoversToo) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.auto_refresh_covers),
                summary = stringResource(R.string.auto_refresh_covers_summary),
                checked = refreshCoversToo,
                onCheckedChange = { preferences.refreshCoversToo().set(it) },
            )
        }
        item(key = Keys.autoUpdateMetadata) {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == Keys.autoUpdateMetadata) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.pref_library_update_refresh_metadata),
                summary = stringResource(R.string.pref_library_update_refresh_metadata_summary),
                checked = autoUpdateMetadata,
                onCheckedChange = { preferences.autoUpdateMetadata().set(it) },
            )
        }
        item(key = Keys.autoUpdateMangaTitles) {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == Keys.autoUpdateMangaTitles) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.pref_update_library_manga_titles),
                summary = stringResource(R.string.pref_update_library_manga_titles_summary),
                checked = autoUpdateMangaTitles,
                onCheckedChange = { preferences.autoUpdateMangaTitles().set(it) },
            )
        }
    }
}

private fun multiSelectionSummary(
    context: Context,
    entries: List<String>,
    entryValues: List<String>,
    selected: Set<String>,
    noSelectionText: String,
): String {
    val values =
        entryValues
            .mapIndexedNotNull { index, value -> if (value in selected) entries.getOrNull(index) else null }
    val displayValues = if (values.isEmpty()) listOf(noSelectionText) else values
    return displayValues.joinToString()
}

private fun triStateSummary(
    context: Context,
    entries: List<String>,
    entryValues: List<String>,
    included: Set<String>,
    excluded: Set<String>,
): String {
    var includedStrings =
        entryValues
            .mapIndexedNotNull { index, value -> if (value in included) entries.getOrNull(index) else null }
    if (includedStrings.isEmpty()) {
        includedStrings = listOf(context.getString(R.string.all))
    }
    val excludedStrings =
        entryValues
            .mapIndexedNotNull { index, value -> if (value in excluded) entries.getOrNull(index) else null }
            .takeIf { it.isNotEmpty() }
            ?: listOf(context.getString(R.string.none))
    return context.getString(R.string.include_, includedStrings.joinToString()) + "\n" +
        context.getString(R.string.exclude_, excludedStrings.joinToString())
}

private fun showSingleChoiceDialog(
    context: Context,
    title: String,
    entries: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
) {
    context
        .materialAlertDialog()
        .setTitle(title)
        .setSingleChoiceItems(entries.toTypedArray(), selectedIndex) { dialog, pos ->
            onSelected(pos)
            dialog.dismiss()
        }.setNegativeButton(android.R.string.cancel, null)
        .show()
}

private fun showMultiChoiceDialog(
    context: Context,
    title: String,
    entries: List<String>,
    entryValues: List<String>,
    initial: Set<String>,
    onConfirm: (Set<String>) -> Unit,
) {
    val selected = BooleanArray(entryValues.size) { entryValues[it] in initial }
    context
        .materialAlertDialog()
        .setTitle(title)
        .setMultiChoiceItems(entries.toTypedArray(), selected) { _, pos, checked ->
            selected[pos] = checked
        }.setPositiveButton(android.R.string.ok) { _, _ ->
            onConfirm(
                entryValues
                    .filterIndexed { index, _ -> selected[index] }
                    .toSet(),
            )
        }.setNegativeButton(android.R.string.cancel, null)
        .show()
}

private fun showTriStateDialog(
    context: Context,
    title: String,
    entries: List<String>,
    entryValues: List<String>,
    included: Set<String>,
    excluded: Set<String>,
    onConfirm: (Set<String>, Set<String>) -> Unit,
) {
    val allPos = 0
    val items = listOf(context.getString(R.string.all)) + entries
    val preselected =
        intArrayOf(
            if (included.isEmpty()) {
                TriStateCheckBox.State.CHECKED.ordinal
            } else {
                TriStateCheckBox.State.UNCHECKED.ordinal
            },
        ) +
            entryValues
                .map { value ->
                    when (value) {
                        in included -> TriStateCheckBox.State.CHECKED.ordinal
                        in excluded -> TriStateCheckBox.State.IGNORE.ordinal
                        else -> TriStateCheckBox.State.UNCHECKED.ordinal
                    }
                }.toIntArray()
    var includedItems = included
    var excludedItems = excluded
    context
        .materialAlertDialog()
        .setTitle(title)
        .setPositiveButton(android.R.string.ok) { _, _ ->
            onConfirm(includedItems, excludedItems)
        }.setNegativeButton(android.R.string.cancel, null)
        .setTriStateItems(
            items = items,
            disabledIndices = intArrayOf(allPos),
            initialSelection = preselected,
        ) { adapter, sels, _, _, _ ->
            val selections = sels.filterIndexed { index, _ -> index != allPos }
            includedItems =
                selections
                    .mapIndexed { index, value ->
                        if (value == TriStateCheckBox.State.CHECKED.ordinal) index else null
                    }.filterNotNull()
                    .map { entryValues[it] }
                    .toSet()
            excludedItems =
                selections
                    .mapIndexed { index, value ->
                        if (value == TriStateCheckBox.State.IGNORE.ordinal) index else null
                    }.filterNotNull()
                    .map { entryValues[it] }
                    .toSet()
            if (includedItems.isEmpty()) {
                adapter.checkItems(intArrayOf(allPos))
            } else {
                adapter.uncheckItems(intArrayOf(allPos))
            }
        }.show()
}
