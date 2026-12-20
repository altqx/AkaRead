package app.akaread.ui.more

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.widget.TextView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import app.akaread.di.AppGraph
import com.google.android.gms.oss.licenses.OssLicensesMenuActivity
import app.akaread.BuildConfig
import app.akaread.R
import app.akaread.data.updater.AppDownloadInstallJob
import app.akaread.data.updater.AppUpdateChecker
import app.akaread.data.updater.AppUpdateNotifier
import app.akaread.data.updater.AppUpdateResult
import app.akaread.data.updater.GITHUB_URL
import app.akaread.data.updater.RELEASE_URL
import app.akaread.ui.base.controller.compose.ComposeDialogController
import app.akaread.ui.main.MainActivity
import app.akaread.ui.setting.compose.AboutScreen
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.util.CrashLogUtil
import app.akaread.util.lang.toTimestampString
import app.akaread.util.system.isOnline
import app.akaread.util.system.localeContext
import app.akaread.util.system.toast
import app.akaread.util.view.openInBrowser
import app.akaread.util.view.snack
import io.noties.markwon.Markwon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.text.DateFormat
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import app.akaread.util.system.openInBrowser as openInBrowserInTab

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
        runCatching { startActivity(intent) }.onFailure {
            activity?.toast(it.message ?: activity?.getString(R.string.unknown_error))
        }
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
        activity?.let { hostActivity ->
            runCatching {
                startActivity(Intent(hostActivity, OssLicensesMenuActivity::class.java))
            }.onFailure {
                hostActivity.toast(it.message ?: hostActivity.getString(R.string.unknown_error))
            }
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
                        if (isAttached && activity?.isFinishing == false && activity?.isDestroyed == false) {
                            AppUpdateNotifier.releasePageUrl = result.release.releaseLink
                            NewUpdateDialogController(body, url, isBeta, result.release.version).showDialog(hostRouter)
                        }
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
    ) : ComposeDialogController(bundle) {
        constructor(body: String, url: String, isBeta: Boolean?, version: String = "") : this(
            Bundle().apply {
                putString(BODY_KEY, body)
                putString(URL_KEY, url)
                putBoolean(IS_BETA, isBeta == true)
                putString(VERSION_KEY, version)
            },
        )

        @OptIn(ExperimentalLayoutApi::class)
        @Composable
        override fun DialogContent() {
            val context = LocalContext.current
            val releaseBody =
                remember(args) {
                    (args.getString(BODY_KEY) ?: "")
                        .replace("""---(\R|.)*Checksums(\R|.)*""".toRegex(), "")
                        .trim()
                }
            val markdown = remember(context, releaseBody) { Markwon.create(context).toMarkdown(releaseBody) }
            val isOnA12 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val isBeta = args.getBoolean(IS_BETA, false)
            val version = args.getString(VERSION_KEY).orEmpty()
            val bodyTextColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
            val linkColor = MaterialTheme.colorScheme.primary.toArgb()

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 12.dp),
                ) {
                    Text(
                        text =
                            stringResource(
                                if (isBeta) {
                                    R.string.new_beta_version_available
                                } else {
                                    R.string.new_version_available
                                },
                            ),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (version.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) {
                            Text(
                                text = version,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 4.dp),
                ) {
                    AndroidView(
                        factory = { ctx ->
                            TextView(ctx).apply {
                                movementMethod = LinkMovementMethod.getInstance()
                                textSize = 14f
                                setLineSpacing(0f, 1.25f)
                            }
                        },
                        update = { tv ->
                            tv.text = markdown
                            tv.setTextColor(bodyTextColor)
                            tv.setLinkTextColor(linkColor)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (version.isNotBlank()) {
                        TextButton(
                            onClick = {
                                AppGraph.get().preferencesHelper.skipUpdateVersion().set(version)
                                activity?.let { AppUpdateNotifier(it.localeContext).cancel() }
                                dismissShowingDialog()
                            },
                        ) {
                            Text(text = stringResource(R.string.skip_this_version))
                        }
                    }
                    TextButton(onClick = { dismissShowingDialog() }) {
                        Text(text = stringResource(R.string.ignore))
                    }
                    Button(
                        onClick = {
                            (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
                            val appContext = applicationContext
                            if (appContext != null) {
                                val url = args.getString(URL_KEY) ?: ""
                                AppDownloadInstallJob.start(appContext, url, true)
                            }
                            dismissShowingDialog()
                        },
                    ) {
                        Text(text = stringResource(if (isOnA12) R.string.update else R.string.download))
                    }
                }
            }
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
