package app.akaread.ui.setting

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.preference.PreferenceScreen
import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Track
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
import app.akaread.data.readinglist.CblEntry
import app.akaread.data.readinglist.CblReadingList
import app.akaread.data.readinglist.CblReadingListParser
import app.akaread.data.readinglist.LibraryChapterRef
import app.akaread.data.readinglist.LibrarySeriesRef
import app.akaread.data.readinglist.ReadingListManager
import app.akaread.data.track.TrackManager
import app.akaread.di.AppGraph
import app.akaread.ui.category.CategoryController
import app.akaread.ui.library.LibraryGridColumns
import app.akaread.ui.reader.ReaderActivity
import app.akaread.ui.library.LibraryPresenter
import app.akaread.ui.library.display.TabbedLibraryDisplaySheet
import app.akaread.ui.library.smart.SmartCategory
import app.akaread.ui.library.smart.SmartCategoryManager
import app.akaread.ui.main.MainActivity
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.librarysettings.SettingsLibraryScreen
import app.akaread.util.system.launchIO
import app.akaread.util.system.launchUI
import app.akaread.util.system.toast
import app.akaread.util.system.withUIContext
import app.akaread.util.view.withFadeTransaction
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.util.UUID
import app.akaread.data.preference.PreferenceKeys as Keys

