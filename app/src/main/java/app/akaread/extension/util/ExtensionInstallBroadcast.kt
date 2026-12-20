package app.akaread.extension.util

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Bundle
import android.widget.Toast
import app.akaread.R
import app.akaread.extension.ExtensionManager
import app.akaread.extension.util.ExtensionInstallBroadcast.Companion.EXTRA_SESSION_ID
import app.akaread.extension.util.ExtensionInstallBroadcast.Companion.INSTALL_REQUEST_CODE
import app.akaread.extension.util.ExtensionInstallBroadcast.Companion.LEGACY_INSTALL_ACTION
import app.akaread.extension.util.ExtensionInstallBroadcast.Companion.PACKAGE_INSTALLED_ACTION
import app.akaread.extension.util.ExtensionInstallBroadcast.Companion.packageInstallStep
import app.akaread.util.system.DeviceUtil
import app.akaread.util.system.activityOptionsBackgroundOptions
import app.akaread.util.system.hasMiuiPackageInstaller
import app.akaread.util.system.isAppInForeground
import app.akaread.util.system.toast
import app.akaread.di.fromAppGraph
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
        try {
            if (PACKAGE_INSTALLED_ACTION == intent.action) {
                packageInstallStep(context, intent)
                return
            }

            val downloadId = intent.extras!!.getLong(ExtensionInstaller.EXTRA_DOWNLOAD_ID)
            val sessionId =
                PackageInstallerSessionWriter.writeAndCommit(context, intent.data) { sid, flags ->
                    val newIntent =
                        Intent(context, ExtensionInstallBroadcast::class.java)
                            .setAction(PACKAGE_INSTALLED_ACTION)
                            .putExtra(ExtensionInstaller.EXTRA_DOWNLOAD_ID, downloadId)
                            .putExtra(EXTRA_SESSION_ID, sid)
                    PendingIntent.getBroadcast(
                        context,
                        downloadId.hashCode(),
                        newIntent,
                        flags,
                    )
                }
            val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }
            extensionManager.setInstalling(downloadId, sessionId)
        } catch (error: Exception) {
            // Either install package can't be found (probably bots) or there's a security exception
            // with the download manager. Nothing we can workaround.
            context.toast(error.message)
        }
    }

    companion object {
        const val INSTALL_REQUEST_CODE = 500
        const val EXTRA_SESSION_ID = "ExtensionInstaller.extra.SESSION_ID"
        const val LEGACY_INSTALL_ACTION =
            "eu.kanade.tachiyomi.LEGACY_PACKAGE_INSTALL"
        const val PACKAGE_INSTALLED_ACTION =
            "eu.kanade.tachiyomi.SESSION_API_PACKAGE_INSTALLED"

        fun packageInstallStep(
            context: Context,
            intent: Intent,
        ) {
            val extras = intent.extras ?: return
            if (PACKAGE_INSTALLED_ACTION == intent.action) {
                val downloadId = extras.getLong(ExtensionInstaller.EXTRA_DOWNLOAD_ID)
                val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }
                when (val status = extras.getInt(PackageInstaller.EXTRA_STATUS)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        val confirmIntent = extras[Intent.EXTRA_INTENT] as? Intent ?: return
                        when {
                            context is Activity -> context.startActivity(confirmIntent)
                            context.isAppInForeground() ->
                                context.startActivity(confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            else -> {
                                // A background BroadcastReceiver can't launch this confirmation screen
                                // directly - background activity launch restrictions silently drop it.
                                // Treat it like a failed install instead: the extension keeps its
                                // pending update and gets surfaced again in the next "extension
                                // updates available" notification, which the user can act on directly.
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
        try {
            if (PACKAGE_INSTALLED_ACTION == intent.action) {
                packageInstallStep(this, intent)
                finish()
                return
            }

            val downloadId = intent.extras!!.getLong(ExtensionInstaller.EXTRA_DOWNLOAD_ID)
            val sessionId =
                PackageInstallerSessionWriter.writeAndCommit(this, intent.data) { sid, flags ->
                    val newIntent =
                        Intent(this, ExtensionInstallActivity::class.java)
                            .setAction(PACKAGE_INSTALLED_ACTION)
                            .putExtra(ExtensionInstaller.EXTRA_DOWNLOAD_ID, downloadId)
                            .putExtra(EXTRA_SESSION_ID, sid)
                    PendingIntent.getActivity(
                        this,
                        downloadId.hashCode(),
                        newIntent,
                        flags,
                        activityOptionsBackgroundOptions()?.toBundle(),
                    )
                }
            val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }
            extensionManager.setInstalling(downloadId, sessionId)
        } catch (error: Exception) {
            // Either install package can't be found (probably bots) or there's a security exception
            // with the download manager. Nothing we can workaround.
            toast(error.message)
        }
        finish()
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
        val downloadId = intent.extras?.getLong(ExtensionInstaller.EXTRA_DOWNLOAD_ID) ?: return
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
