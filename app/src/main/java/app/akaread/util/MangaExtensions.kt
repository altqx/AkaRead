package app.akaread.util

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.appcompat.app.AlertDialog
import com.bluelinelabs.conductor.Controller
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import app.akaread.R
import app.akaread.core.database.entity.MangaCategoryEntity
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.SQLITE_BATCH_SIZE
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaCategory
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.track.EnhancedTrackService
import app.akaread.data.track.TrackService
import app.akaread.data.track.autoBindSourceTrackers
import app.akaread.presentation.manga.DuplicateMangaBottomSheet
import app.akaread.source.LocalSource
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.ui.category.addtolibrary.SetCategoriesSheet
import app.akaread.ui.main.MainActivity
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.migration.MigrationFlags
import app.akaread.ui.migration.manga.process.MigrationProcessAdapter
import app.akaread.util.chapter.isRestricted
import app.akaread.util.chapter.syncChaptersWithTrackServiceTwoWay
import app.akaread.util.manga.DuplicateLibraryManga
import app.akaread.util.manga.getDuplicateLibraryMangaItems
import app.akaread.util.system.launchIO
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.system.toast
import app.akaread.di.AppGraph
import app.akaread.util.system.withUIContext
import app.akaread.util.view.snack
import app.akaread.util.view.withFadeTransaction
import app.akaread.widget.TriStateCheckBox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import timber.log.Timber
import java.util.Date
import java.util.Locale

fun Manga.isLocal() = source == LocalSource.ID

fun Manga.shouldDownloadNewChapters(
    db: DatabaseHelper,
    prefs: PreferencesHelper,
): Boolean {
    if (!favorite) return false

    // Boolean to determine if user wants to automatically download new chapters.
    val downloadNewChapters = prefs.downloadNewChapters().get()
    if (!downloadNewChapters) return false

    val includedCategories = prefs.downloadNewChaptersInCategories().get().map(String::toInt)
    val excludedCategories = prefs.excludeCategoriesInDownloadNew().get().map(String::toInt)
    if (includedCategories.isEmpty() && excludedCategories.isEmpty()) return true

    // Get all categories, else default category (0)
    val categoriesForManga =
        db
            .getCategoriesForManga(this)
            .executeAsBlocking()
            .mapNotNull { it.id }
            .takeUnless { it.isEmpty() } ?: listOf(0)

    if (categoriesForManga.any { it in excludedCategories }) return false

    // Included category not selected
    if (includedCategories.isEmpty()) return true

    return categoriesForManga.any { it in includedCategories }
}

fun Manga.filterNewChaptersForDownload(
    newChapters: List<Chapter>,
    db: DatabaseHelper,
    prefs: PreferencesHelper,
): List<Chapter> {
    val accessibleChapters = newChapters.filterNot { it.isRestricted() }
    if (accessibleChapters.isEmpty() || !prefs.downloadNewUnreadChaptersOnly().get()) {
        return accessibleChapters
    }
    val readChapterNumbers =
        db
            .getChapters(this)
            .executeAsBlocking()
            .asSequence()
            .filter { it.read && it.isRecognizedNumber }
            .map { it.chapter_number }
            .toSet()
    return filterUnreadNewChapters(
        newChapters = accessibleChapters,
        unreadOnly = true,
        readChapterNumbers = readChapterNumbers,
    )
}

internal fun filterUnreadNewChapters(
    newChapters: List<Chapter>,
    unreadOnly: Boolean,
    readChapterNumbers: Set<Float> = emptySet(),
): List<Chapter> {
    if (!unreadOnly) return newChapters
    return newChapters.filterNot { chapter ->
        chapter.read || (chapter.isRecognizedNumber && chapter.chapter_number in readChapterNumbers)
    }
}

fun Manga.moveCategories(
    db: DatabaseHelper,
    activity: Activity,
    onMangaMoved: () -> Unit,
) {
    moveCategories(db, activity, false, onMangaMoved)
}

fun Manga.moveCategories(
    db: DatabaseHelper,
    activity: Activity,
    addingToLibrary: Boolean,
    onMangaMoved: () -> Unit,
) {
    val categories = db.getCategories().executeAsBlocking()
    val categoriesForManga = db.getCategoriesForManga(this).executeAsBlocking()
    val ids = categoriesForManga.mapNotNull { it.id }.toTypedArray()
    SetCategoriesSheet(
        activity,
        this,
        categories.toMutableList(),
        ids,
        addingToLibrary,
    ) {
        onMangaMoved()
        if (addingToLibrary) {
            autoAddTrack(db, onMangaMoved)
        }
    }.show()
}

