package app.akaread.extension

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.IBinder
import androidx.core.content.ContextCompat
import app.akaread.BuildConfig
import app.akaread.R
import app.akaread.extension.shizuku.IShellInterface
import app.akaread.extension.shizuku.ShellInterface
import app.akaread.util.system.isPackageInstalled
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import rikka.sui.Sui
import timber.log.Timber

class ShizukuInstaller(
    private val context: Context,
    val finishedQueue: (ShizukuInstaller) -> Unit,
) {
    private val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }

    private val queueLock = Any()
    private var waitingInstall: Entry? = null
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var receiverRegistered = false

    // Raw shell execution via Shizuku.newProcess was removed upstream (made private) in
    // shizuku-api 13.1.x, so installs now go through a bound UserService that talks to the
    // hidden PackageInstaller APIs directly, same approach as upstream Mihon.
    @Volatile
    private var shellInterface: IShellInterface? = null

    private val shizukuArgs by lazy {
        Shizuku
            .UserServiceArgs(ComponentName(context, ShellInterface::class.java))
            .tag("shizuku_service")
            .processNameSuffix("shizuku_service")
            .debuggable(BuildConfig.DEBUG)
            .daemon(false)
            .version(2)
    }

    private val serviceConnection =
        object : ServiceConnection {
            override fun onServiceConnected(
                name: ComponentName?,
                service: IBinder?,
            ) {
                synchronized(queueLock) {
                    shellInterface = IShellInterface.Stub.asInterface(service)
                    ready = shellInterface != null
                }
                checkQueue()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                synchronized(queueLock) {
                    ready = false
                    shellInterface = null
                }
            }
        }

    private val statusIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(ACTION_INSTALL_RESULT).setPackage(context.packageName),
            PendingIntent.FLAG_MUTABLE,
        )

    private val installResultReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                continueQueue(status == PackageInstaller.STATUS_SUCCESS)
            }
        }

    data class Entry(
        val downloadId: Long,
        val pkgName: String,
        val uri: Uri,
    )

    private val queue = mutableListOf<Entry>()

    private val shizukuDeadListener =
        Shizuku.OnBinderDeadListener {
            Timber.d("Shizuku was killed prematurely")
            finishedQueue(this)
        }

    private val shizukuPermissionListener =
        object : Shizuku.OnRequestPermissionResultListener {
            override fun onRequestPermissionResult(
                requestCode: Int,
                grantResult: Int,
            ) {
                if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
                    if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        Shizuku.bindUserService(shizukuArgs, serviceConnection)
                    } else {
                        finishedQueue(this@ShizukuInstaller)
                    }
                    Shizuku.removeRequestPermissionResultListener(this)
                }
            }
        }

    @Volatile
    var ready = false

    init {
        try {
            Shizuku.addBinderDeadListener(shizukuDeadListener)

            ContextCompat.registerReceiver(
                context,
                installResultReceiver,
                IntentFilter(ACTION_INSTALL_RESULT),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true

            require(Shizuku.pingBinder() && (context.isPackageInstalled(shizukuPkgName) || Sui.isSui())) {
                context.getString(R.string.ext_installer_shizuku_stopped)
            }

            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                Shizuku.bindUserService(shizukuArgs, serviceConnection)
            } else {
                Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            }
        } catch (t: Throwable) {
            onDestroy()
            throw t
        }
    }

    fun processEntry(entry: Entry) {
        extensionManager.setInstalling(entry.downloadId, entry.uri.hashCode())
        ioScope.launch {
            try {
                val shell = shellInterface ?: throw IllegalStateException("Shizuku service is not bound")
                context.contentResolver.openAssetFileDescriptor(entry.uri, "r")!!.use {
                    shell.install(it, statusIntent.intentSender)
                }
                context.contentResolver.delete(entry.uri, null, null)
            } catch (e: Exception) {
                Timber.e(e, "Failed to install extension ${entry.downloadId} ${entry.uri}")
                continueQueue(false)
            }
        }
    }

    fun checkQueue() {
        val nextEntry: Entry?
        val shouldFinish: Boolean
        synchronized(queueLock) {
            if (!ready || waitingInstall != null) {
                return
            }
            if (queue.isEmpty()) {
                nextEntry = null
                shouldFinish = true
            } else {
                nextEntry = queue.removeAt(0)
                waitingInstall = nextEntry
                shouldFinish = false
            }
        }
        if (shouldFinish) {
            finishedQueue(this)
            return
        }
        if (nextEntry != null) {
            processEntry(nextEntry)
        }
    }

    fun continueQueue(succeeded: Boolean) {
        val completedEntry =
            synchronized(queueLock) {
                waitingInstall.also { waitingInstall = null }
            }
        if (completedEntry != null) {
            extensionManager.setInstallationResult(completedEntry.downloadId, succeeded)
            checkQueue()
        }
    }

    fun addToQueue(
        downloadId: Long,
        pkgName: String,
        uri: Uri,
    ) {
        synchronized(queueLock) {
            queue.add(Entry(downloadId, pkgName, uri))
        }
        checkQueue()
    }

    fun onDestroy() {
        Shizuku.removeBinderDeadListener(shizukuDeadListener)
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        if (Shizuku.pingBinder()) {
            try {
                Shizuku.unbindUserService(shizukuArgs, serviceConnection, true)
            } catch (e: Exception) {
                Timber.w(e, "Failed to unbind shizuku service")
            }
        }
        if (receiverRegistered) {
            receiverRegistered = false
            runCatching { context.unregisterReceiver(installResultReceiver) }
        }
        ioScope.cancel()
        val active: Entry?
        val remaining: List<Entry>
        synchronized(queueLock) {
            ready = false
            shellInterface = null
            active = waitingInstall
            waitingInstall = null
            remaining = queue.toList()
            queue.clear()
        }
        if (active != null) {
            extensionManager.setInstallationResult(active.downloadId, false)
        }
        remaining.forEach { extensionManager.setInstallationResult(it.downloadId, false) }
    }

    companion object {
        const val shizukuPkgName = "moe.shizuku.privileged.api"
        const val downloadLink = "https://shizuku.rikka.app/download"
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 14045
        private const val ACTION_INSTALL_RESULT = "${BuildConfig.APPLICATION_ID}.ACTION_SHIZUKU_INSTALL_RESULT"

        fun isShizukuRunning(): Boolean = Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }
}
