package app.akaread.ui.setting

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.preference.PreferenceScreen
import app.akaread.BuildConfig
import app.akaread.R
import app.akaread.data.notification.Notifications
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.preference.asImmediateFlowIn
import app.akaread.data.updater.AppDownloadInstallJob
import app.akaread.di.fromAppGraph
import app.akaread.extension.ExtensionManager
import app.akaread.extension.ExtensionUpdateJob
import app.akaread.extension.model.ContentRating
import app.akaread.extension.model.ContentWarning
import app.akaread.extension.util.ExtensionInstaller
import app.akaread.source.SourceManager
import app.akaread.ui.main.MainActivity
import app.akaread.ui.migration.MigrationController
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.browsesettings.BrowseSettingsScreen
import app.akaread.ui.source.browse.repos.RepoController
import app.akaread.ui.source.searchhistory.clearSearchHistory
import app.akaread.util.system.toast
import app.akaread.util.view.snack
import app.akaread.util.view.withFadeTransaction

class SettingsBrowseController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.browse

    val sourceManager: SourceManager by fromAppGraph { it.sourceManager }

    private var notifyExtUpdatedRefreshKey by mutableIntStateOf(0)

    @Composable
    override fun ComposeContent() {
        BrowseSettingsScreen(
            preferences = preferences,
            notifyExtUpdatedRefreshKey = notifyExtUpdatedRefreshKey,
            onExtensionReposClick = { hostRouter.pushController(RepoController().withFadeTransaction()) },
            onSourceMigrationClick = { hostRouter.pushController(MigrationController().withFadeTransaction()) },
            onNotifyExtUpdatedClick = ::openExtUpdatedNotificationSettings,
            onClearSearchHistoryClick = ::clearSearchHistoryWithUndo,
            onMatchPinnedSourcesClick = ::matchPinnedSources,
            onMatchEnabledSourcesClick = ::matchEnabledSources,
            contentPadding = contentPaddingValues(),
        )
    }

    private fun openExtUpdatedNotificationSettings() {
        val intent =
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, BuildConfig.APPLICATION_ID)
                putExtra(
                    Settings.EXTRA_CHANNEL_ID,
                    Notifications.CHANNEL_EXT_UPDATED,
                )
            }
        runCatching { startActivity(intent) }.onFailure {
            activity?.toast(it.message ?: (activity ?: applicationContext)?.getString(R.string.unknown_error))
        }
    }

    private fun clearSearchHistoryWithUndo() {
        val oldHistory = preferences.browseSearchHistory().get()
        preferences.clearSearchHistory()
        (activity as? MainActivity)?.setUndoSnackBar(
            view?.snack(R.string.search_history_cleared) {
                setAction(R.string.undo) {
                    preferences.browseSearchHistory().set(oldHistory)
                }
            },
        )
    }

    private fun matchPinnedSources() {
        val ogSources = preferences.migrationSources().get()
        val pinnedSources =
            preferences.pinnedCatalogues().get().joinToString("/")
        preferences.migrationSources().set(pinnedSources)
        (activity as? MainActivity)?.setUndoSnackBar(
            view?.snack(
                R.string.migration_sources_changed,
            ) {
                setAction(R.string.undo) {
                    preferences.migrationSources().set(ogSources)
                }
            },
        )
    }

    private fun matchEnabledSources() {
        val ogSources = preferences.migrationSources().get()
        val languages = preferences.enabledLanguages().get()
        val hiddenCatalogues = preferences.hiddenSources().get()
        val enabledSources =
            sourceManager
                .getCatalogueSources()
                .filter { it.lang in languages }
                .filterNot { it.id.toString() in hiddenCatalogues }
                .sortedBy { "(${it.lang}) ${it.name}" }
                .joinToString("/") { it.id.toString() }
        preferences.migrationSources().set(enabledSources)
        (activity as? MainActivity)?.setUndoSnackBar(
            view?.snack(
                R.string.migration_sources_changed,
            ) {
                setAction(R.string.undo) {
                    preferences.migrationSources().set(ogSources)
                }
            },
        )
    }

    // Settings search indexes via setupPreferenceScreen; the Compose UI path never calls it.
    override fun setupPreferenceScreen(screen: PreferenceScreen) =
        screen.apply {
            titleRes = R.string.browse

            preferenceCategory {
                switchPreference {
                    bindTo(preferences.hideInLibraryItems())
                    titleRes = R.string.hide_in_library_items
                }
                switchPreference {
                    bindTo(preferences.showDuplicateInLibraryItems())
                    titleRes = R.string.show_duplicate_in_library_items
                    summaryRes = R.string.show_duplicate_in_library_items_summary
                }
                switchPreference {
                    bindTo(preferences.expandSourceMangaDescription())
                    titleRes = R.string.expand_source_manga_description
                    summaryRes = R.string.expand_source_manga_description_summary
                }
            }

            preferenceCategory {
                titleRes = R.string.category_discussions
                switchPreference {
                    bindTo(preferences.showChapterDiscussions())
                    titleRes = R.string.pref_show_chapter_discussions
                    summaryRes = R.string.pref_show_chapter_discussions_summary
                }
            }

            preferenceCategory {
                titleRes = R.string.extensions
                switchPreference {
                    key = PreferenceKeys.automaticExtUpdates
                    titleRes = R.string.check_for_extension_updates
                    defaultValue = true

                    onChange {
                        it as Boolean
                        ExtensionUpdateJob.setupTask(context, it)
                        true
                    }
                }
                preference {
                    key = "pref_edit_extension_repos"

                    val repoCount = preferences.extensionRepos().get().count()
                    titleRes = R.string.extension_repos
                    if (repoCount > 0) summary = context.resources.getQuantityString(R.plurals.num_repos, repoCount, repoCount)

                    onClick { router.pushController(RepoController().withFadeTransaction()) }
                }
                if (ExtensionManager.canAutoInstallUpdates()) {
                    val intPref =
                        intListPreference(activity) {
                            key = PreferenceKeys.autoUpdateExtensions
                            titleRes = R.string.auto_update_extensions
                            entryRange = 0..2
                            entriesRes =
                                arrayOf(
                                    R.string.over_any_network,
                                    R.string.over_wifi_only,
                                    R.string.dont_auto_update,
                                )
                            defaultValue = AppDownloadInstallJob.ONLY_ON_UNMETERED
                        }
                    val infoPref =
                        if (preferences.extensionInstaller().get() != ExtensionInstaller.SHIZUKU) {
                            infoPreference(R.string.some_extensions_may_not_update)
                        } else {
                            null
                        }
                    val switchPref =
                        switchPreference {
                            key = "notify_ext_updated"
                            isPersistent = false
                            titleRes = R.string.notify_extension_updated
                            isChecked =
                                Notifications.isNotificationChannelEnabled(
                                    context,
                                    Notifications.CHANNEL_EXT_UPDATED,
                                )
                            onChange {
                                false
                            }
                            onClick {
                                val intent =
                                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, BuildConfig.APPLICATION_ID)
                                        putExtra(
                                            Settings.EXTRA_CHANNEL_ID,
                                            Notifications.CHANNEL_EXT_UPDATED,
                                        )
                                    }
                                runCatching { startActivity(intent) }.onFailure {
                                    activity?.toast(it.message ?: context.getString(R.string.unknown_error))
                                }
                            }
                        }
                    preferences.automaticExtUpdates().asImmediateFlowIn(viewScope) { value ->
                        arrayOf(intPref, infoPref, switchPref).forEach { it?.isVisible = value }
                    }
                }
            }

            preferenceCategory {
                titleRes = R.string.label_global_search
                twoButtonPreference {
                    bindTo(preferences.onlySearchPinned())
                    titleRes = R.string.sources_to_search
                    startTextRes = R.string.all_enabled
                    endTextRes = R.string.pinned_only
                }
                switchPreference {
                    key = PreferenceKeys.fetchMangaChapters
                    titleRes = R.string.fetch_manga_chapters
                    summaryRes = R.string.fetch_manga_chapters_summary
                    defaultValue = false
                }
            }

            preferenceCategory {
                titleRes = R.string.search_history
                switchPreference {
                    bindTo(preferences.showBrowseSearchHistory())
                    titleRes = R.string.show_recent_searches
                }
                preference {
                    key = "pref_clear_search_history"
                    titleRes = R.string.clear_history

                    preferences
                        .browseSearchHistory()
                        .asImmediateFlowIn(viewScope) { history ->
                            isVisible = history.isNotEmpty()
                        }

                    onClick {
                        val oldHistory = preferences.browseSearchHistory().get()
                        preferences.clearSearchHistory()
                        (activity as? MainActivity)?.setUndoSnackBar(
                            view?.snack(R.string.search_history_cleared) {
                                setAction(R.string.undo) {
                                    preferences.browseSearchHistory().set(oldHistory)
                                }
                            },
                        )
                    }
                }
            }

            preferenceCategory {
                titleRes = R.string.migration
                // Only show this if someone has mass migrated manga once

                preference {
                    titleRes = R.string.source_migration
                    onClick { router.pushController(MigrationController().withFadeTransaction()) }
                }
                if (preferences.skipPreMigration().get() ||
                    preferences
                        .migrationSources()
                        .isSet()
                ) {
                    switchPreference {
                        key = PreferenceKeys.skipPreMigration
                        titleRes = R.string.skip_pre_migration
                        summaryRes = R.string.use_last_saved_migration_preferences
                        defaultValue = false
                    }
                }
                preference {
                    key = "match_pinned_sources"
                    titleRes = R.string.match_pinned_sources
                    summaryRes = R.string.only_enable_pinned_for_migration
                    onClick {
                        val ogSources = preferences.migrationSources().get()
                        val pinnedSources =
                            preferences.pinnedCatalogues().get().joinToString("/")
                        preferences.migrationSources().set(pinnedSources)
                        (activity as? MainActivity)?.setUndoSnackBar(
                            view?.snack(
                                R.string.migration_sources_changed,
                            ) {
                                setAction(R.string.undo) {
                                    preferences.migrationSources().set(ogSources)
                                }
                            },
                        )
                    }
                }

                preference {
                    key = "match_enabled_sources"
                    titleRes = R.string.match_enabled_sources
                    summaryRes = R.string.only_enable_enabled_for_migration
                    onClick {
                        val ogSources = preferences.migrationSources().get()
                        val languages = preferences.enabledLanguages().get()
                        val hiddenCatalogues = preferences.hiddenSources().get()
                        val enabledSources =
                            sourceManager
                                .getCatalogueSources()
                                .filter { it.lang in languages }
                                .filterNot { it.id.toString() in hiddenCatalogues }
                                .sortedBy { "(${it.lang}) ${it.name}" }
                                .joinToString("/") { it.id.toString() }
                        preferences.migrationSources().set(enabledSources)
                        (activity as? MainActivity)?.setUndoSnackBar(
                            view?.snack(
                                R.string.migration_sources_changed,
                            ) {
                                setAction(R.string.undo) {
                                    preferences.migrationSources().set(ogSources)
                                }
                            },
                        )
                    }
                }

                infoPreference(R.string.you_can_migrate_in_library)
            }

            preferenceCategory {
                titleRes = R.string.pref_content_ratings

                listPreference(activity) {
                    key = PreferenceKeys.maxContentRating
                    isPersistent = false
                    titleRes = R.string.pref_max_content_rating
                    entriesRes =
                        arrayOf(
                            R.string.content_rating_everyone,
                            R.string.content_rating_teen,
                            R.string.content_rating_mature,
                            R.string.content_rating_adults,
                        )
                    entryValues = ContentRating.entries.map { it.name }
                }
                multiSelectListPreferenceMat(activity) {
                    key = PreferenceKeys.enabledContentWarnings
                    isPersistent = false
                    titleRes = R.string.pref_allowed_content_warnings
                    entriesRes =
                        arrayOf(
                            R.string.ext_content_warning_safe,
                            R.string.ext_content_warning_mixed,
                            R.string.ext_content_warning_nsfw,
                        )
                    entryValues = ContentWarning.entries.map { it.name }
                    noSelectionRes = R.string.none
                }
                switchPreference {
                    key = PreferenceKeys.applyContentWarningsToInstalled
                    titleRes = R.string.pref_apply_content_warnings_to_installed
                    summaryRes = R.string.pref_apply_content_warnings_to_installed_summary
                    defaultValue = true
                }
                infoPreference(R.string.content_warnings_info)
            }
        }

    override fun onActivityResumed(activity: Activity) {
        super.onActivityResumed(activity)
        notifyExtUpdatedRefreshKey++
    }
}
