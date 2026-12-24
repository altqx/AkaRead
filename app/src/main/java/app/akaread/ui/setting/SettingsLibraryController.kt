package app.akaread.ui.setting

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.preference.PreferenceScreen
import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Category
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.preference.ChapterSwipeAction
import app.akaread.data.preference.DEVICE_BATTERY_NOT_LOW
import app.akaread.data.preference.DEVICE_CHARGING
import app.akaread.data.preference.DEVICE_NETWORK_NOT_METERED
import app.akaread.data.preference.DEVICE_ONLY_ON_WIFI
import app.akaread.data.preference.DelayedLibrarySuggestionsJob
import app.akaread.data.preference.MANGA_HAS_UNREAD
import app.akaread.data.preference.MANGA_NON_COMPLETED
import app.akaread.data.preference.MANGA_NON_READ
import app.akaread.data.preference.MANGA_OUTSIDE_RELEASE_PERIOD
import app.akaread.data.preference.MARK_DUPLICATE_CHAPTER_READ_EXISTING
import app.akaread.data.preference.MARK_DUPLICATE_CHAPTER_READ_NEW
import app.akaread.data.preference.asImmediateFlowIn
import app.akaread.di.AppGraph
import app.akaread.ui.category.CategoryController
import app.akaread.ui.library.LibraryGridColumns
import app.akaread.ui.library.LibraryPresenter
import app.akaread.ui.library.display.TabbedLibraryDisplaySheet
import app.akaread.ui.main.MainActivity
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.librarysettings.SettingsLibraryScreen
import app.akaread.util.system.launchIO
import app.akaread.util.system.launchUI
import app.akaread.util.view.withFadeTransaction
import app.akaread.data.preference.PreferenceKeys as Keys

