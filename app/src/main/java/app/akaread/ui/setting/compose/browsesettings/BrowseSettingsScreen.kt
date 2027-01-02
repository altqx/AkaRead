package app.akaread.ui.setting.compose.browsesettings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.notification.Notifications
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.updater.AppDownloadInstallJob
import app.akaread.extension.ExtensionManager
import app.akaread.extension.ExtensionUpdateJob
import app.akaread.extension.model.ContentRating
import app.akaread.extension.model.ContentWarning
import app.akaread.extension.util.ExtensionInstaller
import app.akaread.source.selfhosted.SelfHostedQrParser
import app.akaread.source.selfhosted.SelfHostedServerConfig
import app.akaread.source.selfhosted.SelfHostedServerType
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.ConfirmDestructiveDialog
import app.akaread.ui.setting.compose.ConnectedTogglePreferenceRow
import app.akaread.ui.setting.compose.InfoBannerCard
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.SegmentedPreferenceGroup
import app.akaread.ui.setting.compose.SettingsAlertDialog
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.compose.downloads.IntListDialog
import app.akaread.ui.setting.compose.downloads.MultiSelectDialog
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect
import java.util.UUID

@Composable
fun BrowseSettingsScreen(
    preferences: PreferencesHelper,
    notifyExtUpdatedRefreshKey: Int,
    selfHostedServers: List<SelfHostedServerConfig>,
    onUpsertSelfHostedServer: (SelfHostedServerConfig) -> Unit,
    onRemoveSelfHostedServer: (SelfHostedServerConfig) -> Unit,
    onExtensionReposClick: () -> Unit,
    onSourceMigrationClick: () -> Unit,
    onNotifyExtUpdatedClick: () -> Unit,
    onClearSearchHistoryClick: () -> Unit,
    onMatchPinnedSourcesClick: () -> Unit,
    onMatchEnabledSourcesClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current

    val hideInLibraryItems by preferences.hideInLibraryItems().collectAsState()
    val showDuplicateInLibraryItems by preferences.showDuplicateInLibraryItems().collectAsState()
    val expandSourceMangaDescription by preferences.expandSourceMangaDescription().collectAsState()
    val showChapterDiscussions by preferences.showChapterDiscussions().collectAsState()
    val automaticExtUpdates by preferences.automaticExtUpdates().collectAsState()
    val extensionRepos by preferences.extensionRepos().collectAsState()
    val canAutoInstallUpdates = remember { ExtensionManager.canAutoInstallUpdates() }
    val autoUpdateExtensions by
        preferences.getInt(PreferenceKeys.autoUpdateExtensions, AppDownloadInstallJob.ONLY_ON_UNMETERED).collectAsState()
    val extensionInstaller by preferences.extensionInstaller().collectAsState()
    val onlySearchPinned by preferences.onlySearchPinned().collectAsState()
    val fetchMangaChapters by preferences.fetchMangaChapters().collectAsState()
    val showBrowseSearchHistory by preferences.showBrowseSearchHistory().collectAsState()
    val browseSearchHistory by preferences.browseSearchHistory().collectAsState()
    val skipPreMigrationIncluded =
        remember {
            preferences.skipPreMigration().get() || preferences.migrationSources().isSet()
        }
    val skipPreMigration by preferences.skipPreMigration().collectAsState()
    remember { preferences.migrateContentRatingPreferences() }
    val maxContentRating by preferences.maxContentRating().collectAsState()
    val enabledContentWarningNames by preferences.enabledContentWarnings().collectAsState()
    val enabledContentWarnings =
        remember(enabledContentWarningNames) { ContentWarning.fromNames(enabledContentWarningNames) }
    val applyContentWarningsToInstalled by preferences.applyContentWarningsToInstalled().collectAsState()

    var notifyExtUpdatedChecked by remember {
        mutableStateOf(Notifications.isNotificationChannelEnabled(context, Notifications.CHANNEL_EXT_UPDATED))
    }
    LaunchedEffect(notifyExtUpdatedRefreshKey) {
        notifyExtUpdatedChecked = Notifications.isNotificationChannelEnabled(context, Notifications.CHANNEL_EXT_UPDATED)
    }

    val autoUpdateValues = (0..2).toList()
    val autoUpdateEntries =
        listOf(
            stringResource(R.string.over_any_network),
            stringResource(R.string.over_wifi_only),
            stringResource(R.string.dont_auto_update),
        )
    val searchScopeOptions =
        listOf(
            false to stringResource(R.string.all_enabled),
            true to stringResource(R.string.pinned_only),
        )

    var showAutoUpdateDialog by remember { mutableStateOf(false) }
    var showMaxContentRatingDialog by remember { mutableStateOf(false) }
    var showContentWarningsDialog by remember { mutableStateOf(false) }
    var showQrImportDialog by remember { mutableStateOf(false) }
    var showServerEditorDialog by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<SelfHostedServerConfig?>(null) }
    var serverPendingDelete by remember { mutableStateOf<SelfHostedServerConfig?>(null) }
    val contentWarningSummary =
        ContentWarning.entries
            .filter { it in enabledContentWarnings }
            .map { stringResource(it.titleRes()) }
            .joinToString()
            .ifBlank { stringResource(R.string.none) }

    val showExtUpdateInfo =
        canAutoInstallUpdates && automaticExtUpdates && extensionInstaller != ExtensionInstaller.SHIZUKU

    val listState = rememberLazyListState()
    val keyToIndex =
        remember(showExtUpdateInfo) {
            buildMap {
                put("browse_hide_in_library_items", 0)
                put("browse_show_duplicate_in_library_items", 0)
                put(PreferenceKeys.expandSourceMangaDescription, 0)
                put("category_discussions", 1)
                put(PreferenceKeys.showChapterDiscussions, 1)
                put("category_extensions", 2)
                put(PreferenceKeys.automaticExtUpdates, 2)
                put("pref_edit_extension_repos", 2)
                put(PreferenceKeys.autoUpdateExtensions, 2)
                put("notify_ext_updated", 2)
                var nextIdx = 3
                if (showExtUpdateInfo) {
                    put("some_extensions_may_not_update", nextIdx++)
                }
                put("category_self_hosted", nextIdx)
                put("pref_add_self_hosted_server", nextIdx)
                put("pref_import_self_hosted_qr", nextIdx++)
                put("category_label_global_search", nextIdx)
                put(PreferenceKeys.onlySearchPinned, nextIdx)
                put(PreferenceKeys.fetchMangaChapters, nextIdx++)
                put("category_search_history", nextIdx)
                put(PreferenceKeys.showBrowseSearchHistory, nextIdx)
                put("pref_clear_search_history", nextIdx++)
                put("category_migration", nextIdx)
                put("source_migration", nextIdx)
                put(PreferenceKeys.skipPreMigration, nextIdx)
                put("match_pinned_sources", nextIdx)
                put("match_enabled_sources", nextIdx++)
                put("you_can_migrate_in_library", nextIdx++)
                put("category_nsfw_sources", nextIdx)
                put(PreferenceKeys.maxContentRating, nextIdx)
                put(PreferenceKeys.enabledContentWarnings, nextIdx)
                put(PreferenceKeys.applyContentWarningsToInstalled, nextIdx++)
                put("does_not_prevent_unofficial_nsfw", nextIdx)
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
        item(key = "group_browse_core") {
            SegmentedPreferenceGroup {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.hide_in_library_items),
                        checked = hideInLibraryItems,
                        onCheckedChange = { preferences.hideInLibraryItems().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == "browse_hide_in_library_items",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.show_duplicate_in_library_items),
                        summary = stringResource(R.string.show_duplicate_in_library_items_summary),
                        checked = showDuplicateInLibraryItems,
                        onCheckedChange = { preferences.showDuplicateInLibraryItems().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == "browse_show_duplicate_in_library_items",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.expand_source_manga_description),
                        summary = stringResource(R.string.expand_source_manga_description_summary),
                        checked = expandSourceMangaDescription,
                        onCheckedChange = { preferences.expandSourceMangaDescription().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.expandSourceMangaDescription,
                    )
                }
            }
        }

        item(key = "group_discussions") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.category_discussions),
                headerHighlighted = highlightedKey == "category_discussions",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_show_chapter_discussions),
                        summary = stringResource(R.string.pref_show_chapter_discussions_summary),
                        checked = showChapterDiscussions,
                        onCheckedChange = { preferences.showChapterDiscussions().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.showChapterDiscussions,
                    )
                }
            }
        }

        item(key = "group_extensions") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.extensions),
                headerHighlighted = highlightedKey == "category_extensions",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.check_for_extension_updates),
                        checked = automaticExtUpdates,
                        onCheckedChange = { value ->
                            preferences.automaticExtUpdates().set(value)
                            ExtensionUpdateJob.setupTask(context, value)
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.automaticExtUpdates,
                    )
                }
                item { shapes ->
                    val repoCount = extensionRepos.count()
                    ClickPreferenceRow(
                        title = stringResource(R.string.extension_repos),
                        summary = if (repoCount > 0) pluralStringResource(R.plurals.num_repos, repoCount, repoCount) else null,
                        onClick = onExtensionReposClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_edit_extension_repos",
                    )
                }
                if (canAutoInstallUpdates && automaticExtUpdates) {
                    item { shapes ->
                        ListPreferenceRow(
                            title = stringResource(R.string.auto_update_extensions),
                            summary = autoUpdateEntries.getOrNull(autoUpdateValues.indexOf(autoUpdateExtensions)).orEmpty(),
                            onClick = { showAutoUpdateDialog = true },
                            shapes = shapes,
                            highlighted = highlightedKey == PreferenceKeys.autoUpdateExtensions,
                        )
                    }
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.notify_extension_updated),
                            checked = notifyExtUpdatedChecked,
                            onCheckedChange = { onNotifyExtUpdatedClick() },
                            shapes = shapes,
                            highlighted = highlightedKey == "notify_ext_updated",
                        )
                    }
                }
            }
        }

        if (showExtUpdateInfo) {
            item(key = "some_extensions_may_not_update") {
                InfoBannerCard(text = stringResource(R.string.some_extensions_may_not_update))
            }
        }

        item(key = "group_self_hosted") {
            SegmentedPreferenceGroup(
                title = "Self-hosted servers",
                headerHighlighted = highlightedKey == "category_self_hosted",
            ) {
                item { shapes ->
                    ClickPreferenceRow(
                        title = "Add self-hosted server",
                        summary = "Komga, Kavita, Suwayomi, OPDS, WebDAV",
                        onClick = {
                            editingServer = null
                            showServerEditorDialog = true
                        },
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_add_self_hosted_server",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = "Import from QR / setup URI",
                        summary = "Paste akaread:// URI, JSON payload, or Kavita OPDS URL",
                        onClick = { showQrImportDialog = true },
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_import_self_hosted_qr",
                    )
                }
                selfHostedServers.forEach { server ->
                    item { shapes ->
                        val statusSuffix = if (server.enabled) "" else " (Disabled)"
                        ClickPreferenceRow(
                            title = server.name,
                            summary = "${server.type.displayLabel()} • ${server.normalizedBaseUrl()}$statusSuffix",
                            onClick = {
                                editingServer = server
                                showServerEditorDialog = true
                            },
                            shapes = shapes,
                            trailingContent = {
                                IconButton(onClick = { serverPendingDelete = server }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete ${server.name}",
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }

        item(key = "group_global_search") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.label_global_search),
                headerHighlighted = highlightedKey == "category_label_global_search",
            ) {
                item { shapes ->
                    ConnectedTogglePreferenceRow(
                        title = stringResource(R.string.sources_to_search),
                        options = searchScopeOptions,
                        selectedValue = onlySearchPinned,
                        onSelect = { preferences.onlySearchPinned().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.onlySearchPinned,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.fetch_manga_chapters),
                        summary = stringResource(R.string.fetch_manga_chapters_summary),
                        checked = fetchMangaChapters,
                        onCheckedChange = { preferences.fetchMangaChapters().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.fetchMangaChapters,
                    )
                }
            }
        }

        item(key = "group_search_history") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.search_history),
                headerHighlighted = highlightedKey == "category_search_history",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.show_recent_searches),
                        checked = showBrowseSearchHistory,
                        onCheckedChange = { preferences.showBrowseSearchHistory().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.showBrowseSearchHistory,
                    )
                }
                if (browseSearchHistory.isNotEmpty()) {
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.clear_history),
                            onClick = onClearSearchHistoryClick,
                            destructive = true,
                            shapes = shapes,
                            highlighted = highlightedKey == "pref_clear_search_history",
                        )
                    }
                }
            }
        }

        item(key = "group_migration") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.migration),
                headerHighlighted = highlightedKey == "category_migration",
            ) {
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.source_migration),
                        onClick = onSourceMigrationClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "source_migration",
                    )
                }
                if (skipPreMigrationIncluded) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.skip_pre_migration),
                            summary = stringResource(R.string.use_last_saved_migration_preferences),
                            checked = skipPreMigration,
                            onCheckedChange = { preferences.skipPreMigration().set(it) },
                            shapes = shapes,
                            highlighted = highlightedKey == PreferenceKeys.skipPreMigration,
                        )
                    }
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.match_pinned_sources),
                        summary = stringResource(R.string.only_enable_pinned_for_migration),
                        onClick = onMatchPinnedSourcesClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "match_pinned_sources",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.match_enabled_sources),
                        summary = stringResource(R.string.only_enable_enabled_for_migration),
                        onClick = onMatchEnabledSourcesClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "match_enabled_sources",
                    )
                }
            }
        }

        item(key = "you_can_migrate_in_library") {
            InfoBannerCard(text = stringResource(R.string.you_can_migrate_in_library))
        }

        item(key = "group_content_ratings") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.pref_content_ratings),
                headerHighlighted = highlightedKey == "category_nsfw_sources",
            ) {
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.pref_max_content_rating),
                        summary = stringResource(maxContentRating.titleRes()),
                        onClick = { showMaxContentRatingDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.maxContentRating,
                    )
                }
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.pref_allowed_content_warnings),
                        summary = contentWarningSummary,
                        onClick = { showContentWarningsDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.enabledContentWarnings,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_apply_content_warnings_to_installed),
                        summary = stringResource(R.string.pref_apply_content_warnings_to_installed_summary),
                        checked = applyContentWarningsToInstalled,
                        onCheckedChange = { preferences.applyContentWarningsToInstalled().set(it) },
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.applyContentWarningsToInstalled,
                    )
                }
            }
        }

        item(key = "does_not_prevent_unofficial_nsfw") {
            InfoBannerCard(text = stringResource(R.string.content_warnings_info))
        }
    }

    if (showAutoUpdateDialog) {
        IntListDialog(
            title = stringResource(R.string.auto_update_extensions),
            entries = autoUpdateEntries,
            entryValues = autoUpdateValues,
            selectedValue = autoUpdateExtensions,
            onSelect = { preferences.getInt(PreferenceKeys.autoUpdateExtensions, AppDownloadInstallJob.ONLY_ON_UNMETERED).set(it) },
            onDismiss = { showAutoUpdateDialog = false },
        )
    }
    if (showMaxContentRatingDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.pref_max_content_rating),
            options = ContentRating.entries.map { it to stringResource(it.titleRes()) },
            selectedValue = maxContentRating,
            onDismiss = { showMaxContentRatingDialog = false },
            onSelect = { rating ->
                preferences.maxContentRating().set(rating)
                preferences.syncLegacyShowNsfwSource()
                showMaxContentRatingDialog = false
            },
        )
    }
    if (showContentWarningsDialog) {
        MultiSelectDialog(
            title = stringResource(R.string.pref_allowed_content_warnings),
            entries = ContentWarning.entries.map { stringResource(it.titleRes()) },
            entryValues = ContentWarning.entries.map { it.name },
            selectedValues = enabledContentWarningNames,
            onConfirm = { selected ->
                preferences.enabledContentWarnings().set(selected)
                preferences.syncLegacyShowNsfwSource()
            },
            onDismiss = { showContentWarningsDialog = false },
        )
    }
    if (showQrImportDialog) {
        SelfHostedQrImportDialog(
            onImport = { config ->
                onUpsertSelfHostedServer(config)
                showQrImportDialog = false
            },
            onDismiss = { showQrImportDialog = false },
        )
    }
    if (showServerEditorDialog) {
        SelfHostedServerEditorDialog(
            initial = editingServer,
            onSave = { config ->
                onUpsertSelfHostedServer(config)
                showServerEditorDialog = false
                editingServer = null
            },
            onDismiss = {
                showServerEditorDialog = false
                editingServer = null
            },
        )
    }
    serverPendingDelete?.let { server ->
        ConfirmDestructiveDialog(
            title = "Remove server?",
            message = "Remove ${server.name} (${server.normalizedBaseUrl()}) from browse sources?",
            confirmLabel = "Remove",
            onConfirm = {
                onRemoveSelfHostedServer(server)
                serverPendingDelete = null
            },
            onDismiss = { serverPendingDelete = null },
        )
    }
}

