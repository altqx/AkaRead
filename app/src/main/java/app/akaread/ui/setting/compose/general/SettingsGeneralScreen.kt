package app.akaread.ui.setting.compose.general

import android.os.Build
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.preference.PreferenceManager
import app.akaread.R
import app.akaread.data.notification.LiveUpdateNotificationHelper
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.qs.QuickSettingsTileSync
import app.akaread.data.updater.AppDownloadInstallJob
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.ConnectedTogglePreferenceRow
import app.akaread.ui.setting.compose.InfoBannerCard
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.SegmentedPreferenceGroup
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import java.util.Date
import app.akaread.data.preference.PreferenceKeys as Keys

data class LanguageOptions(
    val entries: List<String>,
    val entryValues: List<String>,
    val selectedIndex: Int,
)

@Composable
fun SettingsGeneralScreen(
    preferences: PreferencesHelper,
    showAutoUpdate: Boolean,
    languageTitle: String,
    languageOptions: LanguageOptions,
    onManageNotificationsClick: () -> Unit,
    onOpenLiveUpdateSettingsClick: () -> Unit = {},
    onAddIncognitoTileClick: () -> Unit = {},
    onAddLibraryUpdateTileClick: () -> Unit = {},
    onAddOfflineModeTileClick: () -> Unit = {},
    onLanguageSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current

    var showStartingTabDialog by remember { mutableStateOf(false) }
    var showDateFormatDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }

    val startingTab by preferences.startingTab().collectAsState()
    val backReturnsToStart by preferences.backReturnsToStart().collectAsState()
    val liveUpdateNotifications by preferences.liveUpdateNotifications().collectAsState()
    val supportsLiveUpdates = remember { LiveUpdateNotificationHelper.supportsLiveUpdates() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var canPostLiveUpdates by remember(context, supportsLiveUpdates) {
        mutableStateOf(
            if (supportsLiveUpdates) LiveUpdateNotificationHelper.canPostLiveUpdates(context) else true,
        )
    }
    DisposableEffect(lifecycleOwner, context, supportsLiveUpdates) {
        if (!supportsLiveUpdates) {
            return@DisposableEffect onDispose { }
        }
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    canPostLiveUpdates = LiveUpdateNotificationHelper.canPostLiveUpdates(context)
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val supportsQsTilePinning = remember { QuickSettingsTileSync.canRequestAddTile() }

    val flowPrefs =
        remember { FlowSharedPreferences(PreferenceManager.getDefaultSharedPreferences(context)) }
    val showSeriesPref = remember { flowPrefs.getBoolean(Keys.showSeriesInShortcuts, true) }
    val showSeriesInShortcuts by showSeriesPref.collectAsState()
    val showSourcesPref = remember { flowPrefs.getBoolean(Keys.showSourcesInShortcuts, true) }
    val showSourcesInShortcuts by showSourcesPref.collectAsState()
    val openChapterPref = remember { flowPrefs.getBoolean(Keys.openChapterInShortcuts, true) }
    val openChapterInShortcuts by openChapterPref.collectAsState()

    val shouldAutoUpdate by
        preferences.getInt(Keys.shouldAutoUpdate, AppDownloadInstallJob.ONLY_ON_UNMETERED).collectAsState()
    val dateFormat by preferences.getStringPref(Keys.dateFormat, "").collectAsState()

    val startingTabOptions =
        listOf(
            0 to stringResource(R.string.last_used_library_recents),
            -1 to stringResource(R.string.library),
            -2 to stringResource(R.string.recents),
            -3 to stringResource(R.string.browse),
        )
    val normalizedStartingTab = if (startingTab in -3..-1) startingTab else 0
    val startingTabSummary =
        startingTabOptions.firstOrNull { it.first == normalizedStartingTab }?.second.orEmpty()

    val autoUpdateOptions =
        listOf(
            0 to stringResource(R.string.over_any_network),
            1 to stringResource(R.string.over_wifi_only),
            2 to stringResource(R.string.dont_auto_update),
        )

    val dateFormatEntryValues =
        listOf("", "MM/dd/yy", "dd/MM/yy", "yyyy-MM-dd", "dd MMM yyyy", "MMM dd, yyyy")
    val now = remember { Date() }
    val dateFormatOptions =
        remember(dateFormatEntryValues, now) {
            dateFormatEntryValues.map { value ->
                val displayName = value.ifEmpty { context.getString(R.string.system_default) }
                val formattedDate = preferences.dateFormat(value).format(now)
                value to "$displayName ($formattedDate)"
            }
        }
    val languageOptionPairs =
        remember(languageOptions) {
            languageOptions.entryValues.zip(languageOptions.entries)
        }
    val selectedLanguageValue =
        languageOptions.entryValues.getOrNull(languageOptions.selectedIndex).orEmpty()
    val selectedLanguageSummary =
        languageOptions.entries.getOrNull(languageOptions.selectedIndex).orEmpty()

    val listState = rememberLazyListState()
    val keyToIndex =
        remember(showAutoUpdate, supportsQsTilePinning) {
            buildMap {
                put(Keys.startingTab, 0)
                put(Keys.backToStart, 0)
                put("pref_manage_notifications", 0)
                put(Keys.liveUpdateNotifications, 0)
                put("category_app_shortcuts", 1)
                put(Keys.showSeriesInShortcuts, 1)
                put(Keys.showSourcesInShortcuts, 1)
                put(Keys.openChapterInShortcuts, 1)
                var nextIdx = 2
                if (supportsQsTilePinning) {
                    put("category_qs_tiles", nextIdx)
                    nextIdx++
                }
                if (showAutoUpdate) {
                    put("category_auto_updates", nextIdx)
                    put(Keys.shouldAutoUpdate, nextIdx)
                    nextIdx++
                }
                put("category_locale", nextIdx)
                put(Keys.dateFormat, nextIdx)
                put("language", nextIdx)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    put("language_requires_app_restart", nextIdx + 1)
                }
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
        item(key = "group_general_core") {
            SegmentedPreferenceGroup {
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.starting_screen),
                        summary = startingTabSummary,
                        onClick = { showStartingTabDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.startingTab,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.back_to_start),
                        summary = stringResource(R.string.pressing_back_to_start),
                        checked = backReturnsToStart,
                        onCheckedChange = { preferences.backReturnsToStart().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.backToStart,
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.pref_manage_notifications),
                        onClick = onManageNotificationsClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_manage_notifications",
                    )
                }
                if (supportsLiveUpdates) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.sys_live_update_notifications),
                            summary = stringResource(R.string.sys_live_update_notifications_summary),
                            checked = liveUpdateNotifications,
                            onCheckedChange = { preferences.liveUpdateNotifications().set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.liveUpdateNotifications,
                        )
                    }
                    if (liveUpdateNotifications && !canPostLiveUpdates) {
                        item { shapes ->
                            ClickPreferenceRow(
                                title = stringResource(R.string.sys_live_update_enable_in_settings),
                                summary = stringResource(R.string.sys_live_update_enable_in_settings_summary),
                                onClick = onOpenLiveUpdateSettingsClick,
                                showChevron = true,
                                shapes = shapes,
                            )
                        }
                    }
                }
            }
        }

        item(key = "group_app_shortcuts") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.app_shortcuts),
                headerHighlighted = highlightedKey == "category_app_shortcuts",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.show_recent_series),
                        summary = stringResource(R.string.includes_recently_read_updated_added),
                        checked = showSeriesInShortcuts,
                        onCheckedChange = { showSeriesPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.showSeriesInShortcuts,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.show_recent_sources),
                        checked = showSourcesInShortcuts,
                        onCheckedChange = { showSourcesPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.showSourcesInShortcuts,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.series_opens_new_chapters),
                        summary = stringResource(R.string.no_new_chapters_open_details),
                        checked = openChapterInShortcuts,
                        onCheckedChange = { openChapterPref.set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.openChapterInShortcuts,
                    )
                }
            }
        }

        if (supportsQsTilePinning) {
            item(key = "group_qs_tiles") {
                SegmentedPreferenceGroup(
                    title = stringResource(R.string.sys_qs_tiles_category),
                    headerHighlighted = highlightedKey == "category_qs_tiles",
                ) {
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.sys_qs_tile_incognito_label),
                            summary = stringResource(R.string.sys_qs_tile_add_summary),
                            onClick = onAddIncognitoTileClick,
                            showChevron = true,
                            shapes = shapes,
                        )
                    }
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.sys_qs_tile_update_label),
                            summary = stringResource(R.string.sys_qs_tile_add_summary),
                            onClick = onAddLibraryUpdateTileClick,
                            showChevron = true,
                            shapes = shapes,
                        )
                    }
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.sys_qs_tile_offline_label),
                            summary = stringResource(R.string.sys_qs_tile_add_summary),
                            onClick = onAddOfflineModeTileClick,
                            showChevron = true,
                            shapes = shapes,
                        )
                    }
                }
            }
        }

        if (showAutoUpdate) {
            item(key = "group_auto_updates") {
                SegmentedPreferenceGroup(
                    title = stringResource(R.string.auto_updates),
                    headerHighlighted = highlightedKey == "category_auto_updates",
                ) {
                    item { shapes ->
                        ConnectedTogglePreferenceRow(
                            title = stringResource(R.string.auto_update_app),
                            options = autoUpdateOptions,
                            selectedValue = shouldAutoUpdate.coerceIn(0, 2),
                            onSelect = { value ->
                                preferences
                                    .getInt(Keys.shouldAutoUpdate, AppDownloadInstallJob.ONLY_ON_UNMETERED)
                                    .set(value)
                            },
                            shapes = shapes,
                            highlighted = highlightedKey == Keys.shouldAutoUpdate,
                        )
                    }
                }
            }
        }

        item(key = "group_locale") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.locale),
                headerHighlighted = highlightedKey == "category_locale",
            ) {
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.date_format),
                        summary = dateFormatOptions.firstOrNull { it.first == dateFormat }?.second.orEmpty(),
                        onClick = { showDateFormatDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == Keys.dateFormat,
                    )
                }
                item { shapes ->
                    ListPreferenceRow(
                        title = languageTitle,
                        summary = selectedLanguageSummary,
                        onClick = { showLanguageDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == "language",
                    )
                }
            }
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            item(key = "language_requires_app_restart") {
                InfoBannerCard(text = stringResource(R.string.language_requires_app_restart))
            }
        }
    }

    if (showStartingTabDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.starting_screen),
            options = startingTabOptions,
            selectedValue = normalizedStartingTab,
            onDismiss = { showStartingTabDialog = false },
            onSelect = { value ->
                preferences.startingTab().set(value)
                showStartingTabDialog = false
            },
        )
    }
    if (showDateFormatDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.date_format),
            options = dateFormatOptions,
            selectedValue = dateFormat,
            onDismiss = { showDateFormatDialog = false },
            onSelect = { value ->
                preferences.getStringPref(Keys.dateFormat, "").set(value)
                showDateFormatDialog = false
            },
        )
    }
    if (showLanguageDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.language),
            options = languageOptionPairs,
            selectedValue = selectedLanguageValue,
            onDismiss = { showLanguageDialog = false },
            onSelect = { value ->
                onLanguageSelected(value)
                showLanguageDialog = false
            },
        )
    }
}