fun List<Manga>.moveCategories(
    db: DatabaseHelper,
    activity: Activity,
    onMangaMoved: () -> Unit,
) {
    if (this.isEmpty()) return
    val categories = db.getCategories().executeAsBlocking()
    val mangaIds = map { it.id }
    val pairs =
        runBlocking {
            val dao = db.roomDb.categoryDao()
            loadMangaCategoryPairsBatched(mangaIds) { chunk ->
                dao.getMangaCategoriesByMangaIds(chunk)
            }
        }
    val states = computeCategoryTriStates(mangaIds, categories, pairs)
    SetCategoriesSheet(
        activity,
        this,
        categories.toMutableList(),
        states,
        false,
    ) {
        onMangaMoved()
    }.show()
}

internal suspend fun loadMangaCategoryPairsBatched(
    mangaIds: List<Long?>,
    batchSize: Int = SQLITE_BATCH_SIZE,
    fetchChunk: suspend (List<Long>) -> List<MangaCategoryEntity>,
): List<Pair<Long, Int>> {
    val distinctIds = mangaIds.mapNotNullTo(LinkedHashSet()) { it }.toList()
    if (distinctIds.isEmpty()) return emptyList()
    val result = ArrayList<Pair<Long, Int>>()
    for (chunk in distinctIds.chunked(batchSize)) {
        val rows = fetchChunk(chunk)
        for (row in rows) {
            result.add(row.mangaId to row.categoryId)
        }
    }
    return result
}

internal fun computeCategoryTriStates(
    mangaIds: List<Long?>,
    categories: List<Category>,
    mangaCategoryPairs: List<Pair<Long, Int>>,
): Array<TriStateCheckBox.State> {
    if (mangaIds.isEmpty() || categories.isEmpty()) {
        return Array(categories.size) { TriStateCheckBox.State.UNCHECKED }
    }
    val categoryIdsByMangaId = HashMap<Long, MutableSet<Int>>()
    for ((mangaId, categoryId) in mangaCategoryPairs) {
        categoryIdsByMangaId.getOrPut(mangaId) { HashSet() }.add(categoryId)
    }
    val categoryCounts = HashMap<Int, Int>(categories.size)
    for (mangaId in mangaIds) {
        if (mangaId == null) continue
        val catIds = categoryIdsByMangaId[mangaId] ?: continue
        for (catId in catIds) {
            categoryCounts[catId] = (categoryCounts[catId] ?: 0) + 1
        }
    }
    val totalMangas = mangaIds.size
    return Array(categories.size) { index ->
        val catId = categories[index].id
        val count = if (catId != null) categoryCounts[catId] ?: 0 else 0
        when {
            count == totalMangas -> TriStateCheckBox.State.CHECKED
            count > 0 -> TriStateCheckBox.State.IGNORE
            else -> TriStateCheckBox.State.UNCHECKED
        }
    }
}