@Composable
private fun SelfHostedQrImportDialog(
    onImport: (SelfHostedServerConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    var payload by remember { mutableStateOf("") }
    val parsed = remember(payload) { SelfHostedQrParser.parse(payload) }

    SettingsAlertDialog(
        title = "Import from QR / setup URI",
        onDismiss = onDismiss,
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Paste an akaread:// setup URI, JSON configuration, or Kavita OPDS URL.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = payload,
                    onValueChange = { payload = it },
                    label = { Text("Setup URI or JSON") },
                    minLines = 3,
                    maxLines = 6,
                    isError = payload.isNotBlank() && parsed == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (parsed != null) {
                    Text(
                        text = "${parsed.type.displayLabel()} • ${parsed.name} (${parsed.normalizedBaseUrl()})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else if (payload.isNotBlank()) {
                    Text(
                        text = "Unrecognized server URI or JSON payload.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { parsed?.let(onImport) },
                enabled = parsed != null,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Import")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun SelfHostedServerEditorDialog(
    initial: SelfHostedServerConfig?,
    onSave: (SelfHostedServerConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedType by remember(initial) { mutableStateOf(initial?.type ?: SelfHostedServerType.KOMGA) }
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var baseUrl by remember(initial) { mutableStateOf(initial?.baseUrl.orEmpty()) }
    var username by remember(initial) { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember(initial) { mutableStateOf(initial?.password.orEmpty()) }
    var authToken by remember(initial) { mutableStateOf(initial?.authToken.orEmpty()) }
    var enabled by remember(initial) { mutableStateOf(initial?.enabled ?: true) }

    val trimmedUrl = baseUrl.trim()
    val urlValid =
        trimmedUrl.startsWith("http://", ignoreCase = true) ||
            trimmedUrl.startsWith("https://", ignoreCase = true)

    SettingsAlertDialog(
        title = if (initial == null) "Add self-hosted server" else "Edit self-hosted server",
        onDismiss = onDismiss,
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SelfHostedServerType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type },
                            label = { Text(type.displayLabel()) },
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display name") },
                    placeholder = { Text(selectedType.displayLabel()) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Server URL") },
                    placeholder = { Text("https://server.example.com") },
                    singleLine = true,
                    isError = baseUrl.isNotBlank() && !urlValid,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = authToken,
                    onValueChange = { authToken = it },
                    label = { Text("API key / auth token (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Enabled",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val resolvedName = name.trim().ifEmpty { selectedType.displayLabel() }
                    val config =
                        SelfHostedServerConfig(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            type = selectedType,
                            name = resolvedName,
                            baseUrl = trimmedUrl.trimEnd('/'),
                            username = username.trim(),
                            password = password,
                            authToken = authToken.trim(),
                            cfAccessClientId = initial?.cfAccessClientId.orEmpty(),
                            cfAccessClientSecret = initial?.cfAccessClientSecret.orEmpty(),
                            baseUrlRemaps = initial?.baseUrlRemaps.orEmpty(),
                            enabled = enabled,
                            lang = initial?.lang ?: "all",
                        )
                    onSave(config)
                },
                enabled = urlValid,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

private fun SelfHostedServerType.displayLabel(): String =
    when (this) {
        SelfHostedServerType.KOMGA -> "Komga"
        SelfHostedServerType.KAVITA -> "Kavita"
        SelfHostedServerType.SUWAYOMI -> "Suwayomi"
        SelfHostedServerType.OPDS -> "OPDS"
        SelfHostedServerType.WEBDAV -> "WebDAV"
    }

private fun ContentRating.titleRes(): Int =
    when (this) {
        ContentRating.Everyone -> R.string.content_rating_everyone
        ContentRating.Teen -> R.string.content_rating_teen
        ContentRating.Mature -> R.string.content_rating_mature
        ContentRating.Adults -> R.string.content_rating_adults
    }

private fun ContentWarning.titleRes(): Int =
    when (this) {
        ContentWarning.SAFE -> R.string.ext_content_warning_safe
        ContentWarning.MIXED -> R.string.ext_content_warning_mixed
        ContentWarning.NSFW -> R.string.ext_content_warning_nsfw
    }
