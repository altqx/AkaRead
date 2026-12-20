package eu.kanade.tachiyomi.ui.more

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.view.View
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import com.google.android.gms.oss.licenses.OssLicensesMenuActivity
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.updater.AppDownloadInstallJob
import eu.kanade.tachiyomi.data.updater.AppUpdateChecker
import eu.kanade.tachiyomi.data.updater.AppUpdateNotifier
import eu.kanade.tachiyomi.data.updater.AppUpdateResult
import eu.kanade.tachiyomi.data.updater.GITHUB_URL
import eu.kanade.tachiyomi.data.updater.RELEASE_URL
import eu.kanade.tachiyomi.ui.base.controller.DialogController
import eu.kanade.tachiyomi.ui.setting.compose.AboutScreen
import eu.kanade.tachiyomi.ui.setting.compose.ComposeSettingsController
import eu.kanade.tachiyomi.util.CrashLogUtil
import eu.kanade.tachiyomi.util.lang.toTimestampString
import eu.kanade.tachiyomi.util.system.isOnline
import eu.kanade.tachiyomi.util.system.localeContext
import eu.kanade.tachiyomi.util.system.materialAlertDialog
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.view.openInBrowser
import eu.kanade.tachiyomi.util.view.snack
import io.noties.markwon.Markwon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.text.DateFormat
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import eu.kanade.tachiyomi.util.system.openInBrowser as openInBrowserInTab

