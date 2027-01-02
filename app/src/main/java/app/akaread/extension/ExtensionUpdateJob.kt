package app.akaread.extension

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.akaread.R
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.notification.NotificationReceiver
import app.akaread.data.notification.Notifications
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.updater.AppDownloadInstallJob
import app.akaread.extension.api.ExtensionApi
import app.akaread.extension.model.Extension
import app.akaread.extension.util.ExtensionInstaller
import app.akaread.extension.util.ExtensionLoader
import app.akaread.util.system.connectivityManager
import app.akaread.util.system.localeContext
import app.akaread.util.system.notification
import app.akaread.util.system.toInt
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.TimeUnit

class ExtensionUpdateJob
    @JvmOverloads
    constructor(
        private val context: Context,
        workerParams: WorkerParameters,
        private val api: ExtensionApi = ExtensionApi(),
    ) : CoroutineWorker(context, workerParams) {
    override suspend fun doWork(): Result =
        coroutineScope {
            val pendingUpdates =
                try {
                    api.checkForUpdates(context)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@coroutineScope Result.failure()
                }

            if (pendingUpdates.isNotEmpty()) {
                createUpdateNotification(pendingUpdates)
            } else {
                val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
                preferences.extensionUpdatesCount().set(0)
            }

            Result.success()
        }

    private fun createUpdateNotification(extensionsList: List<Extension.Available>) {
        val extensions = extensionsList.toMutableList()
        val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
        preferences.extensionUpdatesCount().set(extensions.size)
        val extensionsInstalledByApp by lazy {
            if (preferences.extensionInstaller().get() == ExtensionInstaller.SHIZUKU) {
                if (ShizukuInstaller.isShizukuRunning()) {
                    extensions
                } else {
                    emptyList()
                }
            } else {
                val extManager = AppGraph.get().extensionManager
                val isOnA12 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                extensions.filter {
                    (isOnA12 && extManager.isInstalledByApp(it)) ||
                        ExtensionLoader.isExtensionPrivate(context, it.pkgName)
                }
            }
        }
        if (ExtensionManager.canAutoInstallUpdates(true) &&
            inputData.getBoolean(RUN_AUTO, true) &&
            preferences.autoUpdateExtensions() != AppDownloadInstallJob.NEVER &&
            !ExtensionInstallerJob.isRunning(context) &&
            extensionsInstalledByApp.isNotEmpty()
        ) {
            val cm = context.connectivityManager
            val libraryServiceRunning = LibraryUpdateJob.isRunning(context)
            if (
                (
                    preferences.autoUpdateExtensions() == AppDownloadInstallJob.ALWAYS ||
                        !cm.isActiveNetworkMetered
                ) &&
                !libraryServiceRunning
            ) {
                // Re-run this job if not all the extensions can be auto updated
                val showUpdates = (extensionsInstalledByApp.size != extensions.size).toInt()
                ExtensionInstallerJob.start(context, extensionsInstalledByApp, showUpdates)
                if (extensionsInstalledByApp.size == extensions.size) {
                    return
                } else {
                    extensions.removeAll(extensionsInstalledByApp)
                }
            } else if (!libraryServiceRunning) {
                runJobAgain(context, NetworkType.UNMETERED)
            } else {
                LibraryUpdateJob.runExtensionUpdatesAfterJob()
            }
        }
        Notifications.ensureChannelsCreated(context)
        NotificationManagerCompat.from(context).apply {
            if (!Notifications.hasNotificationPermission(context)) {
                return@apply
            }
            notify(
                Notifications.ID_UPDATES_TO_EXTS,
                context.notification(Notifications.CHANNEL_UPDATES_TO_EXTS) {
                    val context = context.localeContext
                    setContentTitle(
                        context.resources.getQuantityString(
                            R.plurals.extension_updates_available,
                            extensions.size,
                            extensions.size,
                        ),
                    )
                    val extNames = extensions.joinToString(", ") { it.name }
                    setContentText(extNames)
                    setStyle(NotificationCompat.BigTextStyle().bigText(extNames))
                    setSmallIcon(R.drawable.ic_extension_update_24dp)
                    color = ContextCompat.getColor(context, R.color.primaryAkaRead)
                    setContentIntent(
                        NotificationReceiver.openExtensionsPendingActivity(
                            context,
                        ),
                    )
                    if (ExtensionManager.canAutoInstallUpdates(true) &&
                        extensions.size == extensionsList.size
                    ) {
                        val pendingIntent =
                            NotificationReceiver.openExtensionsAndUpdateAllPendingActivity(context)
                        addAction(
                            R.drawable.ic_notification_download_24dp,
                            context.getString(R.string.update_all),
                            pendingIntent,
                        )
                    }
                    setAutoCancel(true)
                },
            )
        }
    }

    companion object {
        private const val TAG = "ExtensionUpdate"
        private const val AUTO_TAG = "AutoExtensionUpdate"
        private const val RUN_AUTO = "run_auto"

        fun runJobAgain(
            context: Context,
            networkType: NetworkType,
            runAutoInstaller: Boolean = true,
        ) {
            val constraints =
                Constraints
                    .Builder()
                    .setRequiredNetworkType(networkType)
                    .build()

            val data = Data.Builder()
            data.putBoolean(RUN_AUTO, runAutoInstaller)

            val request =
                OneTimeWorkRequestBuilder<ExtensionUpdateJob>()
                    .setConstraints(constraints)
                    .addTag(AUTO_TAG)
                    .setInputData(data.build())
                    .build()

            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(AUTO_TAG, ExistingWorkPolicy.REPLACE, request)
        }

        fun setupTask(
            context: Context,
            forceAutoUpdateJob: Boolean? = null,
        ) {
            val preferences = AppGraph.get().preferencesHelper
            val autoUpdateJob = forceAutoUpdateJob ?: preferences.automaticExtUpdates().get()
            if (autoUpdateJob) {
                val constraints =
                    Constraints
                        .Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()

                val request =
                    PeriodicWorkRequestBuilder<ExtensionUpdateJob>(
                        12,
                        TimeUnit.HOURS,
                        1,
                        TimeUnit.HOURS,
                    ).addTag(TAG)
                        .setConstraints(constraints)
                        .build()

                WorkManager.getInstance(context).enqueueUniquePeriodicWork(TAG, ExistingPeriodicWorkPolicy.UPDATE, request)
            } else {
                WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
            }
        }
    }
}