class SettingsLibraryController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.library

    private val db: DatabaseHelper = AppGraph.get().databaseHelper
    private val readingListManager: ReadingListManager = AppGraph.get().readingListManager
    private val smartCategoryManager: SmartCategoryManager = AppGraph.get().smartCategoryManager
    private var activeReadingListEntryByListId by mutableStateOf<Map<String, Pair<Long, Long>>>(emptyMap())

    @Composable
    override fun ComposeContent() {
        val context = LocalContext.current
        val dbCategories = remember { db.getCategories().executeAsBlocking() }
        val readingLists by readingListManager.listsFlow.collectAsState()
        var smartCategories by remember { mutableStateOf(smartCategoryManager.getAll()) }
        val importCblLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    importCblFromUri(context, uri)
                }
            }
        SettingsLibraryScreen(
            preferences = preferences,
            dbCategories = dbCategories,
            onSearchSuggestionsChange = ::onSearchSuggestionsChange,
            onDisplayOptionsClick = { TabbedLibraryDisplaySheet(this).show() },
            onEditCategoriesClick = { hostRouter.pushController(CategoryController().withFadeTransaction()) },
            onLibraryUpdateIntervalChange = ::onLibraryUpdateIntervalChange,
            onLibraryUpdateDeviceRestrictionChange = ::onLibraryUpdateDeviceRestrictionChange,
            contentPadding = contentPaddingValues(),
            readingLists = readingLists,
            activeReadingListEntries = activeReadingListEntryByListId,
            smartCategories = smartCategories,
            onImportCblClick = { importCblLauncher.launch(arrayOf("*/*")) },
            onRelinkReadingListsClick = { relinkAllReadingLists(context) },
            onOpenReadingListEntry = { listId, entry -> openReadingListEntry(context, listId, entry) },
            onOpenPreviousReadingListEntry = { listId, mangaId, chapterId ->
                navigateReadingListEntry(context, listId, mangaId, chapterId, forward = false)
            },
            onOpenNextReadingListEntry = { listId, mangaId, chapterId ->
                navigateReadingListEntry(context, listId, mangaId, chapterId, forward = true)
            },
            onDeleteReadingList = { list ->
                readingListManager.deleteList(list.id)
                activeReadingListEntryByListId = activeReadingListEntryByListId - list.id
                context.toast("Deleted reading list \"${list.name}\"")
            },
            onCreateSmartCategory = { name, query ->
                runCatching {
                    smartCategories =
                        smartCategoryManager.upsert(
                            SmartCategory(
                                id = "custom_${UUID.randomUUID()}",
                                name = name,
                                query = query,
                                builtIn = false,
                                enabled = true,
                            ),
                        )
                    context.toast("Created smart category \"$name\"")
                }.onFailure { err ->
                    context.toast(err.message ?: "Unable to create smart category")
                }
            },
            onToggleSmartCategory = { id, enabled ->
                smartCategories = smartCategoryManager.setEnabled(id, enabled)
            },
            onResetSmartCategoryPresets = {
                smartCategories = smartCategoryManager.restoreBuiltInPresets()
                context.toast("Restored ${SmartCategoryManager.BUILT_IN_PRESETS.size} smart category presets")
            },
        )
    }

    private fun openReadingListEntry(
        context: Context,
        listId: String,
        entry: CblEntry,
    ) {
        val mangaId = entry.linkedMangaId
        val chapterId = entry.linkedChapterId
        if (mangaId == null || chapterId == null) {
            context.toast("Entry is not linked to your library")
            return
        }
        activeReadingListEntryByListId = activeReadingListEntryByListId + (listId to (mangaId to chapterId))
        openReadingListChapter(context, mangaId, chapterId)
    }

    private fun navigateReadingListEntry(
        context: Context,
        listId: String,
        currentMangaId: Long,
        currentChapterId: Long,
        forward: Boolean,
    ) {
        val target =
            if (forward) {
                readingListManager.resolveNextChapter(
                    listId = listId,
                    currentMangaId = currentMangaId,
                    currentChapterId = currentChapterId,
                )
            } else {
                readingListManager.resolvePreviousChapter(
                    listId = listId,
                    currentMangaId = currentMangaId,
                    currentChapterId = currentChapterId,
                )
            }
        if (target == null) {
            context.toast(if (forward) "No next linked entry" else "No previous linked entry")
            return
        }
        activeReadingListEntryByListId = activeReadingListEntryByListId + (listId to (target.mangaId to target.chapterId))
        openReadingListChapter(context, target.mangaId, target.chapterId)
    }

    private fun openReadingListChapter(
        context: Context,
        mangaId: Long,
        chapterId: Long,
    ) {
        viewScope.launchIO {
            try {
                val manga = db.getManga(mangaId).executeAsBlocking()
                val chapter = manga?.let { db.getChapter(chapterId).executeAsBlocking() }
                withUIContext {
                    val hostActivity = activity
                    when {
                        manga != null && chapter != null && hostActivity != null ->
                            hostActivity.startActivity(ReaderActivity.newIntent(hostActivity, manga, chapter))
                        manga != null ->
                            hostRouter.pushController(MangaDetailsController(manga).withFadeTransaction())
                        else ->
                            context.toast("Series is no longer in your library")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Failed to open reading list entry mangaId=$mangaId chapterId=$chapterId")
                withUIContext {
                    context.toast("Unable to open series")
                }
            }
        }
    }

    private fun importCblFromUri(
        context: Context,
        uri: Uri,
    ) {
        viewScope.launchIO {
            try {
                val raw = readDocumentText(context, uri)
                val formatHint = resolveDisplayName(context, uri)
                val libraryMangas = db.getLibraryMangas().executeAsBlocking()
                val mangaIds = libraryMangas.mapNotNull { it.id }.distinct()
                val chapters =
                    if (mangaIds.isEmpty()) {
                        emptyList()
                    } else {
                        db.getChapters(mangaIds).executeAsBlocking()
                    }
                val tracks = db.getTracks().executeAsBlocking()
                val summary =
                    importAndRelinkCblReadingList(
                        raw = raw,
                        formatHint = formatHint,
                        readingListManager = readingListManager,
                        libraryMangas = libraryMangas,
                        chapters = chapters,
                        tracks = tracks,
                    )
                withUIContext {
                    context.toast(
                        "Imported \"${summary.list.name}\" (${summary.newlyLinkedCount} linked, ${summary.remainingGhostCount} unlinked)",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Failed to import CBL reading list")
                withUIContext {
                    context.toast("Failed to import reading list: ${e.message ?: "invalid file"}")
                }
            }
        }
    }

    private fun relinkAllReadingLists(context: Context) {
        viewScope.launchIO {
            try {
                val libraryMangas = db.getLibraryMangas().executeAsBlocking()
                val mangaIds = libraryMangas.mapNotNull { it.id }.distinct()
                val chapters =
                    if (mangaIds.isEmpty()) {
                        emptyList()
                    } else {
                        db.getChapters(mangaIds).executeAsBlocking()
                    }
                val tracks = db.getTracks().executeAsBlocking()
                val (seriesCatalog, chapterRefs) = buildLibraryReadingListCatalog(libraryMangas, chapters, tracks)
                val results = readingListManager.relinkAllGhosts(seriesCatalog, chapterRefs)
                val newlyLinked = results.sumOf { it.newlyLinkedCount }
                val remainingGhosts = results.sumOf { it.remainingGhostCount }
                withUIContext {
                    context.toast("Relinked $newlyLinked entries ($remainingGhosts unlinked)")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Failed to relink reading lists")
                withUIContext {
                    context.toast("Failed to relink reading lists: ${e.message ?: "unexpected error"}")
                }
            }
        }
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
        if (interval > 0) {
            (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
        }
        LibraryUpdateJob.setupTask(ctx, interval)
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
                }

                preference {
                    key = "library_display_options"
                    isPersistent = false
                    titleRes = R.string.display_options
                    summaryRes = R.string.can_be_found_in_library_filters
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
                    val catCount = dbCategories.size
                    titleRes = if (catCount > 0) R.string.edit_categories else R.string.add_categories
                    if (catCount > 0) summary = context.resources.getQuantityString(R.plurals.category_plural, catCount, catCount)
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
                title = "Reading Lists & Smart Categories"
                preference {
                    key = "reading_lists_manage"
                    isPersistent = false
                    title = "Reading lists"
                    summary = "Browse, open, and manage saved CBL reading lists"
                }
                preference {
                    key = "reading_lists_import_cbl"
                    isPersistent = false
                    title = "Import CBL reading list"
                    summary = "Import a .cbl reading list and link entries to your library"
                }
                preference {
                    key = "smart_categories_manage"
                    isPersistent = false
                    title = "Smart categories"
                    summary = "Manage query-based smart category rules and presets"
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

private const val MAX_CBL_DOCUMENT_BYTES = 10 * 1024 * 1024

private fun readDocumentText(
    context: Context,
    uri: Uri,
): String =
    context.contentResolver.openInputStream(uri)?.use { stream ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > MAX_CBL_DOCUMENT_BYTES) {
                error("File exceeds ${MAX_CBL_DOCUMENT_BYTES / (1024 * 1024)} MB limit")
            }
            out.write(buffer, 0, read)
        }
        out.toByteArray().toString(Charsets.UTF_8)
    } ?: error("Unable to read selected file")

private fun resolveDisplayName(
    context: Context,
    uri: Uri,
): String? =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        }
    }.getOrNull() ?: uri.lastPathSegment

private fun trackerKeyForSyncId(syncId: Int): String? =
    when (syncId) {
        TrackManager.MYANIMELIST -> "myanimelist"
        TrackManager.ANILIST -> "anilist"
        TrackManager.KITSU -> "kitsu"
        TrackManager.SHIKIMORI -> "shikimori"
        TrackManager.BANGUMI -> "bangumi"
        TrackManager.KOMGA -> "komga"
        TrackManager.MANGA_UPDATES -> "mangaupdates"
        TrackManager.KAVITA -> "kavita"
        TrackManager.SUWAYOMI -> "suwayomi"
        TrackManager.HIKKA -> "hikka"
        TrackManager.MANGABAKA -> "mangabaka"
        TrackManager.COMICK -> "comick"
        TrackManager.YAMTRACK -> "yamtrack"
        else -> null
    }

internal data class CblImportSummary(
    val list: CblReadingList,
    val newlyLinkedCount: Int,
    val remainingGhostCount: Int,
)

internal fun buildLibraryReadingListCatalog(
    libraryMangas: List<LibraryManga>,
    chapters: List<Chapter>,
    tracks: List<Track> = emptyList(),
): Pair<List<LibrarySeriesRef>, List<LibraryChapterRef>> {
    val distinctMangas = libraryMangas.distinctBy { it.id }
    val tracksByMangaId = tracks.groupBy { it.manga_id }
    val seriesCatalog =
        distinctMangas.mapNotNull { manga ->
            val mangaId = manga.id ?: return@mapNotNull null
            val trackerIds =
                tracksByMangaId[mangaId]
                    .orEmpty()
                    .mapNotNull { track ->
                        val key = trackerKeyForSyncId(track.sync_id) ?: return@mapNotNull null
                        val mediaId = track.media_id.takeIf { it > 0L } ?: return@mapNotNull null
                        key to mediaId.toString()
                    }.toMap()
            LibrarySeriesRef(
                mangaId = mangaId,
                title = manga.title,
                altTitles = manga.altTitles,
                trackerIds = trackerIds,
            )
        }
    val chapterRefs =
        chapters.mapNotNull { chapter ->
            val chapterId = chapter.id ?: return@mapNotNull null
            val mangaId = chapter.manga_id ?: return@mapNotNull null
            LibraryChapterRef(
                chapterId = chapterId,
                mangaId = mangaId,
                chapterNumber = chapter.chapter_number,
                name = chapter.name,
                read = chapter.read,
            )
        }
    return seriesCatalog to chapterRefs
}

internal fun importAndRelinkCblReadingList(
    raw: String,
    formatHint: String?,
    readingListManager: ReadingListManager,
    libraryMangas: List<LibraryManga>,
    chapters: List<Chapter>,
    tracks: List<Track> = emptyList(),
): CblImportSummary {
    val parsed = CblReadingListParser.parse(raw, formatHint)
    val saved = readingListManager.saveList(parsed)
    val (seriesCatalog, chapterRefs) = buildLibraryReadingListCatalog(libraryMangas, chapters, tracks)
    val relinked = readingListManager.relinkGhosts(saved.id, seriesCatalog, chapterRefs)
    val finalList = relinked?.updatedList ?: saved
    return CblImportSummary(
        list = finalList,
        newlyLinkedCount = relinked?.newlyLinkedCount ?: 0,
        remainingGhostCount = relinked?.remainingGhostCount ?: finalList.ghostCount,
    )
}
