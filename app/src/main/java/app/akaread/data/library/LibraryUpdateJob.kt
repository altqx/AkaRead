package app.akaread.data.library

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.WorkerParameters
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import app.akaread.R
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadJob
import app.akaread.data.download.DownloadManager
import app.akaread.data.notification.Notifications
import app.akaread.data.preference.DEVICE_BATTERY_NOT_LOW
import app.akaread.data.preference.DEVICE_CHARGING
import app.akaread.data.preference.DEVICE_NETWORK_NOT_METERED
import app.akaread.data.preference.DEVICE_ONLY_ON_WIFI
import app.akaread.data.preference.MANGA_HAS_UNREAD
import app.akaread.data.preference.MANGA_NON_COMPLETED
import app.akaread.data.preference.MANGA_NON_READ
import app.akaread.data.preference.MANGA_OUTSIDE_RELEASE_PERIOD
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.track.EnhancedTrackService
import app.akaread.data.track.TrackManager
import app.akaread.data.track.TrackService
import app.akaread.extension.ExtensionUpdateJob
import app.akaread.source.LocalSource
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.UnmeteredSource
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.util.chapter.isRestricted
import app.akaread.util.chapter.syncChaptersWithSource
import app.akaread.util.chapter.syncChaptersWithTrackServiceTwoWay
import app.akaread.util.filterNewChaptersForDownload
import app.akaread.util.manga.FetchInterval
import app.akaread.util.manga.MangaShortcutManager
import app.akaread.util.shouldDownloadNewChapters
import app.akaread.util.storage.getUriCompat
import app.akaread.util.system.connectivityManager
import app.akaread.util.system.createFileInCacheDir
import app.akaread.util.system.isConnectedToWifi
import app.akaread.util.system.localeContext
import app.akaread.util.system.tryToSetForeground
import app.akaread.util.system.withIOContext
import app.akaread.di.AppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import timber.log.Timber
import java.io.File
import java.lang.ref.WeakReference
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class LibraryUpdateJob(
    private val context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    private val db: DatabaseHelper = AppGraph.get().databaseHelper
    private val coverCache: CoverCache = AppGraph.get().coverCache
    private val sourceManager: SourceManager = AppGraph.get().sourceManager
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper
    private val downloadManager: DownloadManager = AppGraph.get().downloadManager
    private val trackManager: TrackManager = AppGraph.get().trackManager
    private val mangaShortcutManager: MangaShortcutManager = AppGraph.get().mangaShortcutManager
    private val customMangaManager: CustomMangaManager = AppGraph.get().customMangaManager

    private var extraDeferredJobs = mutableListOf<Deferred<Any>>()

    private val extraScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val notifierScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var resultNotificationJob: Job? = null

    private val mangaToUpdate = mutableListOf<LibraryManga>()

    private val mangaToUpdateMap = ConcurrentHashMap<Long, List<LibraryManga>>()

    private val categoryIds = mutableSetOf<Int>()

    // List containing new updates
    private val newUpdates = ConcurrentHashMap<LibraryManga, Array<Chapter>>()

    // List containing failed updates
    private val failedUpdates = ConcurrentHashMap<Manga, String?>()

    // List containing skipped updates
    private val skippedUpdates = ConcurrentHashMap<Manga, String?>()

    // IDs of manga whose details were already refreshed alongside their chapter update
    private val detailsRefreshedMangaIds = ConcurrentHashMap.newKeySet<Long>()

    val count = AtomicInteger(0)

    // Boolean to determine if user wants to automatically download new chapters.
    private val downloadNew: Boolean = preferences.downloadNewChapters().get()

    // Boolean to determine if DownloadManager has downloads
    private var hasDownloads = false

    private val requestSemaphore = Semaphore(25)

    // For updates delete removed chapters if not preference is set as well
    private val deleteRemoved by lazy { preferences.deleteRemovedChapters().get() != 1 }

    private val notifier = LibraryUpdateNotifier(context.localeContext, notifierScope)

    private lateinit var loggedServices: List<TrackService>

    override suspend fun doWork(): Result {
        if (tags.contains(WORK_NAME_AUTO)) {
            val preferences = AppGraph.get().preferencesHelper
            val restrictions = preferences.libraryUpdateDeviceRestriction().get()
            if (
                shouldRetryForNetworkRestrictions(
                    sdkInt = Build.VERSION.SDK_INT,
                    restrictions = restrictions,
                    isConnectedToWifi = { context.isConnectedToWifi() },
                    isActiveNetworkMetered = { context.connectivityManager.isActiveNetworkMetered },
                )
            ) {
                return Result.retry()
            }

            // Find a running manual worker. If exists, try again later
            if (instance != null) {
                return Result.retry()
            }
        }

        return withIOContext {
            instance = WeakReference(this@LibraryUpdateJob)
            try {
                Notifications.ensureChannelsCreated(context)
                if (!tryToSetForeground()) {
                    notifier.showInitialProgressNotification()
                }
                sourceManager.awaitLoaded()

                val target = inputData.getString(KEY_TARGET)?.let { Target.valueOf(it) } ?: Target.CHAPTERS

                if (target == Target.CHAPTERS) {
                    preferences.libraryUpdateLastTimestamp().set(Date().time)
                }

                val savedMangasSet = inputData.getLongArray(KEY_MANGAS)?.asList()?.plus(extraManga)?.toHashSet()
                extraManga = emptyList()

                val mangaList =
                    (
                        if (savedMangasSet != null) {
                            val mangas =
                                db
                                    .getLibraryMangas()
                                    .executeAsBlocking()
                                    .filter {
                                        it.id in savedMangasSet
                                    }.distinctBy { it.id }
                            val categoryId = inputData.getInt(KEY_CATEGORY, -1)
                            if (categoryId > -1) categoryIds.add(categoryId)
                            mangas
                        } else {
                            getMangaToUpdate()
                        }
                    ).sortedBy { it.title }

                launchTarget(target, mangaList)
                Result.success()
            } catch (e: Exception) {
                if (e is CancellationException) {
                    finishUpdates(true)
                    Result.success()
                } else {
                    Timber.e(e)
                    Result.failure()
                }
            } finally {
                if (instance?.get() === this@LibraryUpdateJob) {
                    instance = null
                }
                updateMutableFlow.tryEmit(null)
                extraScope.cancel()
                notifier.cancelProgressNotification()
                val pendingNotification = resultNotificationJob
                if (pendingNotification == null || pendingNotification.isCompleted) {
                    notifier.cancel()
                } else {
                    pendingNotification.invokeOnCompletion { notifier.cancel() }
                }
            }
        }
    }

    private suspend fun launchTarget(
        target: Target,
        mangaToAdd: List<LibraryManga>,
    ) {
        if (target == Target.CHAPTERS) {
            sendUpdate(STARTING_UPDATE_SOURCE)
        }
        when (target) {
            Target.CHAPTERS -> {
                updateChaptersJob(filterMangaToUpdate(mangaToAdd))
                populateMissingReleaseSchedules(mangaToAdd)
            }
            Target.DETAILS -> {
                updateDetails(mangaToAdd)
                populateMissingReleaseSchedules(mangaToAdd)
            }
            else -> updateTrackings(mangaToAdd)
        }
    }

    private fun populateMissingReleaseSchedules(mangaList: List<LibraryManga>) {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        mangaList.forEach { manga ->
            if (manga.id == null || !manga.favorite) return@forEach
            if (manga.next_update > 0L) return@forEach
            if (manga.update_strategy != UpdateStrategy.ALWAYS_UPDATE) return@forEach
            if (manga.status == SManga.COMPLETED) return@forEach
            val chapters = db.getChapters(manga).executeAsBlocking()
            if (chapters.isEmpty()) return@forEach
            val result =
                FetchInterval.calculate(
                    manga = manga,
                    chapters = chapters,
                    today = today,
                    zone = zone,
                    foundRelease = false,
                )
            if (result.fetchInterval != manga.fetch_interval || result.nextUpdate != manga.next_update) {
                manga.fetch_interval = result.fetchInterval
                manga.next_update = result.nextUpdate
                db.updateMangaFetchInterval(manga).executeAsBlocking()
            }
        }
    }

    private fun sendUpdate(mangaId: Long?) {
        updateMutableFlow.tryEmit(mangaId)
    }

    private suspend fun updateChaptersJob(mangaToAdd: List<LibraryManga>) {
        // Initialize the variables holding the progress of the updates.
        mangaToUpdate.addAll(mangaToAdd)
        val orderedGroups = orderLibraryUpdateGroups(mangaToAdd)
        orderedGroups.forEach { (source, list) ->
            mangaToUpdateMap[source] = list
        }
        orderedGroups.firstOrNull()?.second?.firstOrNull()?.let { firstManga ->
            notifier.showProgressNotification(firstManga, 0, mangaToAdd.size)
        }
        loggedServices = trackManager.services.filter { it.isLogged }
        // checkIfMassiveUpdate()
        coroutineScope {
            val list =
                orderedGroups.map { (source, _) ->
                    async {
                        try {
                            requestSemaphore.withPermit { updateMangaInSource(source) }
                        } catch (e: Exception) {
                            Timber.e(e)
                            false
                        }
                    }
                }
            val results = list.awaitAll()
            if (!hasDownloads) {
                hasDownloads = results.any { it }
            }
            finishUpdates()
        }
    }

    /**
     * Method that updates the details of the given list of manga. It's called in a background
     * thread, so it's safe to do heavy operations or network calls here.
     *
     * @param mangaToUpdate the list to update
     */
    private suspend fun updateDetails(mangaToUpdate: List<LibraryManga>) =
        coroutineScope {
            // Initialize the variables holding the progress of the updates.
            val count = AtomicInteger(0)
            val autoUpdateMangaTitles = preferences.autoUpdateMangaTitles().get()
            val asyncList =
                orderLibraryUpdateGroups(mangaToUpdate).map { (_, list) ->
                    async {
                        requestSemaphore.withPermit {
                            list.forEach { manga ->
                                ensureActive()
                                val source = sourceManager.get(manga.source) as? HttpSource ?: return@async
                                notifier.showProgressNotification(
                                    manga,
                                    count.andIncrement,
                                    mangaToUpdate.size,
                                )
                                ensureActive()
                                val networkManga =
                                    try {
                                        source
                                            .getMangaUpdate(
                                                manga.copy(),
                                                emptyList(),
                                                fetchDetails = true,
                                                fetchChapters = false,
                                            ).getManga()
                                    } catch (e: java.lang.Exception) {
                                        Timber.e(e)
                                        null
                                    }
                                if (networkManga != null) {
                                    applyMangaDetailsUpdate(manga, networkManga, autoUpdateMangaTitles)
                                }
                            }
                        }
                    }
                }
            asyncList.awaitAll()
            notifier.cancelProgressNotification()
        }

    /**
     * Applies a freshly fetched [networkManga] onto [manga], persists it, and warms the cover
     * cache. Shared by the dedicated details-refresh pass and the combined chapter+details
     * fetch for sources that override [HttpSource.overridesGetMangaUpdate].
     */
    private suspend fun applyMangaDetailsUpdate(
        manga: LibraryManga,
        networkManga: SManga,
        autoUpdateMangaTitles: Boolean = preferences.autoUpdateMangaTitles().get(),
    ) {
        val thumbnailUrl = manga.thumbnail_url
        val hasCustomTitle = !customMangaManager.getManga(manga)?.title.isNullOrBlank()
        val updateTitle =
            shouldUpdateMangaTitle(
                autoUpdateMangaTitles = autoUpdateMangaTitles,
                hasCustomTitle = hasCustomTitle,
                isFavorite = manga.favorite,
            )
        manga.copyFrom(networkManga, updateTitle = updateTitle)
        manga.initialized = true
        if (thumbnailUrl != manga.thumbnail_url) {
            coverCache.deleteFromCache(thumbnailUrl)
            // load new covers in background
            val request =
                ImageRequest
                    .Builder(context)
                    .data(manga)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .build()
            context.imageLoader.execute(request)
        } else {
            val request =
                ImageRequest
                    .Builder(context)
                    .data(manga)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .diskCachePolicy(CachePolicy.WRITE_ONLY)
                    .build()
            context.imageLoader.execute(request)
        }
        db.insertManga(manga).executeAsBlocking()
    }

    /**
     * Method that updates the metadata of the connected tracking services. It's called in a
     * background thread, so it's safe to do heavy operations or network calls here.
     */

    private suspend fun updateTrackings(mangaToUpdate: List<LibraryManga>) {
        // Initialize the variables holding the progress of the updates.
        var count = 0

        val loggedServices = trackManager.services.filter { it.isLogged }
        val twowaySyncTracking = preferences.twowaySyncTracking()

        mangaToUpdate.forEach { manga ->
            notifier.showProgressNotification(manga, count++, mangaToUpdate.size)

            val tracks = db.getTracks(manga).executeAsBlocking()

            tracks.forEach { track ->
                val service = trackManager.getService(track.sync_id)
                if (service != null && service in loggedServices) {
                    try {
                        val newTrack = service.refresh(track)
                        db.insertTrack(newTrack).executeAsBlocking()

                        if (service is EnhancedTrackService || twowaySyncTracking) {
                            syncChaptersWithTrackServiceTwoWay(db, db.getChapters(manga).executeAsBlocking(), track, service)
                            sendUpdate(manga.id)
                        }
                    } catch (e: Exception) {
                        Timber.e(e)
                    }
                }
            }
        }
        notifier.cancelProgressNotification()
    }

    private suspend fun finishUpdates(wasStopped: Boolean = false) {
        if (!wasStopped && !isStopped) {
            extraDeferredJobs.awaitAll()
        }
        if (newUpdates.isNotEmpty()) {
            val newChapterCount = newUpdates.values.sumOf { it.size }
            if (newChapterCount > 0) {
                val unseenPref = preferences.unseenUpdatesCount()
                unseenPref.set((unseenPref.get() + newChapterCount).coerceAtLeast(0))
            }
            resultNotificationJob = notifier.showResultNotification(newUpdates)
        }
        val shouldRunFollowUps = !wasStopped && !isStopped
        if (shouldRunFollowUps) {
            val remainingDetails =
                selectRemainingDetailsToRefresh(
                    autoUpdateMetadata = preferences.autoUpdateMetadata().get(),
                    refreshCoversToo = preferences.refreshCoversToo().get(),
                    updatedManga = mangaToUpdate.toList(),
                    mangaWithNewChapters = newUpdates.keys,
                    failedManga = failedUpdates.keys,
                    alreadyRefreshedIds = detailsRefreshedMangaIds,
                )
            if (remainingDetails.isNotEmpty()) {
                updateDetails(remainingDetails)
                notifier.cancelProgressNotification()
            }
        }
        if (newUpdates.isNotEmpty() && downloadNew && hasDownloads) {
            DownloadJob.start(if (shouldRunFollowUps) context else applicationContext, runExtensionUpdatesAfter)
            runExtensionUpdatesAfter = false
        }
        newUpdates.clear()
        detailsRefreshedMangaIds.clear()
        if (skippedUpdates.isNotEmpty() && Notifications.isNotificationChannelEnabled(context, Notifications.CHANNEL_LIBRARY_SKIPPED)) {
            val skippedFile =
                writeErrorFile(
                    skippedUpdates,
                    "skipped",
                    context.getString(R.string.learn_why) + " - " + LibraryUpdateNotifier.HELP_SKIPPED_URL,
                ).getUriCompat(context)
            notifier.showUpdateSkippedNotification(skippedUpdates.map { it.key.title }, skippedFile)
        }
        if (failedUpdates.isNotEmpty() && Notifications.isNotificationChannelEnabled(context, Notifications.CHANNEL_LIBRARY_ERROR)) {
            val errorFile = writeErrorFile(failedUpdates).getUriCompat(context)
            notifier.showUpdateErrorNotification(failedUpdates.map { "${it.value}: ${it.key.title}" }, errorFile)
        }
        mangaShortcutManager.updateShortcuts(context)
        failedUpdates.clear()
        notifier.cancelProgressNotification()
        if (runExtensionUpdatesAfter && !DownloadJob.isRunning(context)) {
            ExtensionUpdateJob.runJobAgain(context, NetworkType.CONNECTED)
            runExtensionUpdatesAfter = false
        }
    }

    private fun checkIfMassiveUpdate() {
        val largestSourceSize =
            mangaToUpdate
                .groupBy { it.source }
                .filterKeys { sourceManager.get(it) !is UnmeteredSource }
                .maxOfOrNull { it.value.size } ?: 0
        if (largestSourceSize > MANGA_PER_SOURCE_QUEUE_WARNING_THRESHOLD) {
            notifier.showQueueSizeWarningNotification()
        }
    }

    private suspend fun updateMangaInSource(source: Long): Boolean {
        val sourceMangas = mangaToUpdateMap[source] ?: return false
        var count = 0
        var hasDownloads = false
        val resolvedSource = sourceManager.get(source)
        if (resolvedSource == null) {
            val message = context.getString(R.string.source_not_installed)
            sourceMangas.forEach { failedUpdates[it] = message }
            mangaToUpdateMap[source] = emptyList()
            return false
        }
        if (resolvedSource is LocalSource) {
            while (count < sourceMangas.size) {
                val manga = sourceMangas[count]
                updateLocalMangaChapters(manga, this.count.andIncrement, resolvedSource)
                count++
            }
            mangaToUpdateMap[source] = emptyList()
            return false
        }
        val httpSource = resolvedSource as? HttpSource ?: return false
        val autoUpdateMetadata = preferences.autoUpdateMetadata().get()
        val refreshCoversToo = preferences.refreshCoversToo().get()
        val autoUpdateMangaTitles = preferences.autoUpdateMangaTitles().get()
        val twowaySyncTracking = preferences.twowaySyncTracking()
        val fetchDetails =
            shouldFetchDetailsDuringChapterUpdate(
                autoUpdateMetadata = autoUpdateMetadata,
                refreshCoversToo = refreshCoversToo,
                sourceOverridesGetMangaUpdate = httpSource.overridesGetMangaUpdate,
            )
        while (count < sourceMangas.size) {
            val manga = sourceMangas[count]
            val shouldDownload = manga.shouldDownloadNewChapters(db, preferences)
            if (updateMangaChapters(
                    manga,
                    this.count.andIncrement,
                    httpSource,
                    shouldDownload,
                    fetchDetails,
                    autoUpdateMangaTitles,
                    twowaySyncTracking,
                )
            ) {
                hasDownloads = true
            }
            count++
        }
        mangaToUpdateMap[source] = emptyList()
        return hasDownloads
    }

    private suspend fun updateLocalMangaChapters(
        manga: LibraryManga,
        progress: Int,
        source: LocalSource,
    ) = coroutineScope {
        try {
            ensureActive()
            notifier.showProgressNotification(manga, progress, mangaToUpdate.size)
            val fetchedChapters = source.getChapterList(manga)
            if (fetchedChapters.isNotEmpty()) {
                val newChapters = syncChaptersWithSource(db, fetchedChapters, manga, source)
                val accessibleNewChapters = newChapters.first.filterNot { it.isRestricted() }
                if (accessibleNewChapters.isNotEmpty()) {
                    newUpdates[manga] =
                        accessibleNewChapters.sortedBy { it.chapter_number }.toTypedArray()
                }
                if (newChapters.first.size + newChapters.second.size > 0) {
                    sendUpdate(manga.id)
                }
            }
        } catch (e: Exception) {
            if (e !is CancellationException) {
                failedUpdates[manga] = e.message
                Timber.e("Failed updating local manga: ${manga.title}: $e")
            }
        }
    }

    private suspend fun updateMangaChapters(
        manga: LibraryManga,
        progress: Int,
        source: HttpSource,
        shouldDownload: Boolean,
        fetchDetails: Boolean,
        autoUpdateMangaTitles: Boolean,
        twowaySyncTracking: Boolean,
    ): Boolean =
        coroutineScope {
            try {
                var hasDownloads = false
                ensureActive()
                notifier.showProgressNotification(manga, progress, mangaToUpdate.size)

                // Only worth combining with the details call if this source actually has its
                // own implementation of getMangaUpdate; otherwise it's still two separate
                // network calls under the hood, and refreshing details is better left to the
                // dedicated pass that runs once everything else has finished.
                val update =
                    source.getMangaUpdate(
                        if (fetchDetails) manga.copy() else manga,
                        emptyList(),
                        fetchDetails = fetchDetails,
                        fetchChapters = true,
                    )

                if (fetchDetails) {
                    applyMangaDetailsUpdate(manga, update.getManga(), autoUpdateMangaTitles)
                    manga.id?.let { detailsRefreshedMangaIds.add(it) }
                }

                val fetchedChapters = update.getChapters()

                if (fetchedChapters.isNotEmpty()) {
                    val newChapters = syncChaptersWithSource(db, fetchedChapters, manga, source)
                    if (newChapters.first.isNotEmpty()) {
                        if (shouldDownload) {
                            val chaptersToDownload =
                                manga.filterNewChaptersForDownload(
                                    newChapters.first.sortedBy { it.chapter_number },
                                    db,
                                    preferences,
                                )
                            if (chaptersToDownload.isNotEmpty()) {
                                downloadChapters(manga, chaptersToDownload)
                                hasDownloads = true
                            }
                        }
                        val accessibleNewChapters = newChapters.first.filterNot { it.isRestricted() }
                        if (accessibleNewChapters.isNotEmpty()) {
                            newUpdates[manga] =
                                accessibleNewChapters.sortedBy { it.chapter_number }.toTypedArray()
                        }
                    }
                    if (deleteRemoved && newChapters.second.isNotEmpty()) {
                        val removedChapters =
                            newChapters.second.filter {
                                downloadManager.isChapterDownloaded(it, manga) &&
                                    newChapters.first.none { newChapter ->
                                        newChapter.chapter_number == it.chapter_number && it.scanlator.isNullOrBlank()
                                    }
                            }
                        if (removedChapters.isNotEmpty()) {
                            downloadManager.deleteChapters(removedChapters, manga, source)
                        }
                    }
                    if (newChapters.first.size + newChapters.second.size > 0) {
                        sendUpdate(manga.id)
                    }
                }
                if (twowaySyncTracking) {
                    val tracks = db.getTracks(manga).executeAsBlocking()
                    tracks.forEach { track ->
                        val service = trackManager.getService(track.sync_id)
                        if (service != null && service in loggedServices) {
                            try {
                                val newTrack = service.refresh(track)
                                db.insertTrack(newTrack).executeAsBlocking()
                                syncChaptersWithTrackServiceTwoWay(db, db.getChapters(manga).executeAsBlocking(), track, service)
                                sendUpdate(manga.id)
                            } catch (e: Exception) {
                                Timber.e(e)
                            }
                        }
                    }
                }
                return@coroutineScope hasDownloads
            } catch (e: Exception) {
                if (e !is CancellationException) {
                    failedUpdates[manga] = e.message
                    Timber.e("Failed updating: ${manga.title}: $e")
                }
                return@coroutineScope false
            }
        }

    private fun downloadChapters(
        manga: Manga,
        chapters: List<Chapter>,
    ) {
        // We don't want to start downloading while the library is updating, because websites
        // may don't like it and they could ban the user.
        downloadManager.downloadChapters(manga, chapters, false)
    }

    private fun filterMangaToUpdate(mangaToAdd: List<LibraryManga>): List<LibraryManga> {
        val restrictions = preferences.libraryUpdateMangaRestriction().get()
        val fetchWindowUpperBound = FetchInterval.getWindow(LocalDate.now(), ZoneId.systemDefault()).last
        return mangaToAdd.filter { manga ->
            when {
                MANGA_NON_COMPLETED in restrictions && manga.status == SManga.COMPLETED -> {
                    skippedUpdates[manga] = context.getString(R.string.skipped_reason_completed)
                }
                MANGA_HAS_UNREAD in restrictions && manga.unread != 0 -> {
                    skippedUpdates[manga] = context.getString(R.string.skipped_reason_not_caught_up)
                }
                MANGA_NON_READ in restrictions && manga.totalChapters > 0 && !manga.hasRead -> {
                    skippedUpdates[manga] = context.getString(R.string.skipped_reason_not_started)
                }
                MANGA_OUTSIDE_RELEASE_PERIOD in restrictions &&
                    FetchInterval.isOutsideReleasePeriod(manga.next_update, fetchWindowUpperBound) -> {
                    skippedUpdates[manga] = context.getString(R.string.skipped_reason_not_in_release_period)
                }
                manga.update_strategy != UpdateStrategy.ALWAYS_UPDATE -> {
                    skippedUpdates[manga] = context.getString(R.string.skipped_reason_not_always_update)
                }
                else -> {
                    return@filter true
                }
            }
            return@filter false
        }
    }

    private fun getMangaToUpdate(): List<LibraryManga> {
        val categoryId = inputData.getInt(KEY_CATEGORY, -1)
        return getMangaToUpdate(categoryId)
    }

    /**
     * Returns the list of manga to be updated.
     *
     * @param categoryId the category to update
     * @return a list of manga to update
     */
    private fun getMangaToUpdate(categoryId: Int): List<LibraryManga> {
        val libraryManga = db.getLibraryMangas().executeAsBlocking()

        val listToUpdate =
            if (categoryId != -1) {
                categoryIds.add(categoryId)
                libraryManga.filter { it.category == categoryId }
            } else {
                val categoriesToUpdate =
                    preferences.libraryUpdateCategories().get().map(String::toInt)
                if (categoriesToUpdate.isNotEmpty()) {
                    categoryIds.addAll(categoriesToUpdate)
                    libraryManga.filter { it.category in categoriesToUpdate }.distinctBy { it.id }
                } else {
                    categoryIds.addAll(db.getCategories().executeAsBlocking().mapNotNull { it.id } + 0)
                    libraryManga.distinctBy { it.id }
                }
            }

        val categoriesToExclude =
            preferences.libraryUpdateCategoriesExclude().get().map(String::toInt)
        val listToExclude =
            if (categoriesToExclude.isNotEmpty() && categoryId == -1) {
                libraryManga.filter { it.category in categoriesToExclude }.toSet()
            } else {
                emptySet()
            }

        return listToUpdate.minus(listToExclude)
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = notifier.buildProgressNotification()
        val id = Notifications.ID_LIBRARY_PROGRESS
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification)
        }
    }

    /**
     * Writes basic file of update errors to cache dir.
     */
    private fun writeErrorFile(
        errors: Map<Manga, String?>,
        fileName: String = "errors",
        additionalInfo: String? = null,
    ): File {
        try {
            if (errors.isNotEmpty()) {
                val file = context.createFileInCacheDir("akaread_update_$fileName.txt")
                file.bufferedWriter().use { out ->
                    additionalInfo?.let { out.write("$it\n\n") }
                    // Error file format:
                    // ! Error
                    //   # Source
                    //     - Manga
                    errors.toList().groupBy({ it.second }, { it.first }).forEach { (error, mangas) ->
                        out.write("! ${error}\n")
                        mangas.groupBy { it.source }.forEach { (srcId, mangas) ->
                            val source = sourceManager.getOrStub(srcId)
                            out.write("  # $source\n")
                            mangas.forEach {
                                out.write("    - ${it.title}\n")
                            }
                        }
                    }
                }
                return file
            }
        } catch (e: Exception) {
            // Empty
        }
        return File("")
    }

    private fun addMangaToQueue(
        categoryId: Int,
        manga: List<LibraryManga>,
    ) {
        val mangas = filterMangaToUpdate(manga).sortedBy { it.title }
        categoryIds.add(categoryId)
        addManga(mangas)
    }

    private fun addCategory(categoryId: Int) {
        val mangas = filterMangaToUpdate(getMangaToUpdate(categoryId)).sortedBy { it.title }
        categoryIds.add(categoryId)
        addManga(mangas)
    }

    private fun addManga(mangaToAdd: List<LibraryManga>) {
        val distinctManga = mangaToAdd.filter { it !in mangaToUpdate }
        mangaToUpdate.addAll(distinctManga)
        // checkIfMassiveUpdate()
        distinctManga.groupBy { it.source }.forEach {
            // if added queue items is a new source not in the async list or an async list has
            // finished running
            if (mangaToUpdateMap[it.key].isNullOrEmpty()) {
                mangaToUpdateMap[it.key] = it.value
                extraScope.launch {
                    extraDeferredJobs.add(
                        async(Dispatchers.IO) {
                            val hasDLs =
                                try {
                                    requestSemaphore.withPermit { updateMangaInSource(it.key) }
                                } catch (e: Exception) {
                                    false
                                }
                            if (!hasDownloads) {
                                hasDownloads = hasDLs
                            }
                        },
                    )
                }
            } else {
                val list = mangaToUpdateMap[it.key] ?: emptyList()
                mangaToUpdateMap[it.key] = (list + it.value)
            }
        }
    }

    enum class Target {
        CHAPTERS, // Manga chapters

        DETAILS, // Manga metadata

        TRACKING, // Tracking metadata
    }

    companion object {
        private const val TAG = "LibraryUpdate"
        private const val WORK_NAME_AUTO = "LibraryUpdate-auto"
        private const val WORK_NAME_MANUAL = "LibraryUpdate-manual"

        private const val ERROR_LOG_HELP_URL = "https://mihon.app/docs/guides/troubleshooting/"

        private const val MANGA_PER_SOURCE_QUEUE_WARNING_THRESHOLD = 60

        /**
         * Key for category to update.
         */
        private const val KEY_CATEGORY = "category"
        const val STARTING_UPDATE_SOURCE = -5L

        /**
         * Key that defines what should be updated.
         */
        private const val KEY_TARGET = "target"

        private const val KEY_MANGAS = "mangas"

        private var instance: WeakReference<LibraryUpdateJob>? = null

        private var extraManga = emptyList<Long>()

        val updateMutableFlow =
            MutableSharedFlow<Long?>(
                extraBufferCapacity = 10,
                onBufferOverflow = BufferOverflow.DROP_OLDEST,
            )
        val updateFlow = updateMutableFlow.asSharedFlow()

        private var runExtensionUpdatesAfter = false

        fun runExtensionUpdatesAfterJob() {
            runExtensionUpdatesAfter = true
        }

        fun setupTask(
            context: Context,
            prefInterval: Int? = null,
        ) {
            val preferences = AppGraph.get().preferencesHelper
            val interval = prefInterval ?: preferences.libraryUpdateInterval().get()
            if (interval > 0) {
                val restrictions = preferences.libraryUpdateDeviceRestriction().get()
                val spec = resolveLibraryUpdateConstraints(restrictions)
                val networkRequest =
                    NetworkRequest
                        .Builder()
                        .apply {
                            addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                            if (spec.requireWifi) {
                                addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                            }
                            if (spec.requireUnmetered) {
                                addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                            }
                        }.build()

                val constraints =
                    Constraints
                        .Builder()
                        // WorkManager applies networkRequest on API 28+ and falls back to networkType on older APIs.
                        .setRequiredNetworkRequest(networkRequest, spec.fallbackNetworkType)
                        .setRequiresCharging(spec.requiresCharging)
                        .setRequiresBatteryNotLow(spec.requiresBatteryNotLow)
                        .build()

                val request =
                    PeriodicWorkRequestBuilder<LibraryUpdateJob>(
                        interval.toLong(),
                        TimeUnit.HOURS,
                        10,
                        TimeUnit.MINUTES,
                    ).addTag(TAG)
                        .addTag(WORK_NAME_AUTO)
                        .setConstraints(constraints)
                        .build()

                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK_NAME_AUTO,
                    ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
                    request,
                )
            } else {
                WorkManager.getInstance(context).cancelAllWorkByTag(WORK_NAME_AUTO)
            }
        }

        fun cancelAllWorks(context: Context) {
            WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
        }

        fun isRunning(context: Context): Boolean {
            val list = WorkManager.getInstance(context).getWorkInfosByTag(TAG).get()
            return list.any { it.state == WorkInfo.State.RUNNING }
        }

        fun categoryInQueue(id: Int?) = instance?.get()?.categoryIds?.contains(id) ?: false

        fun startNow(
            context: Context,
            category: Category? = null,
            target: Target = Target.CHAPTERS,
            mangaToUse: List<LibraryManga>? = null,
        ): Boolean {
            if (mangaToUse != null && mangaToUse.isEmpty()) {
                return false
            }

            if (isRunning(context)) {
                if (target == Target.CHAPTERS) {
                    category?.id?.let {
                        if (mangaToUse != null) {
                            instance?.get()?.addMangaToQueue(it, mangaToUse)
                        } else {
                            instance?.get()?.addCategory(it)
                        }
                    }
                }
                // Already running either as a scheduled or manual job
                return false
            }

            val builder = Data.Builder()
            builder.putString(KEY_TARGET, target.name)
            category?.id?.let { id ->
                builder.putInt(KEY_CATEGORY, id)
                if (mangaToUse != null) {
                    builder.putLongArray(
                        KEY_MANGAS,
                        mangaToUse.firstOrNull()?.id?.let { longArrayOf(it) } ?: longArrayOf(),
                    )
                    extraManga = mangaToUse.drop(1).mapNotNull { it.id }
                }
            }
            val inputData = builder.build()
            val request =
                OneTimeWorkRequestBuilder<LibraryUpdateJob>()
                    .addTag(TAG)
                    .addTag(WORK_NAME_MANUAL)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setInputData(inputData)
                    .build()
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(WORK_NAME_MANUAL, ExistingWorkPolicy.REPLACE, request)

            return true
        }

        fun stop(context: Context) {
            val wm = WorkManager.getInstance(context)
            val workQuery =
                WorkQuery.Builder
                    .fromTags(listOf(TAG))
                    .addStates(listOf(WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED))
                    .build()
            wm
                .getWorkInfos(workQuery)
                .get()
                // Should only return one work but just in case
                .forEach {
                    wm.cancelWorkById(it.id)

                    // Re-enqueue cancelled scheduled work
                    if (it.tags.contains(WORK_NAME_AUTO)) {
                        setupTask(context)
                    }
                }
        }
    }
}

