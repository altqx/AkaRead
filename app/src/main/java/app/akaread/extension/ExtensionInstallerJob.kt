package app.akaread.extension

import android.content.Context
import android.content.pm.ServiceInfo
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
import app.akaread.extension.model.Extension
import app.akaread.extension.model.InstallStep
import app.akaread.util.system.jobIsRunning
import app.akaread.util.system.launchIO
import app.akaread.util.system.localeContext
import app.akaread.util.system.notificationManager
import app.akaread.util.system.toast
import app.akaread.util.system.tryToSetForeground
import app.akaread.util.system.withUIContext
import app.akaread.di.AppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max

class ExtensionInstallerJob(
    val context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {
    private val notifier = ExtensionInstallNotifier(context.localeContext)

    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper

    val extensionManager: ExtensionManager = AppGraph.get().extensionManager

    private var emitScope = CoroutineScope(Job() + Dispatchers.Default)

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = notifier.progressNotificationBuilder.build()
        val id = Notifications.ID_EXTENSION_PROGRESS
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(id, notification)
        }
    }

    override suspend fun doWork(): Result {
        tryToSetForeground()

        context.notificationManager.cancel(Notifications.ID_UPDATES_TO_EXTS)
        val showUpdated = inputData.getInt(KEY_SHOW_UPDATED, -1)
        val showUpdatedNotification = showUpdated > -1
        val reRunUpdateCheck = showUpdated > 0

        if (!showUpdatedNotification && !preferences.hasPromptedBeforeUpdateAll().get()) {
            withUIContext {
                context.toast(R.string.some_extensions_may_prompt)
            }
            preferences.hasPromptedBeforeUpdateAll().set(true)
        }

        val json = inputData.getString(KEY_EXTENSION) ?: return Result.failure()

        val infos =
            try {
                Json.decodeFromString<Array<ExtensionManager.ExtensionInfo>>(json)
            } catch (e: Exception) {
                Timber.e(e, "Cannot decode string")
                null
            } ?: return Result.failure()
        extensionManager.awaitLoaded()
        val list =
            infos.filter {
                val installedExt =
                    extensionManager.installedExtensionsFlow.value.find { installed ->
                        installed.pkgName == it.pkgName
                    } ?: return@filter false
                installedExt.versionCode < it.versionCode || installedExt.libVersion < it.libVersion
            }

        val runInstalls = list.map { it.pkgName }.toSet()
        activeInstallsList.addAllAbsent(runInstalls)
        try {
            emitScope.launch { list.forEach { extensionManager.setPending(it.pkgName) } }
            val installed = AtomicInteger(0)
            val installedExtensions = CopyOnWriteArrayList<ExtensionManager.ExtensionInfo>()
            val failedExtensions = CopyOnWriteArrayList<ExtensionManager.ExtensionInfo>()
            val requestSemaphore = Semaphore(3)
            var currentJob: Job? = null
            try {
                coroutineScope {
                    val workerJob =
                        launchIO {
                            list
                                .map { extension ->
                                    async {
                                        requestSemaphore.withPermit {
                                            extensionManager
                                                .installExtension(extension, this)
                                                .collect {
                                                    if (it.first.isCompleted()) {
                                                        activeInstallsList.remove(extension.pkgName)
                                                        if (it.first == InstallStep.Installed) {
                                                            installedExtensions.add(extension)
                                                            installed.incrementAndGet()
                                                            synchronized(preferences) {
                                                                val prefCount = preferences.extensionUpdatesCount().get()
                                                                preferences
                                                                    .extensionUpdatesCount()
                                                                    .set(max(prefCount - 1, 0))
                                                            }
                                                        } else {
                                                            // Keep this extension counted as a pending update so it
                                                            // isn't silently dropped - the re-check triggered below
                                                            // will surface it again in the updates notification.
                                                            failedExtensions.add(extension)
                                                        }
                                                    }
                                                    notifier.showProgressNotification(installed.get(), list.size)
                                                    if (runInstalls.none { pkg -> pkg in activeInstallsList } || isStopped) {
                                                        cancel()
                                                    }
                                                }
                                        }
                                    }
                                }.awaitAll()
                        }
                    currentJob = workerJob
                    activeJob.set(workerJob)
                }
            } finally {
                if (currentJob != null) {
                    activeJob.compareAndSet(currentJob, null)
                }
            }

            if (showUpdatedNotification && installedExtensions.isNotEmpty()) {
                notifier.showUpdatedNotification(installedExtensions.toList(), preferences.hideNotificationContent())
            }
            if (reRunUpdateCheck || failedExtensions.isNotEmpty()) {
                ExtensionUpdateJob.runJobAgain(context, NetworkType.CONNECTED, false)
            }

            runInstalls.filter { it in activeInstallsList }.forEach { extensionManager.cleanUpInstallation(it) }
        } finally {
            activeInstallsList.removeAll(runInstalls)
        }
        val hasChain =
            withContext(Dispatchers.IO) {
                WorkManager.getInstance(context).getWorkInfosByTag(TAG).get().any {
                    it.state == WorkInfo.State.BLOCKED
                }
            }
        if (!hasChain) {
            extensionManager.emitToInstaller("Finished", (InstallStep.Installed to null))
            context.notificationManager.cancel(Notifications.ID_EXTENSION_PROGRESS)
        }
        return Result.success()
    }

    companion object {
        private const val TAG = "ExtensionInstaller"

        /**
         * Key that defines what should be updated.
         */
        const val KEY_EXTENSION = "extension"
        const val KEY_SHOW_UPDATED = "show_updated"

        private val activeInstallsList = CopyOnWriteArrayList<String>()
        private val activeJob = AtomicReference<Job?>(null)

        fun start(
            context: Context,
            extensions: List<Extension.Available>,
            showUpdatedExtension: Int = -1,
        ) {
            startJob(context, extensions.map(ExtensionManager::ExtensionInfo), showUpdatedExtension)
        }

        fun startJob(
            context: Context,
            info: List<ExtensionManager.ExtensionInfo>,
            showUpdatedExtension: Int = -1,
        ) {
            if (info.isEmpty()) return
            // chunked to satisfy input limits
            val requests =
                info.chunked(32).map {
                    OneTimeWorkRequestBuilder<ExtensionInstallerJob>()
                        .addTag(TAG)
                        .setInputData(
                            workDataOf(
                                KEY_EXTENSION to Json.encodeToString(it.toTypedArray()),
                                KEY_SHOW_UPDATED to showUpdatedExtension,
                            ),
                        ).setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                        .build()
                }
            var workContinuation =
                WorkManager
                    .getInstance(context)
                    .beginUniqueWork(TAG, ExistingWorkPolicy.REPLACE, requests.first())
            for (i in 1 until requests.size) {
                workContinuation = workContinuation.then(requests[i])
            }
            workContinuation.enqueue()
        }

        fun activeInstalls(): List<String> = activeInstallsList

        fun removeActiveInstall(pkgName: String) = activeInstallsList.remove(pkgName)

        fun stop(context: Context) {
            activeJob.getAndSet(null)?.cancel()
            WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
        }

        fun isRunning(context: Context) = WorkManager.getInstance(context).jobIsRunning(TAG)
    }
}