fun Manga.addOrRemoveToFavorites(
    db: DatabaseHelper,
    preferences: PreferencesHelper,
    view: View,
    activity: Activity,
    sourceManager: SourceManager,
    controller: Controller,
    checkForDupes: Boolean = true,
    onMangaAdded: (Pair<Long, Boolean>?) -> Unit,
    onMangaMoved: () -> Unit,
    onMangaDeleted: () -> Unit,
): Snackbar? {
    if (!favorite) {
        if (checkForDupes) {
            val duplicates = db.getDuplicateLibraryMangaItems(this, sourceManager)
            if (duplicates.isNotEmpty()) {
                showAddDuplicateDialog(
                    this,
                    duplicates,
                    activity,
                    db,
                    sourceManager,
                    controller,
                    addManga = {
                        addOrRemoveToFavorites(
                            db,
                            preferences,
                            view,
                            activity,
                            sourceManager,
                            controller,
                            false,
                            onMangaAdded,
                            onMangaMoved,
                            onMangaDeleted,
                        )
                    },
                    migrateManga = { source, faved ->
                        onMangaAdded(source to faved)
                    },
                )
                return null
            }
        }

        val categories = db.getCategories().executeAsBlocking()
        val defaultCategoryId = preferences.defaultCategory()
        val defaultCategory = categories.find { it.id == defaultCategoryId }
        val lastUsedCategories =
            Category.lastCategoriesAddedTo.mapNotNull { catId ->
                categories.find { it.id == catId }
            }
        when {
            defaultCategory != null -> {
                favorite = true
                date_added = Date().time
                autoAddTrack(db, onMangaMoved)
                db.insertManga(this).executeAsBlocking()
                val mc = MangaCategory.create(this, defaultCategory)
                db.setMangaCategories(listOf(mc), listOf(this))
                (activity as? MainActivity)?.showNotificationPermissionPrompt()
                onMangaMoved()
                return view.snack(activity.getString(R.string.added_to_, defaultCategory.name)) {
                    setAction(R.string.change) {
                        moveCategories(db, activity, onMangaMoved)
                    }
                }
            }
            defaultCategoryId == -2 &&
                (
                    lastUsedCategories.isNotEmpty() ||
                        Category.lastCategoriesAddedTo.firstOrNull() == 0
                ) -> { // last used category(s)
                favorite = true
                date_added = Date().time
                autoAddTrack(db, onMangaMoved)
                db.insertManga(this).executeAsBlocking()
                db.setMangaCategories(
                    lastUsedCategories.map { MangaCategory.create(this, it) },
                    listOf(this),
                )
                (activity as? MainActivity)?.showNotificationPermissionPrompt()
                onMangaMoved()
                return view.snack(
                    activity.getString(
                        R.string.added_to_,
                        when (lastUsedCategories.size) {
                            0 -> activity.getString(R.string.default_category).lowercase(Locale.ROOT)
                            1 -> lastUsedCategories.firstOrNull()?.name ?: ""
                            else ->
                                activity.resources.getQuantityString(
                                    R.plurals.category_plural,
                                    lastUsedCategories.size,
                                    lastUsedCategories.size,
                                )
                        },
                    ),
                ) {
                    setAction(R.string.change) {
                        moveCategories(db, activity, onMangaMoved)
                    }
                }
            }
            defaultCategoryId == 0 || categories.isEmpty() -> { // 'Default' or no category
                favorite = true
                date_added = Date().time
                autoAddTrack(db, onMangaMoved)
                db.insertManga(this).executeAsBlocking()
                db.setMangaCategories(emptyList(), listOf(this))
                onMangaMoved()
                (activity as? MainActivity)?.showNotificationPermissionPrompt()
                return if (categories.isNotEmpty()) {
                    view.snack(activity.getString(R.string.added_to_, activity.getString(R.string.default_value))) {
                        setAction(R.string.change) {
                            moveCategories(db, activity, onMangaMoved)
                        }
                    }
                } else {
                    view.snack(R.string.added_to_library)
                }
            }
            else -> { // Always ask
                showSetCategoriesSheet(db, activity, categories, onMangaAdded, onMangaMoved)
            }
        }
    } else {
        val lastAddedDate = date_added
        favorite = false
        date_added = 0
        db.insertManga(this).executeAsBlocking()
        onMangaMoved()
        return view.snack(view.context.getString(R.string.removed_from_library), Snackbar.LENGTH_INDEFINITE) {
            setAction(R.string.undo) {
                favorite = true
                date_added = lastAddedDate
                db.insertManga(this@addOrRemoveToFavorites).executeAsBlocking()
                onMangaMoved()
            }
            addCallback(
                object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                    override fun onDismissed(
                        transientBottomBar: Snackbar?,
                        event: Int,
                    ) {
                        super.onDismissed(transientBottomBar, event)
                        if (!favorite) {
                            onMangaDeleted()
                        }
                    }
                },
            )
        }
    }
    return null
}

private fun Manga.showSetCategoriesSheet(
    db: DatabaseHelper,
    activity: Activity,
    categories: List<Category>,
    onMangaAdded: (Pair<Long, Boolean>?) -> Unit,
    onMangaMoved: () -> Unit,
) {
    val categoriesForManga = db.getCategoriesForManga(this).executeAsBlocking()
    val ids = categoriesForManga.mapNotNull { it.id }.toTypedArray()

    SetCategoriesSheet(
        activity,
        this,
        categories.toMutableList(),
        ids,
        true,
    ) {
        (activity as? MainActivity)?.showNotificationPermissionPrompt()
        onMangaAdded(null)
        autoAddTrack(db, onMangaMoved)
    }.show()
}

private fun showAddDuplicateDialog(
    newManga: Manga,
    duplicates: List<DuplicateLibraryManga>,
    activity: Activity,
    db: DatabaseHelper,
    sourceManager: SourceManager,
    controller: Controller,
    addManga: () -> Unit,
    migrateManga: (Long, Boolean) -> Unit,
) {
    val componentActivity = activity as? ComponentActivity ?: return
    DuplicateMangaBottomSheet(
        activity = componentActivity,
        duplicates = duplicates,
        canMigrate = newManga.initialized,
        onOpenManga = { duplicate ->
            controller.router.pushController(
                MangaDetailsController(duplicate.manga)
                    .withFadeTransaction(),
            )
        },
        onAddAnyway = addManga,
        onMigrate = { duplicate ->
            if (!newManga.initialized) {
                activity.toast(R.string.must_view_details_before_migration, Toast.LENGTH_LONG)
                return@DuplicateMangaBottomSheet
            }
            showMigrationFlagsDialog(
                newManga = newManga,
                libraryManga = duplicate.manga,
                activity = activity,
                db = db,
                sourceManager = sourceManager,
                migrateManga = migrateManga,
            )
        },
    ).show()
}

