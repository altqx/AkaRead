package app.akaread.ui.setting.debug

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.webkit.WebViewCompat
import app.akaread.BuildConfig
import app.akaread.R
import app.akaread.ui.more.AboutController
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.debug.compose.DebugScreen
import app.akaread.util.system.DeviceUtil
import app.akaread.util.view.withFadeTransaction
import java.text.DateFormat

class DebugController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.pref_debug_info

    private val dateFormat: DateFormat by lazy {
        preferences.dateFormat()
    }

    private val timeFormat: DateFormat by lazy {
        preferences.timeFormat()
    }

    @Composable
    override fun ComposeContent() {
        val androidVersion =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Build.VERSION.RELEASE_OR_PREVIEW_DISPLAY
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Build.VERSION.RELEASE_OR_CODENAME
            } else {
                Build.VERSION.RELEASE
            }
        DebugScreen(
            versionSummary =
                if (BuildConfig.DEBUG) {
                    "r" + BuildConfig.COMMIT_COUNT
                } else {
                    BuildConfig.VERSION_NAME
                },
            buildTimeSummary = AboutController.getFormattedBuildTime(dateFormat, timeFormat),
            webViewVersionSummary = getWebViewVersion(),
            deviceModelSummary = "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})",
            oneUiVersionSummary = DeviceUtil.oneUiVersion?.toString(),
            miuiVersionSummary = DeviceUtil.miuiMajorVersion?.toString(),
            androidVersionSummary = "$androidVersion (${Build.DISPLAY})",
            onWorkerInfoClick = {
                router.pushController(WorkerInfoController().withFadeTransaction())
            },
            onBackupSchemaClick = {
                router.pushController(BackupSchemaController().withFadeTransaction())
            },
            contentPadding = contentPaddingValues(),
        )
    }

    private fun getWebViewVersion(): String {
        val activity = activity ?: return "Unknown"
        val webView =
            WebViewCompat.getCurrentWebViewPackage(activity) ?: return "how did you get here?"
        val label = webView.applicationInfo!!.loadLabel(activity.packageManager)
        val version = webView.versionName
        return "$label $version"
    }
}
