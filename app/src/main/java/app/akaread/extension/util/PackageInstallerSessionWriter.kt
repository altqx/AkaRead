package app.akaread.extension.util

import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageInstaller.SessionParams
import android.net.Uri
import android.os.Build
import com.hippo.unifile.UniFile

internal object PackageInstallerSessionWriter {
    fun writeAndCommit(
        context: Context,
        apkUri: Uri?,
        pendingIntentFactory: (sessionId: Int, flags: Int) -> PendingIntent,
    ): Int {
        val uri = requireNotNull(apkUri) { "Missing APK uri" }
        val apkFile = requireNotNull(UniFile.fromUri(context, uri)) { "Unable to resolve APK uri" }
        val packageInstaller = context.packageManager.packageInstaller
        val params = SessionParams(SessionParams.MODE_FULL_INSTALL)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = packageInstaller.createSession(params)
        try {
            apkFile.openInputStream().use { data ->
                packageInstaller.openSession(sessionId).use { session ->
                    session.openWrite("package", 0, -1).use { out ->
                        data.copyTo(out)
                        session.fsync(out)
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or mutablePendingIntentFlag()
                    session.commit(pendingIntentFactory(sessionId, flags).intentSender)
                }
            }
            return sessionId
        } catch (e: Throwable) {
            try {
                packageInstaller.abandonSession(sessionId)
            } catch (_: Exception) {
            }
            throw e
        }
    }

    private fun mutablePendingIntentFlag(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
}