class AboutController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.about

    private val updateChecker by lazy { AppUpdateChecker() }

    private val dateFormat: DateFormat by lazy {
        preferences.dateFormat()
    }

    private val timeFormat: DateFormat by lazy {
        preferences.timeFormat()
    }

    private val isUpdaterEnabled = BuildConfig.INCLUDE_UPDATER

    @Composable
    override fun ComposeContent() {
        AboutScreen(
            versionSummary =
                if (BuildConfig.DEBUG) {
                    "r" + BuildConfig.COMMIT_COUNT
                } else {
                    BuildConfig.VERSION_NAME
                },
            buildTimeSummary = getFormattedBuildTime(dateFormat, timeFormat),
            showCheckForUpdates = isUpdaterEnabled,
            onWhatsNewClick = ::onWhatsNewClick,
            onCheckForUpdatesClick = ::onCheckForUpdatesClick,
            onVersionClick = ::onVersionClick,
            onHelpTranslateClick = ::onHelpTranslateClick,
            onHelpfulTranslationLinksClick = ::onHelpfulTranslationLinksClick,
            onOssLicensesClick = ::onOssLicensesClick,
            onLinkClick = ::onLinkClick,
            contentPadding = contentPaddingValues(),
        )
    }

    private fun onWhatsNewClick() {
        val intent =
            Intent(
                Intent.ACTION_VIEW,
                if (BuildConfig.DEBUG) {
                    "$GITHUB_URL/commits"
                } else {
                    RELEASE_URL
                }.toUri(),
            )
        startActivity(intent)
    }

    private fun onCheckForUpdatesClick() {
        val hostActivity = activity ?: return
        if (hostActivity.isOnline()) {
            checkVersion()
        } else {
            hostActivity.toast(R.string.no_network_connection)
        }
    }

    private fun onVersionClick() {
        val hostActivity = activity ?: return
        val deviceInfo = CrashLogUtil(hostActivity.localeContext).getDebugInfo()
        val clipboard = hostActivity.getSystemService<ClipboardManager>()!!
        val appInfo = hostActivity.getString(R.string.app_info)
        clipboard.setPrimaryClip(ClipData.newPlainText(appInfo, deviceInfo))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            view?.snack(hostActivity.getString(R.string._copied_to_clipboard, appInfo))
        }
    }

    private fun onHelpTranslateClick() {
        openInBrowser("https://hosted.weblate.org/projects/mihon/tachiyomij2k/")
    }

    private fun onHelpfulTranslationLinksClick() {
        openInBrowser("https://mihon.app/docs/contribute#translation")
    }

    private fun onOssLicensesClick() {
        activity?.let {
            startActivity(Intent(it, OssLicensesMenuActivity::class.java))
        }
    }

    private fun onLinkClick(url: String) {
        activity?.openInBrowserInTab(url)
    }

    private fun checkVersion() {
        val activity = activity ?: return

        activity.toast(R.string.searching_for_updates)
        viewScope.launch {
            val result =
                try {
                    updateChecker.checkForUpdate(activity, true)
                } catch (error: Exception) {
                    withContext(Dispatchers.Main) {
                        activity.toast(error.message)
                        Timber.e(error)
                    }
                }
            when (result) {
                is AppUpdateResult.NewUpdate -> {
                    val body = result.release.info
                    val url = result.release.downloadLink
                    val isBeta = result.release.preRelease == true

                    withContext(Dispatchers.Main) {
                        AppUpdateNotifier.releasePageUrl = result.release.releaseLink
                        NewUpdateDialogController(body, url, isBeta, result.release.version).showDialog(hostRouter)
                    }
                }
                is AppUpdateResult.NoNewUpdate -> {
                    withContext(Dispatchers.Main) {
                        activity.toast(R.string.no_new_updates_available)
                    }
                }
            }
        }
    }

    class NewUpdateDialogController(
        bundle: Bundle? = null,
    ) : DialogController(bundle) {
        constructor(body: String, url: String, isBeta: Boolean?, version: String = "") : this(
            Bundle().apply {
                putString(BODY_KEY, body)
                putString(URL_KEY, url)
                putBoolean(IS_BETA, isBeta == true)
                putString(VERSION_KEY, version)
            },
        )

        override fun onCreateDialog(savedViewState: Bundle?): Dialog {
            val releaseBody =
                (args.getString(BODY_KEY) ?: "")
                    .replace("""---(\R|.)*Checksums(\R|.)*""".toRegex(), "")
            val info = Markwon.create(activity!!).toMarkdown(releaseBody)

            val isOnA12 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val isBeta = args.getBoolean(IS_BETA, false)
            val version = args.getString(VERSION_KEY).orEmpty()
            return activity!!
                .materialAlertDialog()
                .setTitle(
                    if (isBeta) {
                        R.string.new_beta_version_available
                    } else {
                        R.string.new_version_available
                    },
                ).setMessage(info)
                .setPositiveButton(if (isOnA12) R.string.update else R.string.download) { _, _ ->
                    val appContext = applicationContext
                    if (appContext != null) {
                        val url = args.getString(URL_KEY) ?: ""
                        AppDownloadInstallJob.start(appContext, url, true)
                    }
                }.setNegativeButton(R.string.ignore, null)
                .apply {
                    if (version.isNotBlank()) {
                        setNeutralButton(R.string.skip_this_version) { _, _ ->
                            Injekt.get<PreferencesHelper>().skipUpdateVersion().set(version)
                            activity?.let { AppUpdateNotifier(it.localeContext).cancel() }
                        }
                    }
                }.create()
        }

        override fun onAttach(view: View) {
            super.onAttach(view)
            (dialog?.findViewById(android.R.id.message) as? TextView)?.movementMethod =
                LinkMovementMethod.getInstance()
        }

        companion object {
            const val BODY_KEY = "NewUpdateDialogController.body"
            const val URL_KEY = "NewUpdateDialogController.key"
            const val IS_BETA = "NewUpdateDialogController.is_beta"
            const val VERSION_KEY = "NewUpdateDialogController.version"
        }
    }

    companion object {
        fun getFormattedBuildTime(
            dateFormat: DateFormat,
            timeFormat: DateFormat = DateFormat.getTimeInstance(DateFormat.SHORT),
        ): String {
            return try {
                val inputDf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm'Z'", Locale.getDefault())
                inputDf.timeZone = TimeZone.getTimeZone("UTC")
                val buildTime =
                    inputDf.parse(BuildConfig.BUILD_TIME) ?: return BuildConfig.BUILD_TIME

                buildTime.toTimestampString(dateFormat, timeFormat)
            } catch (e: ParseException) {
                BuildConfig.BUILD_TIME
            }
        }
    }
}