internal data class LibraryUpdateConstraintSpec(
    val fallbackNetworkType: NetworkType,
    val requireWifi: Boolean,
    val requireUnmetered: Boolean,
    val requiresCharging: Boolean,
    val requiresBatteryNotLow: Boolean,
)

internal fun resolveLibraryUpdateConstraints(restrictions: Set<String>): LibraryUpdateConstraintSpec =
    LibraryUpdateConstraintSpec(
        fallbackNetworkType =
            if (DEVICE_NETWORK_NOT_METERED in restrictions) {
                NetworkType.UNMETERED
            } else {
                NetworkType.CONNECTED
            },
        requireWifi = DEVICE_ONLY_ON_WIFI in restrictions,
        requireUnmetered = DEVICE_NETWORK_NOT_METERED in restrictions,
        requiresCharging = DEVICE_CHARGING in restrictions,
        requiresBatteryNotLow = DEVICE_BATTERY_NOT_LOW in restrictions,
    )

internal fun shouldRetryForNetworkRestrictions(
    sdkInt: Int,
    restrictions: Set<String>,
    isConnectedToWifi: () -> Boolean,
    isActiveNetworkMetered: () -> Boolean,
): Boolean {
    if (sdkInt >= Build.VERSION_CODES.P) return false
    if (DEVICE_ONLY_ON_WIFI in restrictions && !isConnectedToWifi()) return true
    if (DEVICE_NETWORK_NOT_METERED in restrictions && isActiveNetworkMetered()) return true
    return false
}

