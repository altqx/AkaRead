package app.akaread.data.library

import android.content.Context
import android.content.pm.ServiceInfo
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
import app.akaread.data.database.models.MangaImpl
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
import app.akaread.data.track.autoBindSourceTrackers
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
import app.akaread.util.system.DataSyncTimeoutGuard
import app.akaread.util.system.connectivityManager
import app.akaread.util.system.createFileInCacheDir
import app.akaread.util.system.isConnectedToWifi
import app.akaread.util.system.localeContext
import app.akaread.util.system.tryToSetForeground
import app.akaread.util.system.wasStoppedByDataSyncTimeout
import app.akaread.util.system.withIOContext
import app.akaread.di.AppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.lang.ref.WeakReference
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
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
    private val updateErrorTriageStore: UpdateErrorTriageStore = AppGraph.get().updateErrorTriageStore

    private val queueLock = Any()

    private val extraDeferredJobs = ConcurrentLinkedQueue<Deferred<Boolean>>()

    private val extraScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val notifierScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var resultNotificationJob: Job? = null
    private var statusNotificationJob: Job? = null

    private val mangaToUpdate = mutableListOf<LibraryManga>()

    private val totalToUpdate = AtomicInteger(0)

    private val mangaToUpdateMap = ConcurrentHashMap<Long, ConcurrentLinkedQueue<LibraryManga>>()

    private val activeSources = ConcurrentHashMap.newKeySet<Long>()

    private val categoryIds = ConcurrentHashMap.newKeySet<Int>()

    private val newUpdates = ConcurrentHashMap<LibraryManga, Array<Chapter>>()

    private val statusAlerts = ConcurrentHashMap<Long, Pair<LibraryManga, MutableList<LibraryStatusAlert>>>()

    private val failedUpdates = ConcurrentHashMap<Manga, String>()

    private val skippedUpdates = ConcurrentHashMap<Manga, String>()

    private val detailsRefreshedMangaIds = ConcurrentHashMap.newKeySet<Long>()

    val count = AtomicInteger(0)

    private val downloadNew: Boolean = preferences.downloadNewChapters().get()

    private val hasDownloads = AtomicBoolean(false)

    private var timeoutGuard = DataSyncTimeoutGuard()

    private val stoppedByTimeout = AtomicBoolean(false)

    private val requestSemaphore = Semaphore(25)

    // For updates delete removed chapters if not preference is set as well
    private val deleteRemoved by lazy { preferences.deleteRemovedChapters().get() != 1 }

    private val notifier = LibraryUpdateNotifier(context.localeContext, notifierScope)

    private lateinit var loggedServices: List<TrackService>

    override suspend fun doWork(): Result {
        val isAutoUpdate = tags.contains(WORK_NAME_AUTO)
        if (isAutoUpdate) {
            val preferences = AppGraph.get().preferencesHelper
            val restrictions = preferences.libraryUpdateDeviceRestriction().get()
            if (
                shouldRetryForNetworkRestrictions(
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

        instance = WeakReference(this@LibraryUpdateJob)
        _isRunningFlow.value = true
        return try {
            withIOContext {
                timeoutGuard = DataSyncTimeoutGuard()
                stoppedByTimeout.set(false)
                try {
                    Notifications.ensureChannelsCreated(context)
                    if (!tryToSetForeground()) {
                        notifier.showInitialProgressNotification()
                    }
                    sourceManager.awaitLoaded()

                    val target = inputData.getString(KEY_TARGET)?.let { Target.valueOf(it) } ?: Target.CHAPTERS
                    val ignoreRestrictions = inputData.getBoolean(KEY_IGNORE_RESTRICTIONS, false)
                    val categoryId = inputData.getInt(KEY_CATEGORY, -1)

                    val savedMangasSet =
                        inputData.getLongArray(KEY_MANGAS)?.let { initialIds ->
                            val extraMangaSnapshot =
                                synchronized(extraMangaLock) {
                                    extraManga.also { extraManga = emptyList() }
                                }
                            initialIds.asList().plus(extraMangaSnapshot).toHashSet()
                        }

                    if (target == Target.CHAPTERS && savedMangasSet == null && categoryId == -1) {
                        preferences.libraryUpdateLastTimestamp().set(Date().time)
                    }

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
                                if (categoryId > -1) categoryIds.add(categoryId)
                                mangas
                            } else {
                                getMangaToUpdate()
                            }
                        ).sortedBy { it.title }

                    launchTarget(target, mangaList, isAutoUpdate = isAutoUpdate, ignoreRestrictions = ignoreRestrictions)
                    Result.success()
                } catch (e: CancellationException) {
                    if (wasStoppedByDataSyncTimeout()) {
                        Timber.w("LibraryUpdateJob stopped due to dataSync foreground service timeout")
                    }
                    withContext(NonCancellable) {
                        finishUpdates(true)
                    }
                    throw e
                } catch (e: Exception) {
                    Timber.e(e)
                    Result.failure()
                }
            }
        } finally {
            if (instance?.get() === this@LibraryUpdateJob) {
                instance = null
                _isRunningFlow.value = false
            }
            updateMutableFlow.tryEmit(null)
            extraScope.cancel()
            notifier.cancelProgressNotification()
            val pendingJobs = listOfNotNull(resultNotificationJob, statusNotificationJob).filterNot { it.isCompleted }
            if (pendingJobs.isEmpty()) {
                notifier.cancel()
            } else {
                val remaining = AtomicInteger(pendingJobs.size)
                pendingJobs.forEach { job ->
                    job.invokeOnCompletion {
                        if (remaining.decrementAndGet() == 0) {
                            notifier.cancel()
                        }
                    }
                }
            }
        }
    }

    private suspend fun launchTarget(
        target: Target,
        mangaToAdd: List<LibraryManga>,
        isAutoUpdate: Boolean = false,
        ignoreRestrictions: Boolean = false,
    ) {
        if (target == Target.CHAPTERS) {
            sendUpdate(STARTING_UPDATE_SOURCE)
        }
        when (target) {
            Target.CHAPTERS -> {
                updateChaptersJob(
                    filterMangaToUpdate(
                        mangaToAdd = mangaToAdd,
                        isAutoUpdate = isAutoUpdate,
                        ignoreRestrictions = ignoreRestrictions,
                    ),
                )
                syncReleaseSchedules(mangaToAdd)
            }
            Target.DETAILS -> {
                updateDetails(mangaToAdd)
                emitStatusAlertNotifications()
                syncReleaseSchedules(mangaToAdd)
            }
            else -> updateTrackings(mangaToAdd)
        }
    }

    private fun hasReachedDataSyncTimeout(): Boolean {
        if (timeoutGuard.isExceeded()) {
            if (stoppedByTimeout.compareAndSet(false, true)) {
                Timber.w("LibraryUpdateJob reached dataSync foreground service soft limit; stopping gracefully")
            }
            return true
        }
        return false
    }

    private fun syncReleaseSchedules(mangaList: List<LibraryManga>) {
        if (isStopped || hasReachedDataSyncTimeout()) return
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        for (manga in mangaList) {
            if (isStopped || hasReachedDataSyncTimeout()) break
            if (!FetchInterval.shouldReconcileSchedule(manga)) continue
            val chapters = db.getChapters(manga).executeAsBlocking()
            if (chapters.isEmpty()) continue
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
        val fetchWindowUpperBound = FetchInterval.getWindow(LocalDate.now(), ZoneId.systemDefault()).last
        val orderedGroups = orderLibraryUpdateGroups(mangaToAdd, fetchWindowUpperBound)
        synchronized(queueLock) {
            mangaToUpdate.addAll(mangaToAdd)
            totalToUpdate.set(mangaToUpdate.size)
            orderedGroups.forEach { (source, list) ->
                val queue = mangaToUpdateMap.computeIfAbsent(source) { ConcurrentLinkedQueue() }
                queue.addAll(list)
                activeSources.add(source)
            }
        }
        orderedGroups.firstOrNull()?.second?.firstOrNull()?.let { firstManga ->
            notifier.showProgressNotification(firstManga, 0, totalToUpdate.get())
        }
        loggedServices = trackManager.services.filter { it.isLogged }
        coroutineScope {
            val list =
                orderedGroups.map { (source, _) ->
                    async {
                        try {
                            requestSemaphore.withPermit { drainSourceQueue(source) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Timber.e(e)
                            false
                        }
                    }
                }
            val results = list.awaitAll()
            if (results.any { it }) {
                hasDownloads.set(true)
            }
            finishUpdates(wasStopped = isStopped || stoppedByTimeout.get())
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
            val count = AtomicInteger(0)
            val autoUpdateMangaTitles = preferences.autoUpdateMangaTitles().get()
            val asyncList =
                orderLibraryUpdateGroups(mangaToUpdate).map { (_, list) ->
                    async {
                        requestSemaphore.withPermit {
                            for (manga in list) {
                                ensureActive()
                                if (isStopped || hasReachedDataSyncTimeout()) break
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
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: VirtualMachineError) {
                                        throw e
                                    } catch (e: Throwable) {
                                        Timber.e(e)
                                        null
                                    }
                                if (networkManga != null) {
                                    val previousStatus = applyMangaDetailsUpdate(manga, networkManga, autoUpdateMangaTitles)
                                    recordStatusAlerts(
                                        manga = manga,
                                        previousStatus = previousStatus,
                                        newStatus = manga.status,
                                        newChaptersCount = 0,
                                        previousLatestUploadMs = null,
                                    )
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
    ): Int {
        val mangaId = manga.id
        val oldThumbnailUrl = manga.thumbnail_url
        val hasCustomTitle = !customMangaManager.getManga(manga)?.title.isNullOrBlank()
        var previousStatus = manga.status
        var updatedThumbnailUrl: String? = null
        var targetManga: Manga = manga
        db.inTransaction {
            val latest = mangaId?.let { db.getManga(it).executeAsBlocking() } ?: manga
            previousStatus = latest.status
            val updateTitle =
                shouldUpdateMangaTitle(
                    autoUpdateMangaTitles = autoUpdateMangaTitles,
                    hasCustomTitle = hasCustomTitle,
                    isFavorite = latest.favorite,
                )
            if (latest is MangaImpl) {
                latest.copyFrom(networkManga, updateTitle = updateTitle)
            } else {
                latest.copyFrom(networkManga)
            }
            latest.initialized = true
            db.insertManga(latest).executeAsBlocking()
            if (manga is MangaImpl) {
                manga.copyFrom(networkManga, updateTitle = updateTitle)
            } else {
                manga.copyFrom(networkManga)
            }
            manga.initialized = true
            updatedThumbnailUrl = latest.thumbnail_url
            targetManga = latest
        }
        if (oldThumbnailUrl != updatedThumbnailUrl) {
            coverCache.deleteFromCache(oldThumbnailUrl)
            val request =
                ImageRequest
                    .Builder(context)
                    .data(targetManga)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .build()
            context.imageLoader.execute(request)
        } else if (
            !shouldSkipUnchangedCoverRefresh(
                oldThumbnailUrl = oldThumbnailUrl,
                updatedThumbnailUrl = updatedThumbnailUrl,
                cachedCoverFile = coverCache.getCoverFile(targetManga),
            )
        ) {
            val request =
                ImageRequest
                    .Builder(context)
                    .data(targetManga)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .diskCachePolicy(CachePolicy.WRITE_ONLY)
                    .build()
            context.imageLoader.execute(request)
        }
        if (targetManga.favorite && targetManga.trackers.isNotEmpty()) {
            try {
                autoBindSourceTrackers(
                    manga = targetManga,
                    db = db,
                    trackManager = trackManager,
                    preferences = preferences,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: VirtualMachineError) {
                throw e
            } catch (t: Throwable) {
                Timber.w(t, "Failed to auto-bind trackers during library update for %s", targetManga.title)
            }
        }
        return previousStatus
    }

    /**
     * Method that updates the metadata of the connected tracking services. It's called in a
     * background thread, so it's safe to do heavy operations or network calls here.
     */
    private suspend fun updateTrackings(mangaToUpdate: List<LibraryManga>) {
        val loggedServicesById = trackManager.services.filter { it.isLogged }.associateBy { it.id }
        if (loggedServicesById.isEmpty() || mangaToUpdate.isEmpty()) {
            notifier.cancelProgressNotification()
            return
        }
        val twowaySyncTracking = preferences.twowaySyncTracking()
        val tracksByMangaId = db.getTracks().executeAsBlocking().groupBy { it.manga_id }
        val trackedItems =
            mangaToUpdate.mapNotNull { manga ->
                val tracks =
                    manga.id
                        ?.let { tracksByMangaId[it] }
                        .orEmpty()
                        .filter { it.sync_id in loggedServicesById }
                if (tracks.isEmpty()) null else manga to tracks
            }
        if (trackedItems.isEmpty()) {
            notifier.cancelProgressNotification()
            return
        }

        val progressCount = AtomicInteger(0)
        val totalTracks = trackedItems.sumOf { it.second.size }
        val mangaMutexes = ConcurrentHashMap<Long, Mutex>()

        executeBoundedTrackerSync(
            items = trackedItems,
            serviceIdOf = { it.sync_id },
            maxConcurrentPerService = TRACKER_CONCURRENCY_PER_SERVICE,
            isCancelledOrStopped = { isStopped || hasReachedDataSyncTimeout() },
            onTrackStart = { manga, _ ->
                notifier.showProgressNotification(manga, progressCount.getAndIncrement(), totalTracks)
            },
            onTrackRefresh = { manga, track ->
                val service = loggedServicesById[track.sync_id] ?: return@executeBoundedTrackerSync
                try {
                    val newTrack = service.refresh(track)
                    val writeBlock: () -> Unit = {
                        db.insertTrack(newTrack).executeAsBlocking()
                        if (service is EnhancedTrackService || twowaySyncTracking) {
                            syncChaptersWithTrackServiceTwoWay(
                                db,
                                db.getChapters(manga).executeAsBlocking(),
                                newTrack,
                                service,
                            )
                            sendUpdate(manga.id)
                        }
                    }
                    val mangaId = manga.id
                    if (mangaId != null && (tracksByMangaId[mangaId]?.size ?: 0) > 1) {
                        mangaMutexes.computeIfAbsent(mangaId) { Mutex() }.withLock { writeBlock() }
                    } else {
                        writeBlock()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e)
                }
            },
        )
        notifier.cancelProgressNotification()
    }

    private suspend fun finishUpdates(wasStopped: Boolean = false) {
        if (!wasStopped && !isStopped) {
            while (true) {
                val batch = mutableListOf<Deferred<Boolean>>()
                while (true) {
                    val deferred = extraDeferredJobs.poll() ?: break
                    batch.add(deferred)
                }
                if (batch.isEmpty()) break
                if (batch.awaitAll().any { it }) {
                    hasDownloads.set(true)
                }
            }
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
            val updatedSnapshot = synchronized(queueLock) { mangaToUpdate.toList() }
            val remainingDetails =
                selectRemainingDetailsToRefresh(
                    autoUpdateMetadata = preferences.autoUpdateMetadata().get(),
                    refreshCoversToo = preferences.refreshCoversToo().get(),
                    updatedManga = updatedSnapshot,
                    mangaWithNewChapters = newUpdates.keys,
                    failedManga = failedUpdates.keys,
                    alreadyRefreshedIds = detailsRefreshedMangaIds,
                )
            if (remainingDetails.isNotEmpty()) {
                updateDetails(remainingDetails)
                notifier.cancelProgressNotification()
            }
        }
        emitStatusAlertNotifications()
        if (newUpdates.isNotEmpty() && downloadNew && hasDownloads.get()) {
            DownloadJob.start(if (shouldRunFollowUps) context else applicationContext, runExtensionUpdatesAfter)
            runExtensionUpdatesAfter = false
        }
        newUpdates.clear()
        detailsRefreshedMangaIds.clear()
        if (skippedUpdates.isNotEmpty() && Notifications.isNotificationChannelEnabled(context, Notifications.CHANNEL_LIBRARY_SKIPPED)) {
            val skippedUri =
                writeErrorFile(
                    skippedUpdates,
                    "skipped",
                    context.getString(R.string.learn_why) + " - " + LibraryUpdateNotifier.HELP_SKIPPED_URL,
                )?.let { runCatching { it.getUriCompat(context) }.getOrNull() }
            if (skippedUri != null) {
                notifier.showUpdateSkippedNotification(skippedUpdates.map { it.key.title }, skippedUri)
            }
        }
        if (failedUpdates.isNotEmpty() && Notifications.isNotificationChannelEnabled(context, Notifications.CHANNEL_LIBRARY_ERROR)) {
            val errorUri =
                writeErrorFile(failedUpdates)?.let { runCatching { it.getUriCompat(context) }.getOrNull() }
            if (errorUri != null) {
                notifier.showUpdateErrorNotification(failedUpdates.map { "${it.value}: ${it.key.title}" }, errorUri)
            }
        }
        mangaShortcutManager.updateShortcuts(context)
        failedUpdates.clear()
        skippedUpdates.clear()
        notifier.cancelProgressNotification()
        if (runExtensionUpdatesAfter && !DownloadJob.isRunning(context)) {
            ExtensionUpdateJob.runJobAgain(context, NetworkType.CONNECTED)
            runExtensionUpdatesAfter = false
        }
    }

    private fun checkIfMassiveUpdate() {
        val largestSourceSize =
            synchronized(queueLock) { mangaToUpdate.toList() }
                .groupBy { it.source }
                .filterKeys { sourceManager.get(it) !is UnmeteredSource }
                .maxOfOrNull { it.value.size } ?: 0
        if (largestSourceSize > MANGA_PER_SOURCE_QUEUE_WARNING_THRESHOLD) {
            notifier.showQueueSizeWarningNotification()
        }
    }

    private suspend fun drainSourceQueue(source: Long): Boolean {
        var sourceHasDownloads = false
        while (!isStopped && !hasReachedDataSyncTimeout()) {
            if (updateMangaInSource(source)) {
                sourceHasDownloads = true
            }
            if (isStopped || hasReachedDataSyncTimeout()) {
                synchronized(queueLock) { activeSources.remove(source) }
                break
            }
            val shouldContinue =
                synchronized(queueLock) {
                    val queue = mangaToUpdateMap[source]
                    if (queue == null || queue.isEmpty()) {
                        activeSources.remove(source)
                        false
                    } else {
                        true
                    }
                }
            if (!shouldContinue) break
        }
        return sourceHasDownloads
    }

    private suspend fun updateMangaInSource(source: Long): Boolean {
        val queue = mangaToUpdateMap[source] ?: return false
        var sourceHasDownloads = false
        val resolvedSource = sourceManager.get(source)
        if (resolvedSource == null) {
            val message = context.getString(R.string.source_not_installed)
            val sourceName = sourceManager.getOrStub(source).name
            while (true) {
                val manga = queue.poll() ?: break
                failedUpdates[manga] = message
                updateErrorTriageStore.recordFailure(manga, sourceName, fallbackMessage = message)
            }
            return false
        }
        if (resolvedSource is LocalSource) {
            while (true) {
                if (isStopped || hasReachedDataSyncTimeout()) break
                val manga = queue.poll() ?: break
                updateLocalMangaChapters(manga, this.count.andIncrement, resolvedSource)
            }
            return false
        }
        val httpSource = resolvedSource as? HttpSource
        if (httpSource == null) {
            queue.clear()
            return false
        }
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
        while (true) {
            if (isStopped || hasReachedDataSyncTimeout()) break
            val manga = queue.poll() ?: break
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
                sourceHasDownloads = true
            }
        }
        return sourceHasDownloads
    }

    private suspend fun updateLocalMangaChapters(
        manga: LibraryManga,
        progress: Int,
        source: LocalSource,
    ) = coroutineScope {
        try {
            ensureActive()
            notifier.showProgressNotification(manga, progress, totalToUpdate.get())
            val existingChapters = db.getChapters(manga).executeAsBlocking()
            val previousStatus = manga.status
            val previousLatestUploadMs = latestChapterTimestamp(existingChapters)
            val fetchedChapters = source.getChapterList(manga)
            if (fetchedChapters.isNotEmpty()) {
                val newChapters = syncChaptersWithSource(db, fetchedChapters, manga, source)
                val accessibleNewChapters = newChapters.first.filterNot { it.isRestricted() }
                if (accessibleNewChapters.isNotEmpty()) {
                    newUpdates[manga] =
                        accessibleNewChapters.sortedBy { it.chapter_number }.toTypedArray()
                }
                recordStatusAlerts(
                    manga = manga,
                    previousStatus = previousStatus,
                    newStatus = manga.status,
                    newChaptersCount = accessibleNewChapters.size,
                    previousLatestUploadMs = previousLatestUploadMs,
                )
                if (newChapters.first.size + newChapters.second.size > 0) {
                    sendUpdate(manga.id)
                }
            }
            manga.id?.let(updateErrorTriageStore::markResolved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: VirtualMachineError) {
            throw e
        } catch (e: Throwable) {
            failedUpdates[manga] = e.message ?: e::class.java.simpleName
            updateErrorTriageStore.recordFailure(manga, source.name, throwable = e)
            Timber.e(e, "Failed updating local manga: ${manga.title}")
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
                var chapterHasDownloads = false
                ensureActive()
                notifier.showProgressNotification(manga, progress, totalToUpdate.get())

                val existingChapters = db.getChapters(manga).executeAsBlocking()
                val previousLatestUploadMs = latestChapterTimestamp(existingChapters)
                var previousStatus = manga.status
                val update =
                    source.getMangaUpdate(
                        if (fetchDetails) manga.copy() else manga,
                        existingChapters,
                        fetchDetails = fetchDetails,
                        fetchChapters = true,
                    )

                if (fetchDetails) {
                    previousStatus = applyMangaDetailsUpdate(manga, update.getManga(), autoUpdateMangaTitles)
                    manga.id?.let { detailsRefreshedMangaIds.add(it) }
                }

                val fetchedChapters = update.getChapters()
                var accessibleNewChaptersCount = 0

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
                                chapterHasDownloads = true
                            }
                        }
                        val accessibleNewChapters = newChapters.first.filterNot { it.isRestricted() }
                        accessibleNewChaptersCount = accessibleNewChapters.size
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
                recordStatusAlerts(
                    manga = manga,
                    previousStatus = previousStatus,
                    newStatus = manga.status,
                    newChaptersCount = accessibleNewChaptersCount,
                    previousLatestUploadMs = previousLatestUploadMs,
                )
                if (twowaySyncTracking) {
                    val tracks = db.getTracks(manga).executeAsBlocking()
                    tracks.forEach { track ->
                        val service = trackManager.getService(track.sync_id)
                        if (service != null && service in loggedServices) {
                            try {
                                val newTrack = service.refresh(track)
                                db.insertTrack(newTrack).executeAsBlocking()
                                syncChaptersWithTrackServiceTwoWay(
                                    db,
                                    db.getChapters(manga).executeAsBlocking(),
                                    newTrack,
                                    service,
                                )
                                sendUpdate(manga.id)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Timber.e(e)
                            }
                        }
                    }
                }
                manga.id?.let(updateErrorTriageStore::markResolved)
                return@coroutineScope chapterHasDownloads
            } catch (e: CancellationException) {
                throw e
            } catch (e: VirtualMachineError) {
                throw e
            } catch (e: Throwable) {
                failedUpdates[manga] = e.message ?: e::class.java.simpleName
                updateErrorTriageStore.recordFailure(manga, source.name, throwable = e)
                Timber.e(e, "Failed updating: ${manga.title}")
                return@coroutineScope false
            }
        }

    private fun latestChapterTimestamp(chapters: List<Chapter>): Long? =
        chapters
            .mapNotNull { chapter ->
                chapter.date_upload.takeIf { it > 0L } ?: chapter.date_fetch.takeIf { it > 0L }
            }.maxOrNull()

    private fun recordStatusAlerts(
        manga: LibraryManga,
        previousStatus: Int,
        newStatus: Int,
        newChaptersCount: Int,
        previousLatestUploadMs: Long?,
    ) {
        if (!preferences.notifyHiatusReturnAndFinale().get()) return
        val detected =
            LibraryStatusTransitionDetector.detect(
                previousStatus = previousStatus,
                newStatus = newStatus,
                newChaptersCount = newChaptersCount,
                previousLatestUploadMs = previousLatestUploadMs,
                nowMs = System.currentTimeMillis(),
            )
        if (detected.isEmpty()) return
        val key = manga.id ?: manga.url.hashCode().toLong()
        val entry = statusAlerts.computeIfAbsent(key) { manga to mutableListOf() }
        synchronized(entry.second) {
            for (alert in detected) {
                if (entry.second.none { it::class == alert::class }) {
                    entry.second += alert
                }
            }
        }
    }

    private fun emitStatusAlertNotifications() {
        if (statusAlerts.isEmpty()) return
        val alertsSnapshot =
            statusAlerts.values
                .mapNotNull { (manga, list) ->
                    val copy = synchronized(list) { list.toList() }
                    if (copy.isEmpty()) null else manga to copy
                }.toMap()
        statusAlerts.clear()
        if (alertsSnapshot.isNotEmpty() && preferences.notifyHiatusReturnAndFinale().get()) {
            statusNotificationJob = notifier.showStatusAlertNotifications(alertsSnapshot)
        }
    }

    private fun downloadChapters(
        manga: Manga,
        chapters: List<Chapter>,
    ) {
        // We don't want to start downloading while the library is updating, because websites
        // may don't like it and they could ban the user.
        downloadManager.downloadChapters(manga, chapters, false)
        hasDownloads.set(true)
    }

    private fun filterMangaToUpdate(
        mangaToAdd: List<LibraryManga>,
        isAutoUpdate: Boolean = false,
        ignoreRestrictions: Boolean = false,
    ): List<LibraryManga> {
        if (ignoreRestrictions) {
            return mangaToAdd.filter { it.update_strategy == UpdateStrategy.ALWAYS_UPDATE }
        }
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
                shouldSkipOutsideReleasePeriod(
                    isAutoUpdate = isAutoUpdate,
                    restrictions = restrictions,
                    nextUpdate = manga.next_update,
                    fetchWindowUpperBound = fetchWindowUpperBound,
                ) -> {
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
    ): File? {
        try {
            if (errors.isNotEmpty()) {
                val file = context.createFileInCacheDir("akaread_update_$fileName.txt")
                file.bufferedWriter().use { out ->
                    additionalInfo?.let { out.write("$it\n\n") }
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
            Timber.w(e, "Failed writing library update log file")
        }
        return null
    }

    private fun addMangaToQueue(
        categoryId: Int?,
        manga: List<LibraryManga>,
        ignoreRestrictions: Boolean = false,
    ) {
        val mangas = filterMangaToUpdate(manga, isAutoUpdate = false, ignoreRestrictions = ignoreRestrictions).sortedBy { it.title }
        categoryId?.let { categoryIds.add(it) }
        addManga(mangas)
    }

    private fun addCategory(categoryId: Int) {
        val mangas = filterMangaToUpdate(getMangaToUpdate(categoryId), isAutoUpdate = false).sortedBy { it.title }
        categoryIds.add(categoryId)
        addManga(mangas)
    }

    private fun addManga(mangaToAdd: List<LibraryManga>) {
        val sourcesToStart = mutableListOf<Long>()
        synchronized(queueLock) {
            val existingIds = mangaToUpdate.mapNotNullTo(HashSet()) { it.id }
            val distinctManga = mangaToAdd.filter { it.id == null || it.id !in existingIds }
            if (distinctManga.isEmpty()) return
            mangaToUpdate.addAll(distinctManga)
            totalToUpdate.addAndGet(distinctManga.size)
            distinctManga.groupBy { it.source }.forEach { (source, list) ->
                val queue = mangaToUpdateMap.computeIfAbsent(source) { ConcurrentLinkedQueue() }
                queue.addAll(list)
                if (activeSources.add(source)) {
                    sourcesToStart.add(source)
                }
            }
        }
        sourcesToStart.forEach { source ->
            extraDeferredJobs.add(
                extraScope.async(Dispatchers.IO) {
                    try {
                        requestSemaphore.withPermit { drainSourceQueue(source) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Timber.e(e)
                        false
                    }
                },
            )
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
        private const val WORK_TAG_SCHEDULER_V2 = "LibraryUpdate-auto-v2"
        private const val WORK_NAME_MANUAL = "LibraryUpdate-manual"

        private const val ERROR_LOG_HELP_URL = "https://mihon.app/docs/guides/troubleshooting/"

        private const val MANGA_PER_SOURCE_QUEUE_WARNING_THRESHOLD = 60
        internal const val TRACKER_CONCURRENCY_PER_SERVICE = 4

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

        private const val KEY_IGNORE_RESTRICTIONS = "ignore_restrictions"

        @Volatile
        private var instance: WeakReference<LibraryUpdateJob>? = null

        private val _isRunningFlow = MutableStateFlow(false)
        val isRunningFlow: StateFlow<Boolean> = _isRunningFlow.asStateFlow()

        private val extraMangaLock = Any()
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

        fun ensureScheduled(context: Context) {
            val preferences = AppGraph.get().preferencesHelper
            val interval = preferences.libraryUpdateInterval().get()
            val workManager = WorkManager.getInstance(context)
            if (interval <= 0) {
                workManager.cancelUniqueWork(WORK_NAME_AUTO)
                workManager.cancelAllWorkByTag(WORK_NAME_AUTO)
                return
            }
            val activeV2 =
                runCatching {
                    workManager
                        .getWorkInfosForUniqueWork(WORK_NAME_AUTO)
                        .get()
                        .any {
                            (it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING) &&
                                WORK_TAG_SCHEDULER_V2 in it.tags
                        }
                }.getOrDefault(false)
            if (!activeV2) {
                setupTask(context, interval, updateExisting = true)
            }
        }

        fun setupTask(
            context: Context,
            prefInterval: Int? = null,
            updateExisting: Boolean = true,
        ) {
            val preferences = AppGraph.get().preferencesHelper
            val interval = prefInterval ?: preferences.libraryUpdateInterval().get()
            val workManager = WorkManager.getInstance(context)
            if (interval > 0) {
                val restrictions = preferences.libraryUpdateDeviceRestriction().get()
                val spec = resolveLibraryUpdateConstraints(restrictions)
                val constraints =
                    Constraints
                        .Builder()
                        .setRequiredNetworkType(spec.fallbackNetworkType)
                        .setRequiresCharging(spec.requiresCharging)
                        .setRequiresBatteryNotLow(spec.requiresBatteryNotLow)
                        .build()

                val initialDelayMs =
                    computeAutoUpdateInitialDelayMs(
                        intervalHours = interval,
                        lastUpdateTimestampMs = preferences.libraryUpdateLastTimestamp().get(),
                        nowMs = System.currentTimeMillis(),
                    )

                val request =
                    PeriodicWorkRequestBuilder<LibraryUpdateJob>(
                        interval.toLong(),
                        TimeUnit.HOURS,
                    ).apply {
                        if (initialDelayMs > 0L) {
                            setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
                        }
                    }.addTag(TAG)
                        .addTag(WORK_NAME_AUTO)
                        .addTag(WORK_TAG_SCHEDULER_V2)
                        .setConstraints(constraints)
                        .build()

                workManager.enqueueUniquePeriodicWork(
                    WORK_NAME_AUTO,
                    if (updateExisting) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            } else {
                workManager.cancelUniqueWork(WORK_NAME_AUTO)
                workManager.cancelAllWorkByTag(WORK_NAME_AUTO)
            }
        }

        fun cancelAllWorks(context: Context) {
            WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
        }

        fun isRunning(context: Context): Boolean {
            val list = WorkManager.getInstance(context).getWorkInfosByTag(TAG).get()
            return list.any { it.state == WorkInfo.State.RUNNING }
        }

        fun categoryInQueue(id: Int?) = id != null && (instance?.get()?.categoryIds?.contains(id) == true)

        fun startNow(
            context: Context,
            category: Category? = null,
            target: Target = Target.CHAPTERS,
            mangaToUse: List<LibraryManga>? = null,
            ignoreRestrictions: Boolean = false,
        ): Boolean {
            if (mangaToUse != null && mangaToUse.isEmpty()) {
                return false
            }

            if (isRunning(context)) {
                if (target == Target.CHAPTERS) {
                    val runningJob = instance?.get()
                    when {
                        mangaToUse != null -> runningJob?.addMangaToQueue(category?.id, mangaToUse, ignoreRestrictions)
                        category?.id != null -> runningJob?.addCategory(category.id!!)
                    }
                }
                return false
            }

            val builder = Data.Builder()
            builder.putString(KEY_TARGET, target.name)
            builder.putBoolean(KEY_IGNORE_RESTRICTIONS, ignoreRestrictions)
            category?.id?.let { id ->
                builder.putInt(KEY_CATEGORY, id)
            }
            if (mangaToUse != null) {
                val mangaIds = mangaToUse.mapNotNull { it.id }
                builder.putLongArray(
                    KEY_MANGAS,
                    mangaIds.firstOrNull()?.let { longArrayOf(it) } ?: longArrayOf(),
                )
                synchronized(extraMangaLock) {
                    extraManga = mangaIds.drop(1)
                }
            } else {
                synchronized(extraMangaLock) {
                    extraManga = emptyList()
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
    restrictions: Set<String>,
    isConnectedToWifi: () -> Boolean,
    isActiveNetworkMetered: () -> Boolean,
): Boolean {
    if (DEVICE_ONLY_ON_WIFI in restrictions && !isConnectedToWifi()) return true
    if (DEVICE_NETWORK_NOT_METERED in restrictions && isActiveNetworkMetered()) return true
    return false
}

internal fun computeAutoUpdateInitialDelayMs(
    intervalHours: Int,
    lastUpdateTimestampMs: Long,
    nowMs: Long,
): Long {
    if (intervalHours <= 0) return 0L
    val intervalMs = TimeUnit.HOURS.toMillis(intervalHours.toLong())
    if (lastUpdateTimestampMs <= 0L) {
        return TimeUnit.MINUTES.toMillis(15).coerceAtMost(intervalMs)
    }
    val elapsedMs = (nowMs - lastUpdateTimestampMs).coerceAtLeast(0L)
    return (intervalMs - elapsedMs).coerceIn(0L, intervalMs)
}

internal fun shouldSkipOutsideReleasePeriod(
    isAutoUpdate: Boolean,
    restrictions: Set<String>,
    nextUpdate: Long,
    fetchWindowUpperBound: Long,
): Boolean = isAutoUpdate && FetchInterval.shouldSkipForReleasePeriod(restrictions, nextUpdate, fetchWindowUpperBound)

internal fun <T : Manga> orderLibraryUpdateGroups(
    mangaList: List<T>,
    fetchWindowUpperBound: Long = 0L,
): List<Pair<Long, List<T>>> =
    mangaList
        .groupBy { it.source }
        .entries
        .sortedByDescending { it.value.size }
        .map { (sourceId, list) ->
            val prioritized =
                if (fetchWindowUpperBound > 0L) {
                    list.sortedWith(
                        compareBy(
                            { manga ->
                                when {
                                    FetchInterval.isDueOrOverdue(manga.next_update, fetchWindowUpperBound) -> 0
                                    manga.next_update <= 0L -> 1
                                    else -> 2
                                }
                            },
                            { manga ->
                                if (manga.next_update > 0L) manga.next_update else Long.MAX_VALUE
                            },
                        ),
                    )
                } else {
                    list
                }
            sourceId to prioritized
        }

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

internal fun shouldSkipUnchangedCoverRefresh(
    oldThumbnailUrl: String?,
    updatedThumbnailUrl: String?,
    cachedCoverFile: File?,
): Boolean {
    if (oldThumbnailUrl != updatedThumbnailUrl) return false
    if (updatedThumbnailUrl.isNullOrEmpty()) return true
    return cachedCoverFile != null && cachedCoverFile.isFile && cachedCoverFile.length() > 0L
}

internal suspend fun <M, T> executeBoundedTrackerSync(
    items: List<Pair<M, List<T>>>,
    serviceIdOf: (T) -> Int,
    maxConcurrentPerService: Int = LibraryUpdateJob.TRACKER_CONCURRENCY_PER_SERVICE,
    isCancelledOrStopped: () -> Boolean,
    onTrackStart: (M, T) -> Unit = { _, _ -> },
    onTrackRefresh: suspend (M, T) -> Unit,
) {
    val groupedByService = LinkedHashMap<Int, ArrayList<Pair<M, T>>>()
    for ((manga, tracks) in items) {
        for (track in tracks) {
            groupedByService.getOrPut(serviceIdOf(track)) { ArrayList() }.add(manga to track)
        }
    }
    if (groupedByService.isEmpty()) return

    val workersPerService = maxConcurrentPerService.coerceAtLeast(1)
    coroutineScope {
        for ((_, serviceTracks) in groupedByService) {
            val nextIndex = AtomicInteger(0)
            val workerCount = minOf(workersPerService, serviceTracks.size)
            repeat(workerCount) {
                launch {
                    while (true) {
                        ensureActive()
                        if (isCancelledOrStopped()) break
                        val idx = nextIndex.getAndIncrement()
                        if (idx >= serviceTracks.size) break
                        val (manga, track) = serviceTracks[idx]
                        onTrackStart(manga, track)
                        onTrackRefresh(manga, track)
                    }
                }
            }
        }
    }
}
