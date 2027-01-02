package app.akaread.extension.util

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Bundle
import android.widget.Toast
import androidx.core.content.IntentCompat
import app.akaread.R
import app.akaread.di.fromAppGraph
import app.akaread.extension.ExtensionManager
import app.akaread.extension.util.ExtensionInstallBroadcast.Companion.EXTRA_SESSION_ID
import app.akaread.extension.util.ExtensionInstallBroadcast.Companion.INSTALL_REQUEST_CODE
import app.akaread.extension.util.ExtensionInstallBroadcast.Companion.LEGACY_INSTALL_ACTION
import app.akaread.extension.util.ExtensionInstallBroadcast.Companion.PACKAGE_INSTALLED_ACTION
import app.akaread.extension.util.ExtensionInstallBroadcast.Companion.installScope
import app.akaread.extension.util.ExtensionInstallBroadcast.Companion.packageInstallStep
import app.akaread.util.system.DeviceUtil
import app.akaread.util.system.activityOptionsBackgroundOptions
import app.akaread.util.system.hasMiuiPackageInstaller
import app.akaread.util.system.isAppInForeground
import app.akaread.util.system.toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

/**
 * Broadcast used to install extensions, that receives callbacks from package installer.
 */
class ExtensionInstallBroadcast : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (PACKAGE_INSTALLED_ACTION == intent.action) {
            packageInstallStep(context, intent)
            return
        }

        val downloadId = intent.extras?.getLong(ExtensionInstaller.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
        val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }
        if (downloadId < 0L) {
            Timber.w("Missing downloadId in ExtensionInstallBroadcast")
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val dataUri = intent.data
        installScope.launch {
            try {
                val sessionId =
                    PackageInstallerSessionWriter.writeAndCommit(appContext, dataUri) { sid, flags ->
                        val newIntent =
                            Intent(appContext, ExtensionInstallBroadcast::class.java)
                                .setAction(PACKAGE_INSTALLED_ACTION)
                                .putExtra(ExtensionInstaller.EXTRA_DOWNLOAD_ID, downloadId)
                                .putExtra(EXTRA_SESSION_ID, sid)
                        PendingIntent.getBroadcast(
                            appContext,
                            downloadId.hashCode(),
                            newIntent,
                            flags,
                        )
                    }
                extensionManager.setInstalling(downloadId, sessionId)
            } catch (error: Exception) {
                Timber.e(error, "Failed to start extension install session for downloadId=%d", downloadId)
                extensionManager.setInstallationResult(downloadId, false)
                withContext(Dispatchers.Main) {
                    appContext.toast(error.message)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val INSTALL_REQUEST_CODE = 500
        const val EXTRA_SESSION_ID = "ExtensionInstaller.extra.SESSION_ID"
        const val LEGACY_INSTALL_ACTION =
            "eu.kanade.tachiyomi.LEGACY_PACKAGE_INSTALL"
        const val PACKAGE_INSTALLED_ACTION =
            "eu.kanade.tachiyomi.SESSION_API_PACKAGE_INSTALLED"

        internal val installScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun packageInstallStep(
            context: Context,
            intent: Intent,
        ) {
            val extras = intent.extras ?: return
            if (PACKAGE_INSTALLED_ACTION == intent.action) {
                val downloadId = extras.getLong(ExtensionInstaller.EXTRA_DOWNLOAD_ID, -1L)
                if (downloadId < 0L) return
                val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }
                when (val status = extras.getInt(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        val confirmIntent = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                        if (confirmIntent == null) {
                            extensionManager.setInstallationResult(downloadId, false)
                            return
                        }
                        when {
                            context is Activity -> {
                                runCatching { context.startActivity(confirmIntent) }
                                    .onFailure {
                                        Timber.e(it, "Failed to launch extension confirmation activity")
                                        extensionManager.setInstallationResult(downloadId, false)
                                    }
                            }
                            context.isAppInForeground() -> {
                                runCatching {
                                    context.startActivity(confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure {
                                    Timber.e(it, "Failed to launch extension confirmation activity")
                                    extensionManager.setInstallationResult(downloadId, false)
                                }
                            }
                            else -> {
                                // Android blocks background activity launches from BroadcastReceiver.
                                extensionManager.setInstallationResult(downloadId, false)
                            }
                        }
                    }
                    PackageInstaller.STATUS_SUCCESS -> {
                        extensionManager.setInstallationResult(downloadId, true)
                    }
                    PackageInstaller.STATUS_FAILURE, PackageInstaller.STATUS_FAILURE_ABORTED, PackageInstaller.STATUS_FAILURE_BLOCKED, PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, PackageInstaller.STATUS_FAILURE_INVALID, PackageInstaller.STATUS_FAILURE_STORAGE -> {
                        extensionManager.setInstallationResult(downloadId, false)
                        if (status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                            if (status == PackageInstaller.STATUS_FAILURE_CONFLICT) {
                                context.toast(R.string.extension_must_reinstall, Toast.LENGTH_LONG)
                            } else if (DeviceUtil.isMiui) {
                                context.toast(R.string.extensions_miui_warning, Toast.LENGTH_LONG)
                            } else {
                                context.toast(R.string.could_not_install_extension)
                            }
                        }
                    }
                    else -> {
                        extensionManager.setInstallationResult(downloadId, false)
                    }
                }
            }
        }
    }
}

/**
 * Activity used to install extensions, that receives callbacks from package installer.
 * Used when we need to prompt the user to install multiple apps
 */
class ExtensionInstallActivity : Activity() {
    // MIUI package installer emits a spurious early result within ~1s before presenting UI.
    private var ignoreUntil = 0L
    private var ignoreResult = false
    private var hasIgnoredResult = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (LEGACY_INSTALL_ACTION == intent.action) {
            startLegacyInstall()
            return
        }
        if (PACKAGE_INSTALLED_ACTION == intent.action) {
            packageInstallStep(this, intent)
            finish()
            return
        }

        val downloadId = intent.extras?.getLong(ExtensionInstaller.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
        val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }
        if (downloadId < 0L) {
            finish()
            return
        }

        val appContext = applicationContext
        val dataUri = intent.data
        installScope.launch {
            try {
                val sessionId =
                    PackageInstallerSessionWriter.writeAndCommit(appContext, dataUri) { sid, flags ->
                        val newIntent =
                            Intent(appContext, ExtensionInstallActivity::class.java)
                                .setAction(PACKAGE_INSTALLED_ACTION)
                                .putExtra(ExtensionInstaller.EXTRA_DOWNLOAD_ID, downloadId)
                                .putExtra(EXTRA_SESSION_ID, sid)
                        PendingIntent.getActivity(
                            appContext,
                            downloadId.hashCode(),
                            newIntent,
                            flags,
                            activityOptionsBackgroundOptions()?.toBundle(),
                        )
                    }
                extensionManager.setInstalling(downloadId, sessionId)
            } catch (error: Exception) {
                Timber.e(error, "Failed to start extension install session for downloadId=%d", downloadId)
                extensionManager.setInstallationResult(downloadId, false)
                withContext(Dispatchers.Main) {
                    appContext.toast(error.message)
                }
            } finally {
                withContext(Dispatchers.Main) {
                    if (!isFinishing && !isDestroyed) {
                        finish()
                    }
                }
            }
        }
    }

    private fun startLegacyInstall() {
        @Suppress("DEPRECATION")
        val installIntent =
            Intent(Intent.ACTION_INSTALL_PACKAGE)
                .setDataAndType(intent.data, intent.type)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true)
                .setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

        if (hasMiuiPackageInstaller) {
            ignoreResult = true
            ignoreUntil = System.nanoTime() + 1.seconds.inWholeNanoseconds
        }

        try {
            @Suppress("DEPRECATION")
            startActivityForResult(installIntent, INSTALL_REQUEST_CODE)
        } catch (error: Exception) {
            toast(error.message)
            checkLegacyInstallationResult(RESULT_FIRST_USER)
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        if (ignoreResult && System.nanoTime() < ignoreUntil) {
            hasIgnoredResult = true
            return
        }
        if (requestCode == INSTALL_REQUEST_CODE) {
            checkLegacyInstallationResult(resultCode)
        }
        finish()
    }

    override fun onStart() {
        super.onStart()
        if (hasIgnoredResult) {
            hasIgnoredResult = false
            checkLegacyInstallationResult(RESULT_CANCELED)
            finish()
        }
    }

    private fun checkLegacyInstallationResult(resultCode: Int) {
        val downloadId = intent.extras?.getLong(ExtensionInstaller.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
        if (downloadId < 0L) return
        val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }
        when (resultCode) {
            RESULT_OK -> extensionManager.setInstallationResult(downloadId, true)
            RESULT_CANCELED -> extensionManager.setInstallationResult(downloadId, false)
            else -> {
                Timber.i("The installer reported a failure ($resultCode)")
                extensionManager.setInstallationResult(downloadId, false)
            }
        }
    }
}
