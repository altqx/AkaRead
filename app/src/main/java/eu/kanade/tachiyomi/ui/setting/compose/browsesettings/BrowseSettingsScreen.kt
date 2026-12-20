package eu.kanade.tachiyomi.ui.setting.compose.browsesettings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.data.preference.PreferenceKeys
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.updater.AppDownloadInstallJob
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.ExtensionUpdateJob
import eu.kanade.tachiyomi.extension.model.ContentRating
import eu.kanade.tachiyomi.extension.model.ContentWarning
import eu.kanade.tachiyomi.extension.util.ExtensionInstaller
import eu.kanade.tachiyomi.ui.setting.compose.CategoryHeader
import eu.kanade.tachiyomi.ui.setting.compose.ClickPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.ListPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.SingleChoiceDialog
import eu.kanade.tachiyomi.ui.setting.compose.SwitchPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.collectAsState
import eu.kanade.tachiyomi.ui.setting.compose.downloads.IntListDialog
import eu.kanade.tachiyomi.ui.setting.compose.downloads.MultiSelectDialog
import eu.kanade.tachiyomi.ui.setting.compose.rememberScrollToKeyEffect

@Composable
fun BrowseSettingsScreen(
    preferences: PreferencesHelper,
    notifyExtUpdatedRefreshKey: Int,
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

    var showAutoUpdateDialog by remember { mutableStateOf(false) }
    var showMaxContentRatingDialog by remember { mutableStateOf(false) }
    var showContentWarningsDialog by remember { mutableStateOf(false) }
    val contentWarningSummary =
        ContentWarning.entries
            .filter { it in enabledContentWarnings }
            .map { stringResource(it.titleRes()) }
            .joinToString()
            .ifBlank { stringResource(R.string.none) }

    val listState = rememberLazyListState()
    val keyToIndex =
        remember(canAutoInstallUpdates, automaticExtUpdates, extensionInstaller, browseSearchHistory, skipPreMigrationIncluded) {
            buildMap {
                var index = 0
                put("browse_hide_in_library_items", index++)
                put("browse_show_duplicate_in_library_items", index++)
                put(PreferenceKeys.expandSourceMangaDescription, index++)
                put("category_extensions", index++)
                put(PreferenceKeys.automaticExtUpdates, index++)
                put("pref_edit_extension_repos", index++)
                if (canAutoInstallUpdates && automaticExtUpdates) {
                    put(PreferenceKeys.autoUpdateExtensions, index++)
                    if (extensionInstaller != ExtensionInstaller.SHIZUKU) {
                        put("some_extensions_may_not_update", index++)
                    }
                    put("notify_ext_updated", index++)
                }
                put("category_label_global_search", index++)
                put(PreferenceKeys.onlySearchPinned, index++)
                put(PreferenceKeys.fetchMangaChapters, index++)
                put("category_search_history", index++)
                put(PreferenceKeys.showBrowseSearchHistory, index++)
                if (browseSearchHistory.isNotEmpty()) {
                    put("pref_clear_search_history", index++)
                }
                put("category_migration", index++)
                put("source_migration", index++)
                if (skipPreMigrationIncluded) {
                    put(PreferenceKeys.skipPreMigration, index++)
                }
                put("match_pinned_sources", index++)
                put("match_enabled_sources", index++)
                put("you_can_migrate_in_library", index++)
                put("category_nsfw_sources", index++)
                put(PreferenceKeys.maxContentRating, index++)
                put(PreferenceKeys.enabledContentWarnings, index++)
                put(PreferenceKeys.applyContentWarningsToInstalled, index++)
                put("does_not_prevent_unofficial_nsfw", index++)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val highlightedBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "browse_hide_in_library_items") {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == "browse_hide_in_library_items") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.hide_in_library_items),
                checked = hideInLibraryItems,
                onCheckedChange = { preferences.hideInLibraryItems().set(it) },
            )
        }
        item(key = "browse_show_duplicate_in_library_items") {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey ==
                        "browse_show_duplicate_in_library_items"
                    ) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.show_duplicate_in_library_items),
                summary = stringResource(R.string.show_duplicate_in_library_items_summary),
                checked = showDuplicateInLibraryItems,
                onCheckedChange = { preferences.showDuplicateInLibraryItems().set(it) },
            )
        }
        item(key = PreferenceKeys.expandSourceMangaDescription) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey ==
                        PreferenceKeys.expandSourceMangaDescription
                    ) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.expand_source_manga_description),
                summary = stringResource(R.string.expand_source_manga_description_summary),
                checked = expandSourceMangaDescription,
                onCheckedChange = { preferences.expandSourceMangaDescription().set(it) },
            )
        }

        item(key = "category_extensions") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_extensions") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.extensions),
            )
        }
        item(key = PreferenceKeys.automaticExtUpdates) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey ==
                        PreferenceKeys.automaticExtUpdates
                    ) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.check_for_extension_updates),
                checked = automaticExtUpdates,
                onCheckedChange = { value ->
                    preferences.automaticExtUpdates().set(value)
                    ExtensionUpdateJob.setupTask(context, value)
                },
            )
        }
        item(key = "pref_edit_extension_repos") {
            val repoCount = extensionRepos.count()
            ClickPreferenceRow(
                modifier = if (highlightedKey == "pref_edit_extension_repos") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.extension_repos),
                summary = if (repoCount > 0) pluralStringResource(R.plurals.num_repos, repoCount, repoCount) else null,
                onClick = onExtensionReposClick,
            )
        }
        if (canAutoInstallUpdates && automaticExtUpdates) {
            item(key = PreferenceKeys.autoUpdateExtensions) {
                ListPreferenceRow(
                    modifier =
                        if (highlightedKey ==
                            PreferenceKeys.autoUpdateExtensions
                        ) {
                            Modifier.background(highlightedBackground)
                        } else {
                            Modifier
                        },
                    title = stringResource(R.string.auto_update_extensions),
                    summary = autoUpdateEntries.getOrNull(autoUpdateValues.indexOf(autoUpdateExtensions)) ?: "",
                    onClick = { showAutoUpdateDialog = true },
                )
            }
            if (extensionInstaller != ExtensionInstaller.SHIZUKU) {
                item(key = "some_extensions_may_not_update") {
                    InfoPreferenceRow(
                        modifier =
                            if (highlightedKey ==
                                "some_extensions_may_not_update"
                            ) {
                                Modifier.background(highlightedBackground)
                            } else {
                                Modifier
                            },
                        text = stringResource(R.string.some_extensions_may_not_update),
                    )
                }
            }
            item(key = "notify_ext_updated") {
                NotifyExtUpdatedRow(
                    modifier = if (highlightedKey == "notify_ext_updated") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.notify_extension_updated),
                    checked = notifyExtUpdatedChecked,
                    onClick = onNotifyExtUpdatedClick,
                )
            }
        }

        item(key = "category_label_global_search") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_label_global_search") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.label_global_search),
            )
        }
        item(key = PreferenceKeys.onlySearchPinned) {
            TwoButtonPreferenceRow(
                modifier = if (highlightedKey == PreferenceKeys.onlySearchPinned) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.sources_to_search),
                startText = stringResource(R.string.all_enabled),
                endText = stringResource(R.string.pinned_only),
                value = onlySearchPinned,
                onValueChange = { preferences.onlySearchPinned().set(it) },
            )
        }
        item(key = PreferenceKeys.fetchMangaChapters) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey ==
                        PreferenceKeys.fetchMangaChapters
                    ) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.fetch_manga_chapters),
                summary = stringResource(R.string.fetch_manga_chapters_summary),
                checked = fetchMangaChapters,
                onCheckedChange = { preferences.fetchMangaChapters().set(it) },
            )
        }

        item(key = "category_search_history") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_search_history") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.search_history),
            )
        }
        item(key = PreferenceKeys.showBrowseSearchHistory) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey ==
                        PreferenceKeys.showBrowseSearchHistory
                    ) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.show_recent_searches),
                checked = showBrowseSearchHistory,
                onCheckedChange = { preferences.showBrowseSearchHistory().set(it) },
            )
        }
        if (browseSearchHistory.isNotEmpty()) {
            item(key = "pref_clear_search_history") {
                ClickPreferenceRow(
                    modifier = if (highlightedKey == "pref_clear_search_history") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.clear_history),
                    onClick = onClearSearchHistoryClick,
                )
            }
        }

        item(key = "category_migration") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_migration") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.migration),
            )
        }
        item(key = "source_migration") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "source_migration") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.source_migration),
                onClick = onSourceMigrationClick,
            )
        }
        if (skipPreMigrationIncluded) {
            item(key = PreferenceKeys.skipPreMigration) {
                SwitchPreferenceRow(
                    modifier =
                        if (highlightedKey ==
                            PreferenceKeys.skipPreMigration
                        ) {
                            Modifier.background(highlightedBackground)
                        } else {
                            Modifier
                        },
                    title = stringResource(R.string.skip_pre_migration),
                    summary = stringResource(R.string.use_last_saved_migration_preferences),
                    checked = skipPreMigration,
                    onCheckedChange = { preferences.skipPreMigration().set(it) },
                )
            }
        }
        item(key = "match_pinned_sources") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "match_pinned_sources") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.match_pinned_sources),
                summary = stringResource(R.string.only_enable_pinned_for_migration),
                onClick = onMatchPinnedSourcesClick,
            )
        }
        item(key = "match_enabled_sources") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "match_enabled_sources") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.match_enabled_sources),
                summary = stringResource(R.string.only_enable_enabled_for_migration),
                onClick = onMatchEnabledSourcesClick,
            )
        }
        item(key = "you_can_migrate_in_library") {
            InfoPreferenceRow(
                modifier = if (highlightedKey == "you_can_migrate_in_library") Modifier.background(highlightedBackground) else Modifier,
                text = stringResource(R.string.you_can_migrate_in_library),
            )
        }

        item(key = "category_nsfw_sources") {
            CategoryHeader(
                modifier = if (highlightedKey == "category_nsfw_sources") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.pref_content_ratings),
            )
        }
        item(key = PreferenceKeys.maxContentRating) {
            ListPreferenceRow(
                modifier = if (highlightedKey == PreferenceKeys.maxContentRating) Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.pref_max_content_rating),
                summary = stringResource(maxContentRating.titleRes()),
                onClick = { showMaxContentRatingDialog = true },
            )
        }
        item(key = PreferenceKeys.enabledContentWarnings) {
            ListPreferenceRow(
                modifier =
                    if (highlightedKey == PreferenceKeys.enabledContentWarnings) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.pref_allowed_content_warnings),
                summary = contentWarningSummary,
                onClick = { showContentWarningsDialog = true },
            )
        }
        item(key = PreferenceKeys.applyContentWarningsToInstalled) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey == PreferenceKeys.applyContentWarningsToInstalled) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.pref_apply_content_warnings_to_installed),
                summary = stringResource(R.string.pref_apply_content_warnings_to_installed_summary),
                checked = applyContentWarningsToInstalled,
                onCheckedChange = { preferences.applyContentWarningsToInstalled().set(it) },
            )
        }
        item(key = "does_not_prevent_unofficial_nsfw") {
            InfoPreferenceRow(
                modifier =
                    if (highlightedKey ==
                        "does_not_prevent_unofficial_nsfw"
                    ) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                text = stringResource(R.string.content_warnings_info),
            )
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

@Composable
private fun NotifyExtUpdatedRow(
    title: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Switch(
            checked = checked,
            onCheckedChange = { onClick() },
        )
    }
}

@Composable
private fun TwoButtonPreferenceRow(
    title: String,
    startText: String,
    endText: String,
    value: Boolean,
    onValueChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!value) {
                Button(
                    onClick = { onValueChange(false) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(startText, maxLines = 1)
                }
            } else {
                OutlinedButton(
                    onClick = { onValueChange(false) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(startText, maxLines = 1)
                }
            }
            if (value) {
                Button(
                    onClick = { onValueChange(true) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(endText, maxLines = 1)
                }
            } else {
                OutlinedButton(
                    onClick = { onValueChange(true) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(endText, maxLines = 1)
                }
            }
        }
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
