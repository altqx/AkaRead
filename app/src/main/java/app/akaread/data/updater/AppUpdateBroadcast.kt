package app.akaread.data.updater

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.preference.PreferenceManager
import app.akaread.R
import app.akaread.util.system.isAppInForeground
import app.akaread.util.system.localeContext
import app.akaread.util.system.toast
import timber.log.Timber

class AppUpdateBroadcast : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (AppDownloadInstallJob.PACKAGE_INSTALLED_ACTION == intent.action) {
            val extras = intent.extras ?: return
            when (val status = extras.getInt(PackageInstaller.EXTRA_STATUS)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirmIntent =
                        IntentCompat
                            .getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val appUpdateNotifier = AppUpdateNotifier(context.localeContext)
                    if (confirmIntent != null && context.isAppInForeground()) {
                        try {
                            context.startActivity(confirmIntent)
                            return
                        } catch (e: Exception) {
                            Timber.w(e, "Failed to launch update install confirmation from foreground")
                        }
                    }
                    appUpdateNotifier.cancelInstallNotification()
                    if (confirmIntent != null) {
                        appUpdateNotifier.onInstallConfirmationRequired(confirmIntent)
                    } else {
                        intent.getStringExtra(AppDownloadInstallJob.EXTRA_FILE_URI)?.let { uri ->
                            appUpdateNotifier.onDownloadFinished(uri.toUri())
                        }
                    }
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    val prefs = PreferenceManager.getDefaultSharedPreferences(context)
                    prefs.edit {
                        remove(AppDownloadInstallJob.NOTIFY_ON_INSTALL_KEY)
                    }
                    val notifyOnInstall = extras.getBoolean(AppDownloadInstallJob.EXTRA_NOTIFY_ON_INSTALL, false)
                    val appUpdateNotifier = AppUpdateNotifier(context.localeContext)
                    appUpdateNotifier.cancelInstallNotification()
                    try {
                        if (notifyOnInstall) {
                            appUpdateNotifier.onInstallFinished()
                        }
                    } finally {
                        AppDownloadInstallJob.stop(context)
                    }
                }
                PackageInstaller.STATUS_FAILURE, PackageInstaller.STATUS_FAILURE_ABORTED, PackageInstaller.STATUS_FAILURE_BLOCKED, PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, PackageInstaller.STATUS_FAILURE_INVALID, PackageInstaller.STATUS_FAILURE_STORAGE -> {
                    val appUpdateNotifier = AppUpdateNotifier(context.localeContext)
                    appUpdateNotifier.cancelInstallNotification()
                    if (status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                        context.toast(R.string.could_not_install_update)
                        val uri = intent.getStringExtra(AppDownloadInstallJob.EXTRA_FILE_URI) ?: return
                        appUpdateNotifier.onInstallError(uri.toUri())
                    }
                }
            }
        } else if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val notifyOnInstall = prefs.getBoolean(AppDownloadInstallJob.NOTIFY_ON_INSTALL_KEY, false)
            prefs.edit {
                remove(AppDownloadInstallJob.NOTIFY_ON_INSTALL_KEY)
            }
            if (notifyOnInstall) {
                AppUpdateNotifier(context.localeContext).onInstallFinished()
            }
        }
    }
}
