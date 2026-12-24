package app.akaread.ui.setting.compose.librarysettings

import android.content.Context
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.ConnectedTogglePreferenceRow
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.MultiChoiceDialog
import app.akaread.ui.setting.compose.SegmentedPreferenceGroup
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.TriStateChoiceDialog
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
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

    var showPortraitColumnsDialog by remember { mutableStateOf(false) }
    var showLandscapeColumnsDialog by remember { mutableStateOf(false) }
    var showMarkDuplicateDialog by remember { mutableStateOf(false) }
    var showSwipeEndDialog by remember { mutableStateOf(false) }
    var showSwipeStartDialog by remember { mutableStateOf(false) }
    var showDefaultCategoryDialog by remember { mutableStateOf(false) }
    var showUpdateIntervalDialog by remember { mutableStateOf(false) }
    var showDeviceRestrictionDialog by remember { mutableStateOf(false) }
    var showMangaRestrictionDialog by remember { mutableStateOf(false) }
    var showUpdateCategoriesDialog by remember { mutableStateOf(false) }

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
    val notifyHiatusReturnAndFinale by preferences.notifyHiatusReturnAndFinale().collectAsState()

    val markDuplicateEntries =
        listOf(
            stringResource(R.string.pref_mark_duplicate_read_chapter_read_existing),
            stringResource(R.string.pref_mark_duplicate_read_chapter_read_new),
        )
    val markDuplicateEntryValues =
        listOf(MARK_DUPLICATE_CHAPTER_READ_EXISTING, MARK_DUPLICATE_CHAPTER_READ_NEW)
    val markDuplicateOptions = markDuplicateEntryValues.zip(markDuplicateEntries)

    val swipeActionOptions = ChapterSwipeAction.entries.map { it to stringResource(it.titleResId) }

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
    val defaultCategoryOptions = defaultCategoryEntryValues.zip(defaultCategoryEntries)

    val updateIntervalOptions =
        listOf(
            0 to stringResource(R.string.manual),
            12 to stringResource(R.string.every_12_hours),
            24 to stringResource(R.string.daily),
            48 to stringResource(R.string.every_2_days),
            72 to stringResource(R.string.every_3_days),
            168 to stringResource(R.string.weekly),
        )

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
    val deviceRestrictionOptions = deviceRestrictionEntryValues.zip(deviceRestrictionEntries)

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
    val mangaRestrictionOptions = mangaRestrictionEntryValues.zip(mangaRestrictionEntries)

    val triStateEntries = categories.map { it.name }
    val triStateEntryValues = categories.map { it.id.toString() }
    val triStateOptions = triStateEntryValues.zip(triStateEntries)

    val columnEntryValues = (LibraryGridColumns.AUTO..LibraryGridColumns.MAX_COLUMNS).toList()
    val columnEntries =
        columnEntryValues.map { count ->
            if (count == LibraryGridColumns.AUTO) {
                context.getString(R.string.columns_auto)
            } else {
                context.getString(R.string._per_row, count)
            }
        }
    val columnOptions = columnEntryValues.zip(columnEntries)
    val hopperPositionOptions =
        listOf(
            0 to stringResource(R.string.right),
            2 to stringResource(R.string.left),
        )

    val listState = rememberLazyListState()
    val keyToIndex =
        remember {
            buildMap {
                put("category_general", 0)
                put(Keys.removeArticles, 0)
                put(Keys.showLibrarySearchSuggestions, 0)
                put("library_display_options", 0)
                put(Keys.portraitColumns, 0)
                put(Keys.landscapeColumns, 0)
                put("mark_duplicate_read_chapter_read", 0)
                put(Keys.showChapterThumbnailsByDefault, 0)
                put(Keys.showChapterThumbnailsInRecents, 0)
                put("category_chapter_swipes", 1)
                put(Keys.swipeChapterToEndAction, 1)
                put(Keys.swipeChapterToStartAction, 1)
                put("category_categories", 2)
                put("edit_categories", 2)
                put(Keys.defaultCategory, 2)
                put(Keys.libraryCategoryTabs, 2)
                put("hide_hopper", 2)
                put(Keys.autoHideHopper, 2)
                put("hopper_gravity", 2)
                put("category_global_updates", 3)
                put(Keys.libraryUpdateInterval, 3)
                put("library_update_restriction", 3)
                put("library_update_manga_restriction", 3)
                put("library_update_categories", 3)
                put(Keys.refreshCoversToo, 3)
                put(Keys.autoUpdateMetadata, 3)
                put(Keys.autoUpdateMangaTitles, 3)
                put(Keys.notifyHiatusReturnAndFinale, 3)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 4.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
    ) {
        item(key = "group_library_general") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.general),
                headerHighlighted = highlightedKey == "category_general",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.sort_by_ignoring_articles),
                        summary = stringResource(R.string.when_sorting_ignore_articles),
                        checked = removeArticles,
                        onCheckedChange = { preferences.removeArticles().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.removeArticles,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.search_suggestions),
                        summary = stringResource(R.string.search_tips_show_periodically),
                        checked = showSearchSuggestions,
                        onCheckedChange = { value ->
                            preferences.showLibrarySearchSuggestions().set(value)
                            onSearchSuggestionsChange(value)
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.showLibrarySearchSuggestions,
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.display_options),
                        summary = stringResource(R.string.can_be_found_in_library_filters),
                        onClick = onDisplayOptionsClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "library_display_options",
                    )
                }
                item { shapes ->
                    val label = columnOptions.firstOrNull { it.first == portraitColumns }?.second ?: columnEntries.first()
                    ListPreferenceRow(
                        title = stringResource(R.string.portrait_columns),
                        summary = label,
                        valueBadge = label,
                        onClick = { showPortraitColumnsDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.portraitColumns,
                    )
                }
                item { shapes ->
                    val label = columnOptions.firstOrNull { it.first == landscapeColumns }?.second ?: columnEntries.first()
                    ListPreferenceRow(
                        title = stringResource(R.string.landscape_columns),
                        summary = label,
                        valueBadge = label,
                        onClick = { showLandscapeColumnsDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.landscapeColumns,
                    )
                }
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.pref_mark_duplicate_read_chapter_read),
                        summary =
                            multiSelectionSummary(
                                entries = markDuplicateEntries,
                                entryValues = markDuplicateEntryValues,
                                selected = markDuplicateReadChapterAsRead,
                                noSelectionText = context.getString(R.string.never),
                            ),
                        onClick = { showMarkDuplicateDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == "mark_duplicate_read_chapter_read",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.show_chapter_thumbnails),
                        summary = stringResource(R.string.show_chapter_thumbnails_summary),
                        checked = showChapterThumbnailsByDefault,
                        onCheckedChange = { preferences.showChapterThumbnailsByDefault().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.showChapterThumbnailsByDefault,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.show_chapter_thumbnails_recents),
                        checked = showChapterThumbnailsInRecents,
                        onCheckedChange = { preferences.showChapterThumbnailsInRecents().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.showChapterThumbnailsInRecents,
                    )
                }
            }
        }

        item(key = "group_chapter_swipes") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.chapter_swipe_actions),
                headerHighlighted = highlightedKey == "category_chapter_swipes",
            ) {
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.pref_chapter_swipe_right),
                        summary = stringResource(swipeToEndAction.titleResId),
                        onClick = { showSwipeEndDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.swipeChapterToEndAction,
                    )
                }
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.pref_chapter_swipe_left),
                        summary = stringResource(swipeToStartAction.titleResId),
                        onClick = { showSwipeStartDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.swipeChapterToStartAction,
                    )
                }
            }
        }

        item(key = "group_categories") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.categories),
                headerHighlighted = highlightedKey == "category_categories",
            ) {
                item { shapes ->
                    ClickPreferenceRow(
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
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "edit_categories",
                    )
                }
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.default_category),
                        summary = categoryName(defaultCategory),
                        onClick = { showDefaultCategoryDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.defaultCategory,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.show_category_tabs),
                        summary = stringResource(R.string.show_category_tabs_summary),
                        checked = useCategoryTabs,
                        onCheckedChange = { preferences.libraryCategoryTabs().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.libraryCategoryTabs,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.show_category_hopper),
                        checked = !hideHopper,
                        enabled = !useCategoryTabs,
                        onCheckedChange = { preferences.hideHopper().set(!it) },
                        shapes = shapes,
                        highlighted = highlightedKey == "hide_hopper",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.hide_hopper_on_scroll),
                        checked = autohideHopper,
                        enabled = !useCategoryTabs && !hideHopper,
                        onCheckedChange = { preferences.autohideHopper().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.autoHideHopper,
                    )
                }
                item { shapes ->
                    ConnectedTogglePreferenceRow(
                        title = stringResource(R.string.category_hopper_position),
                        options = hopperPositionOptions,
                        selectedValue = if (hopperGravity == 2) 2 else 0,
                        onSelect = { preferences.hopperGravity().set(it) },
                        enabled = !useCategoryTabs && !hideHopper,
                        shapes = shapes,
                        highlighted = highlightedKey == "hopper_gravity",
                    )
                }
            }
        }

        item(key = "group_global_updates") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.global_updates),
                headerHighlighted = highlightedKey == "category_global_updates",
            ) {
                item { shapes ->
                    val intervalLabel = updateIntervalOptions.firstOrNull { it.first == libraryUpdateInterval }?.second
                    ListPreferenceRow(
                        title = stringResource(R.string.library_update_frequency),
                        summary = intervalLabel,
                        valueBadge = intervalLabel,
                        onClick = { showUpdateIntervalDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.libraryUpdateInterval,
                    )
                }
                if (libraryUpdateInterval > 0) {
                    item { shapes ->
                        ListPreferenceRow(
                            title = stringResource(R.string.library_update_restriction),
                            summary =
                                context.getString(
                                    R.string.restrictions_,
                                    multiSelectionSummary(
                                        entries = deviceRestrictionEntries,
                                        entryValues = deviceRestrictionEntryValues,
                                        selected = libraryUpdateDeviceRestriction,
                                        noSelectionText = context.getString(R.string.none),
                                    ),
                                ),
                            onClick = { showDeviceRestrictionDialog = true },
                            shapes = shapes,
                            highlighted = highlightedKey == "library_update_restriction",
                        )
                    }
                }
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.pref_library_update_manga_restriction),
                        summary =
                            multiSelectionSummary(
                                entries = mangaRestrictionEntries,
                                entryValues = mangaRestrictionEntryValues,
                                selected = libraryUpdateMangaRestriction,
                                noSelectionText = context.getString(R.string.none),
                            ),
                        onClick = { showMangaRestrictionDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == "library_update_manga_restriction",
                    )
                }
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.categories),
                        summary =
                            triStateSummary(
                                context = context,
                                entries = triStateEntries,
                                entryValues = triStateEntryValues,
                                included = libraryUpdateCategories,
                                excluded = libraryUpdateCategoriesExclude,
                            ),
                        onClick = { showUpdateCategoriesDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == "library_update_categories",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.auto_refresh_covers),
                        summary = stringResource(R.string.auto_refresh_covers_summary),
                        checked = refreshCoversToo,
                        onCheckedChange = { preferences.refreshCoversToo().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.refreshCoversToo,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_library_update_refresh_metadata),
                        summary = stringResource(R.string.pref_library_update_refresh_metadata_summary),
                        checked = autoUpdateMetadata,
                        onCheckedChange = { preferences.autoUpdateMetadata().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.autoUpdateMetadata,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_update_library_manga_titles),
                        summary = stringResource(R.string.pref_update_library_manga_titles_summary),
                        checked = autoUpdateMangaTitles,
                        onCheckedChange = { preferences.autoUpdateMangaTitles().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.autoUpdateMangaTitles,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_notify_hiatus_return_and_finale),
                        summary = stringResource(R.string.pref_notify_hiatus_return_and_finale_summary),
                        checked = notifyHiatusReturnAndFinale,
                        onCheckedChange = { preferences.notifyHiatusReturnAndFinale().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.notifyHiatusReturnAndFinale,
                    )
                }
            }
        }
    }

    if (showPortraitColumnsDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.portrait_columns),
            options = columnOptions,
            selectedValue = portraitColumns,
            onDismiss = { showPortraitColumnsDialog = false },
            onSelect = { value ->
                preferences.portraitColumns().set(value)
                showPortraitColumnsDialog = false
            },
        )
    }
    if (showLandscapeColumnsDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.landscape_columns),
            options = columnOptions,
            selectedValue = landscapeColumns,
            onDismiss = { showLandscapeColumnsDialog = false },
            onSelect = { value ->
                preferences.landscapeColumns().set(value)
                showLandscapeColumnsDialog = false
            },
        )
    }
    if (showMarkDuplicateDialog) {
        MultiChoiceDialog(
            title = stringResource(R.string.pref_mark_duplicate_read_chapter_read),
            options = markDuplicateOptions,
            selectedValues = markDuplicateReadChapterAsRead,
            onConfirm = { selected ->
                preferences.markDuplicateReadChapterAsRead().set(selected)
                showMarkDuplicateDialog = false
            },
            onDismiss = { showMarkDuplicateDialog = false },
        )
    }
    if (showSwipeEndDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.pref_chapter_swipe_right),
            options = swipeActionOptions,
            selectedValue = swipeToEndAction,
            onDismiss = { showSwipeEndDialog = false },
            onSelect = { value ->
                preferences.swipeChapterToEndAction().set(value)
                showSwipeEndDialog = false
            },
        )
    }
    if (showSwipeStartDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.pref_chapter_swipe_left),
            options = swipeActionOptions,
            selectedValue = swipeToStartAction,
            onDismiss = { showSwipeStartDialog = false },
            onSelect = { value ->
                preferences.swipeChapterToStartAction().set(value)
                showSwipeStartDialog = false
            },
        )
    }
    if (showDefaultCategoryDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.default_category),
            options = defaultCategoryOptions,
            selectedValue = defaultCategory,
            onDismiss = { showDefaultCategoryDialog = false },
            onSelect = { value ->
                preferences.getInt(Keys.defaultCategory, -2).set(value)
                showDefaultCategoryDialog = false
            },
        )
    }
    if (showUpdateIntervalDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.library_update_frequency),
            options = updateIntervalOptions,
            selectedValue = libraryUpdateInterval,
            onDismiss = { showUpdateIntervalDialog = false },
            onSelect = { value ->
                preferences.libraryUpdateInterval().set(value)
                onLibraryUpdateIntervalChange(value)
                showUpdateIntervalDialog = false
            },
        )
    }
    if (showDeviceRestrictionDialog) {
        MultiChoiceDialog(
            title = stringResource(R.string.library_update_restriction),
            options = deviceRestrictionOptions,
            selectedValues = libraryUpdateDeviceRestriction,
            onConfirm = { value ->
                preferences.libraryUpdateDeviceRestriction().set(value)
                onLibraryUpdateDeviceRestrictionChange()
                showDeviceRestrictionDialog = false
            },
            onDismiss = { showDeviceRestrictionDialog = false },
        )
    }
    if (showMangaRestrictionDialog) {
        MultiChoiceDialog(
            title = stringResource(R.string.pref_library_update_manga_restriction),
            options = mangaRestrictionOptions,
            selectedValues = libraryUpdateMangaRestriction,
            onConfirm = { selected ->
                preferences.libraryUpdateMangaRestriction().set(selected)
                showMangaRestrictionDialog = false
            },
            onDismiss = { showMangaRestrictionDialog = false },
        )
    }
    if (showUpdateCategoriesDialog) {
        TriStateChoiceDialog(
            title = stringResource(R.string.categories),
            options = triStateOptions,
            includedValues = libraryUpdateCategories,
            excludedValues = libraryUpdateCategoriesExclude,
            onConfirm = { included, excluded ->
                preferences.libraryUpdateCategories().set(included)
                preferences.libraryUpdateCategoriesExclude().set(excluded)
                showUpdateCategoriesDialog = false
            },
            onDismiss = { showUpdateCategoriesDialog = false },
        )
    }
}

private fun multiSelectionSummary(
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
