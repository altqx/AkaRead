package app.akaread.data.download

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.akaread.R
import app.akaread.data.notification.Notifications
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.ExtensionUpdateJob
import app.akaread.util.system.DataSyncTimeoutGuard
import app.akaread.util.system.connectivityManager
import app.akaread.util.system.isConnectedToWifi
import app.akaread.util.system.isOnline
import app.akaread.util.system.tryToSetForeground
import app.akaread.util.system.wasStoppedByDataSyncTimeout
import app.akaread.di.AppGraph
import app.akaread.source.SourceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicReference

/**
 * This worker is used to manage the downloader. The system can decide to stop the worker, in
 * which case the downloader is also stopped. It's also stopped while there's no network available.
 */
class DownloadJob(
    val context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    private val downloadManager: DownloadManager = AppGraph.get().downloadManager
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper
    private val sourceManager: SourceManager = AppGraph.get().sourceManager

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val firstDL = downloadManager.queue.firstOrNull()
        val notification = DownloadNotifier(context).setPlaceholder(firstDL).build()
        val id = Notifications.ID_DOWNLOAD_CHAPTER
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification)
        }
    }

    override suspend fun doWork(): Result {
        activeJob.set(this)
        val runExtJobAfter = inputData.getBoolean(START_EXT_JOB_AFTER, false)
        val respectSchedule = inputData.getBoolean(RESPECT_SCHEDULE, false)
        val timeoutGuard = DataSyncTimeoutGuard()
        var timedOut = false
        var windowClosed = false

        return try {
            tryToSetForeground()
            sourceManager.awaitLoaded()
            downloadManager.awaitRestored()

            if (isStopped || timeoutGuard.isExceeded()) {
                timedOut = timeoutGuard.isExceeded()
                return Result.success()
            }

            if (respectSchedule && preferences.downloadScheduleEnabled().get()) {
                val scheduleState =
                    DownloadScheduleCalculator.evaluate(
                        now = ZonedDateTime.now(),
                        startMinutes = preferences.downloadScheduleStartMinutes().get(),
                        endMinutes = preferences.downloadScheduleEndMinutes().get(),
                    )
                if (!scheduleState.isInsideWindow) {
                    windowClosed = true
                    return Result.success()
                }
            }

            val active = checkConnectivity()
            if (active) {
                downloadManager.startDownloads()
            }
            if (active && !isStopped && downloadManager.isRunning) {
                val stopReason = awaitUntilFinishedOrOffline(timeoutGuard, respectSchedule)
                timedOut = stopReason == StopReason.TIMEOUT
                windowClosed = stopReason == StopReason.SCHEDULE_WINDOW_CLOSED
            }
            Result.success()
        } catch (_: CancellationException) {
            if (wasStoppedByDataSyncTimeout()) {
                Timber.w("DownloadJob stopped due to dataSync foreground service timeout")
            }
            Result.success()
        } finally {
            val stoppedByTimeout = timedOut || wasStoppedByDataSyncTimeout()
            if (activeJob.compareAndSet(this, null)) {
                if ((stoppedByTimeout || windowClosed) && (downloadManager.isRunning || downloadManager.hasQueue())) {
                    downloadManager.pauseDownloads()
                } else if (downloadManager.isRunning) {
                    downloadManager.pauseDownloader()
                }
                callListeners(false, downloadManager)
            }
            if (windowClosed && preferences.downloadScheduleEnabled().get() && downloadManager.hasQueue()) {
                ScheduledDownloadWorker.scheduleNextWindow(applicationContext, preferences)
            }
            if (runExtJobAfter) {
                ExtensionUpdateJob.runJobAgain(applicationContext, NetworkType.CONNECTED)
            }
        }
    }

    private enum class StopReason {
        NONE,
        TIMEOUT,
        SCHEDULE_WINDOW_CLOSED,
    }

    private suspend fun awaitUntilFinishedOrOffline(
        timeoutGuard: DataSyncTimeoutGuard,
        respectSchedule: Boolean,
    ): StopReason {
        val signals = Channel<Unit>(Channel.CONFLATED)
        val cm = applicationContext.connectivityManager
        var stopReason = StopReason.NONE
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    signals.trySend(Unit)
                }

                override fun onLost(network: Network) {
                    signals.trySend(Unit)
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities,
                ) {
                    signals.trySend(Unit)
                }
            }
        var registered = false
        try {
            cm.registerDefaultNetworkCallback(callback)
            registered = true
        } catch (_: Exception) {
            // Fall through to listener-driven termination on devices refusing the callback.
        }
        try {
            coroutineScope {
                val stateWatcher =
                    launch {
                        downloadFlow.collect { running ->
                            if (!running) {
                                signals.trySend(Unit)
                            }
                        }
                    }
                val queueWatcher =
                    launch {
                        downloadManager.queue.state.collect {
                            signals.trySend(Unit)
                        }
                    }
                try {
                    while (!isStopped && checkConnectivity() && downloadManager.isRunning) {
                        val timeoutRemainingMs = timeoutGuard.remainingMs()
                        if (timeoutRemainingMs <= 0L) {
                            Timber.w("DownloadJob reached dataSync foreground service soft limit; pausing downloads")
                            stopReason = StopReason.TIMEOUT
                            break
                        }
                        val scheduleRemainingMs =
                            if (respectSchedule && preferences.downloadScheduleEnabled().get()) {
                                val scheduleState =
                                    DownloadScheduleCalculator.evaluate(
                                        now = ZonedDateTime.now(),
                                        startMinutes = preferences.downloadScheduleStartMinutes().get(),
                                        endMinutes = preferences.downloadScheduleEndMinutes().get(),
                                    )
                                if (!scheduleState.isInsideWindow || scheduleState.remainingWindowMs <= 0L) {
                                    stopReason = StopReason.SCHEDULE_WINDOW_CLOSED
                                    break
                                }
                                scheduleState.remainingWindowMs
                            } else {
                                Long.MAX_VALUE
                            }
                        val waitMs = minOf(timeoutRemainingMs, scheduleRemainingMs)
                        val received = withTimeoutOrNull(waitMs) { signals.receive() }
                        if (received == null) {
                            if (timeoutGuard.isExceeded()) {
                                Timber.w("DownloadJob reached dataSync foreground service soft limit; pausing downloads")
                                stopReason = StopReason.TIMEOUT
                                break
                            }
                            if (respectSchedule && preferences.downloadScheduleEnabled().get()) {
                                val scheduleState =
                                    DownloadScheduleCalculator.evaluate(
                                        now = ZonedDateTime.now(),
                                        startMinutes = preferences.downloadScheduleStartMinutes().get(),
                                        endMinutes = preferences.downloadScheduleEndMinutes().get(),
                                    )
                                if (!scheduleState.isInsideWindow) {
                                    stopReason = StopReason.SCHEDULE_WINDOW_CLOSED
                                    break
                                }
                            }
                        }
                    }
                } finally {
                    stateWatcher.cancel()
                    queueWatcher.cancel()
                }
            }
        } finally {
            signals.close()
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
        return stopReason
    }

    private fun checkConnectivity(): Boolean =
        with(applicationContext) {
            if (isOnline()) {
                val noWifi = preferences.downloadOnlyOverWifi() && !isConnectedToWifi()
                if (noWifi) {
                    downloadManager.stopDownloads(applicationContext.getString(R.string.no_wifi_connection))
                }
                !noWifi
            } else {
                downloadManager.stopDownloads(applicationContext.getString(R.string.no_network_connection))
                false
            }
        }

    companion object {
        private const val TAG = "Downloader"
        private const val START_EXT_JOB_AFTER = "StartExtJobAfter"
        private const val RESPECT_SCHEDULE = "RespectSchedule"

        private val activeJob = AtomicReference<DownloadJob?>(null)

        fun isActivelyRunning(): Boolean = activeJob.get() != null

        private val downloadChannel =
            MutableSharedFlow<Boolean>(
                extraBufferCapacity = 1,
                onBufferOverflow = BufferOverflow.DROP_OLDEST,
            )
        val downloadFlow = downloadChannel.asSharedFlow()

        fun start(
            context: Context,
            alsoStartExtJob: Boolean = false,
            respectSchedule: Boolean = false,
        ) {
            val request =
                OneTimeWorkRequestBuilder<DownloadJob>()
                    .addTag(TAG)
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setInputData(
                        workDataOf(
                            START_EXT_JOB_AFTER to alsoStartExtJob,
                            RESPECT_SCHEDULE to respectSchedule,
                        ),
                    ).build()
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(TAG, ExistingWorkPolicy.REPLACE, request)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(TAG)
        }

        fun callListeners(
            downloading: Boolean? = null,
            downloadManager: DownloadManager? = null,
        ) {
            val dManager by lazy { downloadManager ?: AppGraph.get().downloadManager }
            downloadChannel.tryEmit(downloading ?: !dManager.isPaused())
        }

        fun isRunning(context: Context): Boolean =
            WorkManager
                .getInstance(context)
                .getWorkInfosForUniqueWork(TAG)
                .get()
                .any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
    }
}
