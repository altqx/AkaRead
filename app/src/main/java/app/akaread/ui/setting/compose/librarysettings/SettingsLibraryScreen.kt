package app.akaread.ui.setting.compose.librarysettings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import app.akaread.data.readinglist.CblEntry
import app.akaread.data.readinglist.CblReadingList
import app.akaread.ui.library.LibraryGridColumns
import app.akaread.ui.library.smart.SmartCategory
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.ConnectedTogglePreferenceRow
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.MultiChoiceDialog
import app.akaread.ui.setting.compose.SegmentedPreferenceGroup
import app.akaread.ui.setting.compose.SettingsAlertDialog
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.TriStateChoiceDialog
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.compose.multiSelectionSummary
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import app.akaread.ui.setting.compose.triStateSelectionSummary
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
    readingLists: List<CblReadingList> = emptyList(),
    activeReadingListEntries: Map<String, Pair<Long, Long>> = emptyMap(),
    smartCategories: List<SmartCategory> = emptyList(),
    onImportCblClick: () -> Unit = {},
    onRelinkReadingListsClick: () -> Unit = {},
    onOpenReadingListEntry: (listId: String, entry: CblEntry) -> Unit = { _, _ -> },
    onOpenPreviousReadingListEntry: (listId: String, currentMangaId: Long, currentChapterId: Long) -> Unit = { _, _, _ -> },
    onOpenNextReadingListEntry: (listId: String, currentMangaId: Long, currentChapterId: Long) -> Unit = { _, _, _ -> },
    onDeleteReadingList: (CblReadingList) -> Unit = {},
    onCreateSmartCategory: (name: String, query: String) -> Unit = { _, _ -> },
    onToggleSmartCategory: (id: String, enabled: Boolean) -> Unit = { _, _ -> },
    onResetSmartCategoryPresets: () -> Unit = {},
) {
    val context = LocalContext.current
    val categories = listOf(Category.createDefault(context)) + dbCategories
    val readingListsCount = readingLists.size
    val readingListsGhostCount = readingLists.sumOf { it.ghostCount }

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
    var showReadingListsDialog by remember { mutableStateOf(false) }
    var selectedReadingListId by remember { mutableStateOf<String?>(null) }
    var showSmartCategoriesDialog by remember { mutableStateOf(false) }
    var showCreateSmartCategoryDialog by remember { mutableStateOf(false) }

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
                put("category_reading_lists_smart_categories", 3)
                put("reading_lists_manage", 3)
                put("reading_lists_import_cbl", 3)
                put("reading_lists_relink", 3)
                put("smart_categories_manage", 3)
                put("smart_categories_create", 3)
                put("smart_categories_reset", 3)
                put("category_global_updates", 4)
                put(Keys.libraryUpdateInterval, 4)
                put("library_update_restriction", 4)
                put("library_update_manga_restriction", 4)
                put("library_update_categories", 4)
                put(Keys.refreshCoversToo, 4)
                put(Keys.autoUpdateMetadata, 4)
                put(Keys.autoUpdateMangaTitles, 4)
                put(Keys.notifyHiatusReturnAndFinale, 4)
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
                                entryValues = markDuplicateEntryValues,
                                entries = markDuplicateEntries,
                                selected = markDuplicateReadChapterAsRead,
                                emptyLabel = stringResource(R.string.never),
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

        item(key = "group_reading_lists_smart_categories") {
            SegmentedPreferenceGroup(
                title = "Reading Lists & Smart Categories",
                headerHighlighted = highlightedKey == "category_reading_lists_smart_categories",
            ) {
                item { shapes ->
                    val readingListsSummary =
                        if (readingListsCount == 0) {
                            "No reading lists imported"
                        } else {
                            val listLabel = if (readingListsCount == 1) "reading list" else "reading lists"
                            val linkLabel =
                                if (readingListsGhostCount > 0) {
                                    "$readingListsGhostCount unlinked"
                                } else {
                                    "all entries linked"
                                }
                            "$readingListsCount $listLabel · $linkLabel"
                        }
                    ClickPreferenceRow(
                        title = "Reading lists",
                        summary = readingListsSummary,
                        onClick = {
                            selectedReadingListId = null
                            showReadingListsDialog = true
                        },
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "reading_lists_manage",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = "Import CBL reading list",
                        summary = "Pick a .cbl XML or JSON reading list file",
                        onClick = onImportCblClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "reading_lists_import_cbl",
                    )
                }
                if (readingListsCount > 0) {
                    item { shapes ->
                        ClickPreferenceRow(
                            title = "Relink reading lists",
                            summary = "Match unlinked CBL entries against your current library",
                            onClick = onRelinkReadingListsClick,
                            shapes = shapes,
                            highlighted = highlightedKey == "reading_lists_relink",
                        )
                    }
                }
                item { shapes ->
                    val enabledCount = smartCategories.count { it.enabled }
                    val smartSummary =
                        if (smartCategories.isEmpty()) {
                            "No smart categories configured"
                        } else {
                            "$enabledCount of ${smartCategories.size} enabled"
                        }
                    ClickPreferenceRow(
                        title = "Smart categories",
                        summary = smartSummary,
                        onClick = { showSmartCategoriesDialog = true },
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "smart_categories_manage",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = "Create smart category",
                        summary = "Define a custom library query rule",
                        onClick = { showCreateSmartCategoryDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == "smart_categories_create",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = "Reset smart category presets",
                        summary = "Restore built-in Top Unread, Dropping Soon, Binge Ready, and Completed Backlog rules",
                        onClick = onResetSmartCategoryPresets,
                        shapes = shapes,
                        highlighted = highlightedKey == "smart_categories_reset",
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
                                        entryValues = deviceRestrictionEntryValues,
                                        entries = deviceRestrictionEntries,
                                        selected = libraryUpdateDeviceRestriction,
                                        emptyLabel = stringResource(R.string.none),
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
                                entryValues = mangaRestrictionEntryValues,
                                entries = mangaRestrictionEntries,
                                selected = libraryUpdateMangaRestriction,
                                emptyLabel = stringResource(R.string.none),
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
                            triStateSelectionSummary(
                                entryValues = triStateEntryValues,
                                entries = triStateEntries,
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
    if (showReadingListsDialog) {
        val selectedReadingList =
            selectedReadingListId?.let { id -> readingLists.firstOrNull { it.id == id } }
        if (selectedReadingList == null) {
            SettingsAlertDialog(
                title = "Reading lists",
                onDismiss = {
                    selectedReadingListId = null
                    showReadingListsDialog = false
                },
                text = {
                    if (readingLists.isEmpty()) {
                        Text(
                            text = "No reading lists saved. Import a .cbl reading list file to get started.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 420.dp)
                                    .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                        ) {
                            readingLists.forEachIndexed { index, list ->
                                val entryCount = list.entries.size
                                val ghostCount = list.ghostCount
                                val entryLabel = if (entryCount == 1) "entry" else "entries"
                                val summaryText =
                                    if (ghostCount > 0) {
                                        "$entryCount $entryLabel · $ghostCount unlinked"
                                    } else {
                                        "$entryCount $entryLabel · all linked"
                                    }
                                SegmentedListItem(
                                    onClick = { selectedReadingListId = list.id },
                                    shapes = ListItemDefaults.segmentedShapes(index, readingLists.size),
                                    colors =
                                        ListItemDefaults.segmentedColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        ),
                                    supportingContent = {
                                        Text(
                                            text = summaryText,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    },
                                    content = {
                                        Text(
                                            text = list.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                    },
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            selectedReadingListId = null
                            showReadingListsDialog = false
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(text = stringResource(android.R.string.ok))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            selectedReadingListId = null
                            showReadingListsDialog = false
                            onImportCblClick()
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(text = "Import CBL")
                    }
                },
            )
        } else {
            val totalEntries = selectedReadingList.entries.size
            val ghostCount = selectedReadingList.ghostCount
            val linkedCount = totalEntries - ghostCount
            val storedPair = activeReadingListEntries[selectedReadingList.id]
            val activeIndex =
                storedPair
                    ?.let { (mId, cId) ->
                        selectedReadingList.entries.indexOfFirst {
                            it.linkedMangaId == mId && it.linkedChapterId == cId
                        }
                    }?.takeIf { it >= 0 }
                    ?: selectedReadingList.entries.indexOfFirst { !it.isGhost }.takeIf { it >= 0 }
            val activeEntry = activeIndex?.let { selectedReadingList.entries[it] }
            val activeMangaId = activeEntry?.linkedMangaId
            val activeChapterId = activeEntry?.linkedChapterId
            val hasPreviousLinked =
                activeIndex != null &&
                    selectedReadingList.entries.subList(0, activeIndex).any { !it.isGhost }
            val hasNextLinked =
                activeIndex != null &&
                    selectedReadingList.entries.subList(activeIndex + 1, totalEntries).any { !it.isGhost }

            SettingsAlertDialog(
                title = selectedReadingList.name,
                onDismiss = {
                    selectedReadingListId = null
                    showReadingListsDialog = false
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val entryLabel = if (totalEntries == 1) "entry" else "entries"
                        Text(
                            text = "$totalEntries $entryLabel · $linkedCount linked · $ghostCount unlinked",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (activeMangaId != null && activeChapterId != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TextButton(
                                    onClick = {
                                        selectedReadingListId = null
                                        showReadingListsDialog = false
                                        onOpenPreviousReadingListEntry(
                                            selectedReadingList.id,
                                            activeMangaId,
                                            activeChapterId,
                                        )
                                    },
                                    enabled = hasPreviousLinked,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(text = "Previous")
                                }
                                TextButton(
                                    onClick = {
                                        selectedReadingListId = null
                                        showReadingListsDialog = false
                                        onOpenNextReadingListEntry(
                                            selectedReadingList.id,
                                            activeMangaId,
                                            activeChapterId,
                                        )
                                    },
                                    enabled = hasNextLinked,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(text = "Next")
                                }
                            }
                        }
                        if (selectedReadingList.entries.isEmpty()) {
                            Text(
                                text = "This reading list has no entries.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 360.dp)
                                        .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                            ) {
                                selectedReadingList.entries.forEachIndexed { index, entry ->
                                    val isLinked = !entry.isGhost
                                    val isCurrent = index == activeIndex
                                    val titleText =
                                        if (entry.number.isBlank()) {
                                            "${index + 1}. ${entry.series}"
                                        } else {
                                            "${index + 1}. ${entry.series} #${entry.number}"
                                        }
                                    val statusText =
                                        if (isLinked) {
                                            "Linked · ${entry.issueType.toWireValue()}"
                                        } else {
                                            "Unlinked (ghost) · ${entry.issueType.toWireValue()}"
                                        }
                                    SegmentedListItem(
                                        selected = isCurrent,
                                        onClick = {
                                            if (isLinked) {
                                                selectedReadingListId = null
                                                showReadingListsDialog = false
                                                onOpenReadingListEntry(selectedReadingList.id, entry)
                                            }
                                        },
                                        enabled = isLinked,
                                        shapes = ListItemDefaults.segmentedShapes(index, totalEntries),
                                        colors =
                                            ListItemDefaults.segmentedColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                            ),
                                        supportingContent = {
                                            Text(
                                                text = statusText,
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        },
                                        content = {
                                            Text(
                                                text = titleText,
                                                style = MaterialTheme.typography.bodyLarge,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { selectedReadingListId = null },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(text = "Back")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            val listToDelete = selectedReadingList
                            selectedReadingListId = null
                            onDeleteReadingList(listToDelete)
                        },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(text = stringResource(R.string.delete))
                    }
                },
            )
        }
    }
    if (showSmartCategoriesDialog) {
        SettingsAlertDialog(
            title = "Smart categories",
            onDismiss = { showSmartCategoriesDialog = false },
            text = {
                if (smartCategories.isEmpty()) {
                    Text(
                        text = "No smart categories configured. Reset presets or create a custom rule.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                                .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    ) {
                        smartCategories.forEachIndexed { index, smartCategory ->
                            SegmentedListItem(
                                checked = smartCategory.enabled,
                                onCheckedChange = { checked -> onToggleSmartCategory(smartCategory.id, checked) },
                                shapes = ListItemDefaults.segmentedShapes(index, smartCategories.size),
                                colors =
                                    ListItemDefaults.segmentedColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                leadingContent = {
                                    Checkbox(
                                        checked = smartCategory.enabled,
                                        onCheckedChange = null,
                                        modifier = Modifier.clearAndSetSemantics {},
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        text = smartCategory.query,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                },
                                content = {
                                    Text(
                                        text = smartCategory.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showSmartCategoriesDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onResetSmartCategoryPresets()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = "Reset presets")
                }
            },
        )
    }
    if (showCreateSmartCategoryDialog) {
        var nameInput by remember { mutableStateOf("") }
        var queryInput by remember { mutableStateOf("") }
        val canSave = nameInput.isNotBlank() && queryInput.isNotBlank()
        SettingsAlertDialog(
            title = "Create smart category",
            onDismiss = { showCreateSmartCategoryDialog = false },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = queryInput,
                        onValueChange = { queryInput = it },
                        label = { Text("Query (e.g. unread>0 score>=8)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateSmartCategory(nameInput.trim(), queryInput.trim())
                        showCreateSmartCategoryDialog = false
                    },
                    enabled = canSave,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCreateSmartCategoryDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        )
    }
}