class SettingsLibraryController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.library

    private val db: DatabaseHelper = AppGraph.get().databaseHelper

    @Composable
    override fun ComposeContent() {
        val dbCategories = remember { db.getCategories().executeAsBlocking() }
        SettingsLibraryScreen(
            preferences = preferences,
            dbCategories = dbCategories,
            onSearchSuggestionsChange = ::onSearchSuggestionsChange,
            onDisplayOptionsClick = { TabbedLibraryDisplaySheet(this).show() },
            onEditCategoriesClick = { hostRouter.pushController(CategoryController().withFadeTransaction()) },
            onLibraryUpdateIntervalChange = ::onLibraryUpdateIntervalChange,
            onLibraryUpdateDeviceRestrictionChange = ::onLibraryUpdateDeviceRestrictionChange,
            contentPadding = contentPaddingValues(),
        )
    }

    private fun onSearchSuggestionsChange(enabled: Boolean) {
        val ctx = activity ?: applicationContext ?: return
        if (enabled) {
            launchIO {
                LibraryPresenter.setSearchSuggestion(preferences, db, AppGraph.get().sourceManager)
            }
        } else {
            DelayedLibrarySuggestionsJob.setupTask(ctx, false)
            preferences.librarySearchSuggestion().set("")
        }
    }

    private fun onLibraryUpdateIntervalChange(interval: Int) {
        val ctx = activity ?: applicationContext ?: return
        // Always cancel the previous task, it seems that sometimes they are not updated.
        LibraryUpdateJob.setupTask(ctx, 0)

        if (interval > 0) {
            (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
            LibraryUpdateJob.setupTask(ctx, interval)
        }
    }

    private fun onLibraryUpdateDeviceRestrictionChange() {
        val ctx = activity ?: applicationContext ?: return
        // Post to event looper to allow the preference to be updated.
        viewScope.launchUI { LibraryUpdateJob.setupTask(ctx) }
    }

    // Settings search indexes via setupPreferenceScreen; the Compose UI path never calls it.
    override fun setupPreferenceScreen(screen: PreferenceScreen) =
        screen.apply {
            titleRes = R.string.library
            preferenceCategory {
                titleRes = R.string.general
                switchPreference {
                    key = Keys.removeArticles
                    titleRes = R.string.sort_by_ignoring_articles
                    summaryRes = R.string.when_sorting_ignore_articles
                    defaultValue = false
                }

                switchPreference {
                    key = Keys.showLibrarySearchSuggestions
                    titleRes = R.string.search_suggestions
                    summaryRes = R.string.search_tips_show_periodically

                    onChange {
                        it as Boolean
                        if (it) {
                            launchIO {
                                LibraryPresenter.setSearchSuggestion(preferences, db, AppGraph.get().sourceManager)
                            }
                        } else {
                            DelayedLibrarySuggestionsJob.setupTask(context, false)
                            preferences.librarySearchSuggestion().set("")
                        }
                        true
                    }
                }

                preference {
                    key = "library_display_options"
                    isPersistent = false
                    titleRes = R.string.display_options
                    summaryRes = R.string.can_be_found_in_library_filters

                    onClick {
                        TabbedLibraryDisplaySheet(this@SettingsLibraryController).show()
                    }
                }

                val columnValues = (LibraryGridColumns.AUTO..LibraryGridColumns.MAX_COLUMNS).toList()
                val columnEntries =
                    columnValues.map { count ->
                        if (count == LibraryGridColumns.AUTO) {
                            context.getString(R.string.columns_auto)
                        } else {
                            context.getString(R.string._per_row, count)
                        }
                    }

                intListPreference(activity) {
                    key = Keys.portraitColumns
                    titleRes = R.string.portrait_columns
                    entries = columnEntries
                    entryValues = columnValues
                    defaultValue = LibraryGridColumns.AUTO.toString()
                }

                intListPreference(activity) {
                    key = Keys.landscapeColumns
                    titleRes = R.string.landscape_columns
                    entries = columnEntries
                    entryValues = columnValues
                    defaultValue = LibraryGridColumns.AUTO.toString()
                }

                multiSelectListPreferenceMat(activity) {
                    bindTo(preferences.markDuplicateReadChapterAsRead())
                    titleRes = R.string.pref_mark_duplicate_read_chapter_read
                    entriesRes =
                        arrayOf(
                            R.string.pref_mark_duplicate_read_chapter_read_existing,
                            R.string.pref_mark_duplicate_read_chapter_read_new,
                        )
                    entryValues = listOf(MARK_DUPLICATE_CHAPTER_READ_EXISTING, MARK_DUPLICATE_CHAPTER_READ_NEW)
                    noSelectionRes = R.string.never
                }

                switchPreference {
                    key = Keys.showChapterThumbnailsByDefault
                    titleRes = R.string.show_chapter_thumbnails
                    summaryRes = R.string.show_chapter_thumbnails_summary
                    defaultValue = true
                }

                switchPreference {
                    key = Keys.showChapterThumbnailsInRecents
                    titleRes = R.string.show_chapter_thumbnails_recents
                    defaultValue = true
                }
            }

            preferenceCategory {
                titleRes = R.string.chapter_swipe_actions
                val swipeActions = ChapterSwipeAction.entries
                val swipeEntriesRes = swipeActions.map { it.titleResId }.toTypedArray()
                val swipeEntryValues = swipeActions.map { it.name }

                listPreference(activity) {
                    bindTo(preferences.swipeChapterToEndAction())
                    titleRes = R.string.pref_chapter_swipe_right
                    entriesRes = swipeEntriesRes
                    entryValues = swipeEntryValues
                }

                listPreference(activity) {
                    bindTo(preferences.swipeChapterToStartAction())
                    titleRes = R.string.pref_chapter_swipe_left
                    entriesRes = swipeEntriesRes
                    entryValues = swipeEntryValues
                }
            }

            val dbCategories = db.getCategories().executeAsBlocking()

            preferenceCategory {
                titleRes = R.string.categories
                preference {
                    key = "edit_categories"
                    isPersistent = false
                    val catCount = db.getCategories().executeAsBlocking().size
                    titleRes = if (catCount > 0) R.string.edit_categories else R.string.add_categories
                    if (catCount > 0) summary = context.resources.getQuantityString(R.plurals.category_plural, catCount, catCount)
                    onClick { router.pushController(CategoryController().withFadeTransaction()) }
                }
                intListPreference(activity) {
                    key = Keys.defaultCategory
                    titleRes = R.string.default_category

                    val categories = listOf(Category.createDefault(context)) + dbCategories
                    entries =
                        listOf(context.getString(R.string.last_used), context.getString(R.string.always_ask)) +
                        categories.map { it.name }.toTypedArray()
                    entryValues = listOf(-2, -1) + categories.mapNotNull { it.id }.toList()
                    defaultValue = "-2"

                    val categoryName: (Int) -> String = { catId ->
                        when (catId) {
                            -2 -> context.getString(R.string.last_used)
                            -1 -> context.getString(R.string.always_ask)
                            else ->
                                categories.find { it.id == preferences.defaultCategory() }?.name
                                    ?: context.getString(R.string.last_used)
                        }
                    }
                    summary = categoryName(preferences.defaultCategory())
                    onChange { newValue ->
                        summary = categoryName(newValue as Int)
                        true
                    }
                }
            }

            preferenceCategory {
                titleRes = R.string.global_updates
                intListPreference(activity) {
                    key = Keys.libraryUpdateInterval
                    titleRes = R.string.library_update_frequency
                    entriesRes =
                        arrayOf(
                            R.string.manual,
                            R.string.every_12_hours,
                            R.string.daily,
                            R.string.every_2_days,
                            R.string.every_3_days,
                            R.string.weekly,
                        )
                    entryValues = listOf(0, 12, 24, 48, 72, 168)
                    defaultValue = 24

                    onChange { newValue ->
                        // Always cancel the previous task, it seems that sometimes they are not updated.
                        LibraryUpdateJob.setupTask(context, 0)

                        val interval = newValue as Int
                        if (interval > 0) {
                            (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
                            LibraryUpdateJob.setupTask(context, interval)
                        }
                        true
                    }
                }
                multiSelectListPreferenceMat(activity) {
                    bindTo(preferences.libraryUpdateDeviceRestriction())
                    titleRes = R.string.library_update_restriction
                    entriesRes = arrayOf(R.string.wifi, R.string.network_not_metered, R.string.charging, R.string.battery_not_low)
                    entryValues = listOf(DEVICE_ONLY_ON_WIFI, DEVICE_NETWORK_NOT_METERED, DEVICE_CHARGING, DEVICE_BATTERY_NOT_LOW)
                    preSummaryRes = R.string.restrictions_
                    noSelectionRes = R.string.none

                    preferences.libraryUpdateInterval().asImmediateFlowIn(viewScope) {
                        isVisible = it > 0
                    }

                    onChange {
                        // Post to event looper to allow the preference to be updated.
                        viewScope.launchUI { LibraryUpdateJob.setupTask(context) }
                        true
                    }
                }

                multiSelectListPreferenceMat(activity) {
                    bindTo(preferences.libraryUpdateMangaRestriction())
                    titleRes = R.string.pref_library_update_manga_restriction
                    entriesRes =
                        arrayOf(
                            R.string.pref_update_only_completely_read,
                            R.string.pref_update_only_started,
                            R.string.pref_update_only_non_completed,
                            R.string.pref_update_only_in_release_period,
                        )
                    entryValues = listOf(MANGA_HAS_UNREAD, MANGA_NON_READ, MANGA_NON_COMPLETED, MANGA_OUTSIDE_RELEASE_PERIOD)
                    noSelectionRes = R.string.none
                }

                triStateListPreference(activity) {
                    preferences.apply {
                        bindTo(libraryUpdateCategories(), libraryUpdateCategoriesExclude())
                    }
                    titleRes = R.string.categories

                    val categories = listOf(Category.createDefault(context)) + dbCategories
                    entries = categories.map { it.name }
                    entryValues = categories.map { it.id.toString() }

                    allSelectionRes = R.string.all
                }

                switchPreference {
                    key = Keys.refreshCoversToo
                    titleRes = R.string.auto_refresh_covers
                    summaryRes = R.string.auto_refresh_covers_summary
                    defaultValue = true
                }

                switchPreference {
                    key = Keys.autoUpdateMetadata
                    titleRes = R.string.pref_library_update_refresh_metadata
                    summaryRes = R.string.pref_library_update_refresh_metadata_summary
                    defaultValue = false
                }

                switchPreference {
                    key = Keys.autoUpdateMangaTitles
                    titleRes = R.string.pref_update_library_manga_titles
                    summaryRes = R.string.pref_update_library_manga_titles_summary
                    defaultValue = false
                }

                switchPreference {
                    key = Keys.notifyHiatusReturnAndFinale
                    titleRes = R.string.pref_notify_hiatus_return_and_finale
                    summaryRes = R.string.pref_notify_hiatus_return_and_finale_summary
                    defaultValue = true
                }
            }
        }
}
