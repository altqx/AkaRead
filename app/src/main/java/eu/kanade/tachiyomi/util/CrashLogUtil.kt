package eu.kanade.tachiyomi.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.webkit.WebViewCompat
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.util.storage.getUriCompat
import eu.kanade.tachiyomi.util.system.createFileInCacheDir
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.notificationManager
import eu.kanade.tachiyomi.util.system.toast
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy
import java.io.File
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class CrashLogUtil(
    private val context: Context,
) {
    private val preferences: PreferencesHelper by injectLazy()

    private val notificationBuilder =
        context.notificationBuilder(Notifications.CHANNEL_CRASH_LOGS) {
            setSmallIcon(R.drawable.ic_akaread_notification)
        }

    fun dumpLogs(stackTrace: String? = null) {
        try {
            val file = writeCrashLogFile(stackTrace)
            showNotification(file.getUriCompat(context))
        } catch (e: IOException) {
            context.toast("Failed to get logs")
        }
    }

    /** Writes the crash log file and immediately opens the share sheet for it. */
    fun shareLogs(stackTrace: String? = null) {
        try {
            val file = writeCrashLogFile(stackTrace)
            val uri = file.getUriCompat(context)
            val shareIntent =
                Intent(Intent.ACTION_SEND).apply {
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(null, uri)
                    type = "text/plain"
                    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                }
            context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.share)))
        } catch (e: IOException) {
            context.toast("Failed to get logs")
        }
    }

    private fun writeCrashLogFile(stackTrace: String?): File {
        val file = context.createFileInCacheDir("tachiyomi_crash_logs.txt")
        file.appendText(getDebugInfo() + "\n\n")
        file.appendText(getExtensionsInfo() + "\n\n")
        stackTrace?.let { file.appendText("$it\n\n") }
        // Waited on so the file is complete before it's shared/notified - exec alone returns
        // while logcat is still appending to it
        val command = logcatCommand(file.absolutePath, verbose = preferences.verboseLogging().get())
        Runtime.getRuntime().exec(command).waitFor()
        return file
    }

    fun getDebugInfo(): String =
        """
        App ID: ${BuildConfig.APPLICATION_ID}
        App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR}, ${BuildConfig.COMMIT_SHA}, ${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TIME})
        Android version: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})
        Android build ID: ${Build.DISPLAY}
        Device brand: ${Build.BRAND}
        Device manufacturer: ${Build.MANUFACTURER}
        Device name: ${Build.DEVICE}
        Device model: ${Build.MODEL}
        Device product name: ${Build.PRODUCT}
        WebView: ${getWebViewInfo()}
        Current time: ${ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)}
        """.trimIndent()

    private fun getWebViewInfo(): String =
        try {
            val webView = WebViewCompat.getCurrentWebViewPackage(context) ?: return "Unavailable"
            val label = webView.applicationInfo?.loadLabel(context.packageManager) ?: webView.packageName
            val version = webView.versionName ?: "unknown"
            "$label (${webView.packageName}) $version"
        } catch (e: Throwable) {
            "Unavailable (${e.javaClass.simpleName}: ${e.message})"
        }

    private fun getExtensionsInfo(): String {
        val extensionManager: ExtensionManager = Injekt.get()
        val installedExtensions = extensionManager.installedExtensionsFlow.value
        val availableExtensions = extensionManager.availableExtensionsFlow.value
        val notLoadedExtensions = extensionManager.notLoadedExtensionsFlow.value

        val extensionInfoList = mutableListOf<String>()

        for (installedExtension in installedExtensions) {
            val availableExtension = availableExtensions.find { it.pkgName == installedExtension.pkgName }

            val hasUpdate = (availableExtension?.versionCode ?: 0) > installedExtension.versionCode
            if (hasUpdate || installedExtension.isObsolete) {
                val extensionInfo =
                    "Extension Name: ${installedExtension.name}\n" +
                        "Installed Version: ${installedExtension.versionName}\n" +
                        "Available Version: ${availableExtension?.versionName ?: "N/A"}\n" +
                        "Obsolete: ${installedExtension.isObsolete}\n"
                extensionInfoList.add(extensionInfo)
            }
        }
        for (notLoadedExtension in notLoadedExtensions.sortedBy { it.name }) {
            val libVersion = notLoadedExtension.libVersion.takeIf { it > 0.0 }?.toString() ?: "?"
            val reasonText =
                when (val reason = notLoadedExtension.reason) {
                    Extension.NotLoaded.Reason.Malformed -> "Malformed"
                    Extension.NotLoaded.Reason.UnsupportedLibVersion -> "Unsupported lib version"
                    Extension.NotLoaded.Reason.Unsigned -> "Unsigned"
                    is Extension.NotLoaded.Reason.Untrusted -> "Untrusted"
                    Extension.NotLoaded.Reason.Filtered -> "Filtered by NSFW setting"
                    is Extension.NotLoaded.Reason.Failed -> "Failed (${reason.message})"
                }
            val extensionInfo =
                buildString {
                    appendLine("Extension Name: ${notLoadedExtension.name}")
                    appendLine("Installed Version: ${notLoadedExtension.versionName} (lib $libVersion)")
                    appendLine("Not loaded: $reasonText")
                    val reason = notLoadedExtension.reason
                    if (reason is Extension.NotLoaded.Reason.Failed && reason.stackTrace.isNotBlank()) {
                        appendLine(reason.stackTrace.trimEnd().prependIndent("  "))
                    }
                }
            extensionInfoList.add(extensionInfo)
        }
        if (extensionInfoList.isNotEmpty()) {
            extensionInfoList.add(0, "Extensions that are outdated, obsolete, or failed to load")
        }
        return extensionInfoList.joinToString("\n")
    }

    private fun showNotification(uri: Uri) {
        context.notificationManager.cancel(Notifications.ID_CRASH_LOGS)
        with(notificationBuilder) {
            setContentTitle(context.getString(R.string.crash_log_saved))

            // Clear old actions if they exist
            clearActions()

            addAction(
                R.drawable.ic_bug_report_24dp,
                context.getString(R.string.open_log),
                NotificationReceiver.openErrorOrSkippedLogPendingActivity(context, uri),
            )

            addAction(
                R.drawable.ic_share_24dp,
                context.getString(R.string.share),
                NotificationReceiver.shareCrashLogPendingBroadcast(context, uri, Notifications.ID_CRASH_LOGS),
            )

            context.notificationManager.notify(Notifications.ID_CRASH_LOGS, build())
        }
    }
}

internal fun logcatCommand(
    outputPath: String,
    verbose: Boolean,
): Array<String> {
    val logPriority = if (verbose) "V" else "E"
    return arrayOf("logcat", "*:$logPriority", "-d", "-v", "year", "-v", "zone", "-f", outputPath)
}