internal fun <T : Manga> orderLibraryUpdateGroups(mangaList: List<T>): List<Pair<Long, List<T>>> =
    mangaList
        .groupBy { it.source }
        .entries
        .sortedByDescending { it.value.size }
        .map { it.key to it.value }

internal fun shouldFetchDetailsDuringChapterUpdate(
    autoUpdateMetadata: Boolean,
    refreshCoversToo: Boolean,
    sourceOverridesGetMangaUpdate: Boolean,
): Boolean = (autoUpdateMetadata || refreshCoversToo) && sourceOverridesGetMangaUpdate

internal fun <T : Manga> selectRemainingDetailsToRefresh(
    autoUpdateMetadata: Boolean,
    refreshCoversToo: Boolean,
    updatedManga: List<T>,
    mangaWithNewChapters: Collection<T>,
    failedManga: Set<Manga>,
    alreadyRefreshedIds: Set<Long>,
): List<T> {
    val candidates =
        when {
            autoUpdateMetadata -> updatedManga.filterNot { it in failedManga }
            refreshCoversToo -> mangaWithNewChapters.toList()
            else -> emptyList()
        }
    return candidates.filterNot { it.id?.let(alreadyRefreshedIds::contains) == true }
}

internal fun shouldUpdateMangaTitle(
    autoUpdateMangaTitles: Boolean,
    hasCustomTitle: Boolean,
    isFavorite: Boolean,
): Boolean = !hasCustomTitle && (!isFavorite || autoUpdateMangaTitles)