private fun showMigrationFlagsDialog(
    newManga: Manga,
    libraryManga: Manga,
    activity: Activity,
    db: DatabaseHelper,
    sourceManager: SourceManager,
    migrateManga: (Long, Boolean) -> Unit,
) {
    val source = sourceManager.getOrStub(libraryManga.source)
    val migrationFlags = MigrationFlags.flags(libraryManga)
    val titles = migrationFlags.map { activity.getString(MigrationFlags.titleForFlag(it)) }.toTypedArray()

    fun runMigration(
        mDialog: DialogInterface,
        replace: Boolean,
    ) {
        val listView = (mDialog as AlertDialog).listView
        val enabled = titles.indices.map { listView.isItemChecked(it) }.toTypedArray()
        val flags =
            enabled.foldIndexed(0) { index, accumulated, checked ->
                accumulated or (if (checked) migrationFlags[index] else 0)
            }
        val enhancedServices = AppGraph.get().trackManager.services.filterIsInstance<EnhancedTrackService>()
        MigrationProcessAdapter.migrateMangaInternal(
            flags = flags,
            db = db,
            enhancedServices = enhancedServices,
            coverCache = AppGraph.get().coverCache,
            customMangaManager = AppGraph.get().customMangaManager,
            downloadManager = AppGraph.get().downloadManager,
            prevSource = source,
            source = sourceManager.getOrStub(newManga.source),
            prevManga = libraryManga,
            manga = newManga,
            replace = replace,
        )
        migrateManga(libraryManga.source, !replace)
    }

    activity
        .materialAlertDialog()
        .apply {
            setTitle(R.string.migration)
            setMultiChoiceItems(
                titles,
                migrationFlags.map { it != MigrationFlags.REMOVE_DOWNLOAD }.toBooleanArray(),
                null,
            )
            setPositiveButton(R.string.migrate) { mDialog, _ ->
                runMigration(mDialog, true)
            }
            setNegativeButton(R.string.copy) { mDialog, _ ->
                runMigration(mDialog, false)
            }
            setNeutralButton(android.R.string.cancel, null)
            setCancelable(true)
        }.show()
}

fun Manga.autoAddTrack(
    db: DatabaseHelper,
    onMangaMoved: () -> Unit,
) {
    val trackManager = AppGraph.get().trackManager
    val preferences = AppGraph.get().preferencesHelper
    val loggedServices = trackManager.services.filter { it.isLogged }
    val source = AppGraph.get().sourceManager.getOrStub(this.source)
    loggedServices
        .filterIsInstance<EnhancedTrackService>()
        .filter { it.accept(source) }
        .forEach { service ->
            launchIO {
                try {
                    val mangaId = this@autoAddTrack.id ?: return@launchIO
                    service.match(this@autoAddTrack)?.let { track ->
                        track.manga_id = mangaId
                        val boundTrack = (service as TrackService).bind(track)
                        boundTrack.manga_id = mangaId
                        db.insertTrack(boundTrack).executeAsBlocking()

                        syncChaptersWithTrackServiceTwoWay(
                            db,
                            db.getChapters(this@autoAddTrack).executeAsBlocking(),
                            boundTrack,
                            service as TrackService,
                        )
                        withUIContext {
                            onMangaMoved()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Could not match manga: ${this@autoAddTrack.title} with service $service")
                }
            }
        }
    if (trackers.isNotEmpty() && preferences.autoBindTrackers().get()) {
        launchIO {
            val boundCount = autoBindSourceTrackers(this@autoAddTrack, db, trackManager, preferences)
            if (boundCount > 0) {
                withUIContext {
                    onMangaMoved()
                }
            }
        }
    }
}

fun Context.mapStatus(status: Int): String =
    getString(
        when (status) {
            SManga.ONGOING -> R.string.ongoing
            SManga.COMPLETED -> R.string.completed
            SManga.LICENSED -> R.string.licensed
            SManga.PUBLISHING_FINISHED -> R.string.publishing_finished
            SManga.CANCELLED -> R.string.cancelled
            SManga.ON_HIATUS -> R.string.on_hiatus
            SManga.DROPPED -> R.string.dropped
            SManga.UPCOMING -> R.string.upcoming
            else -> R.string.unknown
        },
    )

fun Context.mapSeriesType(seriesType: Int): String =
    getString(
        when (seriesType) {
            Manga.TYPE_MANGA -> R.string.manga
            Manga.TYPE_MANHWA -> R.string.manhwa
            Manga.TYPE_MANHUA -> R.string.manhua
            Manga.TYPE_COMIC -> R.string.comic
            Manga.TYPE_WEBTOON -> R.string.webtoon
            else -> R.string.unknown
        },
    )
