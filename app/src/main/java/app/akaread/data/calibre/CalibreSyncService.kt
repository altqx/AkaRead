package app.akaread.data.calibre

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.akaread.BuildConfig
import app.akaread.R
import app.akaread.data.notification.Notifications
import app.akaread.di.AppGraph
import app.akaread.source.LocalSource
import app.akaread.util.storage.DiskUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import java.util.concurrent.atomic.AtomicLong

sealed class CalibreSyncState {
    data object Disconnected : CalibreSyncState()

    data class Connecting(
        val host: String,
        val port: Int,
    ) : CalibreSyncState()

    data class Connected(
        val host: String,
        val port: Int,
        val libraryName: String,
        val booksReceived: Int,
        val lastReceivedPath: String? = null,
    ) : CalibreSyncState()

    data class Error(
        val message: String,
    ) : CalibreSyncState()
}

class CalibreSyncService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val currentSessionId = AtomicLong(0L)
    private var sessionJob: Job? = null

    @Volatile
    private var activeSession: CalibreWirelessSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                disconnectAndStop()
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val host = intent.getStringExtra(EXTRA_HOST)?.trim().orEmpty()
                val port = intent.getIntExtra(EXTRA_PORT, CalibreWireCodec.DEFAULT_WIRELESS_PORT)
                if (host.isEmpty() || port !in 1..65535) {
                    _state.value = CalibreSyncState.Error(getString(R.string.couch_calibre_invalid_endpoint))
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundNotification(getString(R.string.couch_calibre_connecting_to, "$host:$port"))
                connectToCalibre(host, port, startId)
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun connectToCalibre(
        host: String,
        port: Int,
        startId: Int,
    ) {
        val sessionId = currentSessionId.incrementAndGet()
        activeSession?.close()
        activeSession = null
        sessionJob?.cancel()
        sessionJob = null

        val preferences = AppGraph.get().preferencesHelper
        val password = preferences.calibreWirelessPassword().get()
        val allowRemoteDelete = preferences.calibreAllowRemoteDelete().get()
        val localRoot = resolveLocalSourceRoot()
        if (localRoot == null) {
            _state.value = CalibreSyncState.Error(getString(R.string.couch_calibre_local_source_unavailable))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return
        }
        localRoot.mkdirs()

        _state.value = CalibreSyncState.Connecting(host, port)
        var libraryName = host
        var receivedCount = 0

        val session =
            CalibreWirelessSession(
                localSourceRoot = localRoot,
                password = password,
                allowRemoteDelete = allowRemoteDelete,
                deviceName = getString(R.string.app_name),
                appVersion = BuildConfig.VERSION_NAME,
                onEvent = { event ->
                    if (currentSessionId.get() == sessionId) {
                        when (event) {
                            is CalibreSessionEvent.Connected -> {
                                libraryName = event.libraryName
                                _state.value = CalibreSyncState.Connected(host, port, libraryName, receivedCount)
                                updateNotification(getString(R.string.couch_calibre_connected_to, libraryName))
                            }
                            is CalibreSessionEvent.BookReceived -> {
                                receivedCount++
                                _state.value =
                                    CalibreSyncState.Connected(
                                        host = host,
                                        port = port,
                                        libraryName = libraryName,
                                        booksReceived = receivedCount,
                                        lastReceivedPath = event.relativePath,
                                    )
                                updateNotification(
                                    getString(R.string.couch_calibre_received_count, receivedCount, libraryName),
                                )
                            }
                            is CalibreSessionEvent.Message -> {
                                updateNotification(event.text)
                            }
                            is CalibreSessionEvent.Failed -> {
                                _state.value = CalibreSyncState.Error(event.reason)
                            }
                            CalibreSessionEvent.Disconnected -> {
                                if (_state.value !is CalibreSyncState.Error) {
                                    _state.value = CalibreSyncState.Disconnected
                                }
                            }
                        }
                    }
                },
            )
        activeSession = session
        sessionJob =
            serviceScope.launch {
                try {
                    session.runClient(host, port)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (currentSessionId.get() == sessionId && isActive) {
                        Timber.w(e, "Calibre wireless session ended with error")
                        if (_state.value !is CalibreSyncState.Error) {
                            _state.value = CalibreSyncState.Error(e.message ?: getString(R.string.unknown_error))
                        }
                    }
                } finally {
                    if (currentSessionId.get() == sessionId) {
                        activeSession = null
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf(startId)
                    }
                }
            }
    }

    private fun resolveLocalSourceRoot(): File? {
        val unified =
            runCatching {
                AppGraph.get().storageManager
                    .getLocalSourceDirectory()
                    ?.filePath
                    ?.let(::File)
            }.getOrNull()
        if (unified != null) {
            DiskUtil.createNoMediaFile(com.hippo.unifile.UniFile.fromFile(unified), this)
            return unified
        }
        return LocalSource.getLegacyBaseDirectories(this).firstOrNull()
    }

    private fun startForegroundNotification(contentText: String) {
        Notifications.ensureChannelsCreated(this)
        val notification = buildNotification(contentText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                Notifications.ID_CALIBRE_SYNC,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(Notifications.ID_CALIBRE_SYNC, notification)
        }
    }

    private fun updateNotification(contentText: String) {
        if (!Notifications.hasNotificationPermission(this)) return
        NotificationManagerCompat.from(this).notify(Notifications.ID_CALIBRE_SYNC, buildNotification(contentText))
    }

    private fun buildNotification(contentText: String) =
        NotificationCompat
            .Builder(this, Notifications.CHANNEL_COUCH_EXTRAS)
            .setSmallIcon(R.drawable.ic_akaread_notification)
            .setContentTitle(getString(R.string.couch_calibre_wireless_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setSilent(true)
            .addAction(
                0,
                getString(R.string.couch_calibre_disconnect),
                PendingIntent.getService(
                    this,
                    1,
                    Intent(this, CalibreSyncService::class.java).setAction(ACTION_DISCONNECT),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            ).build()

    private fun disconnectAndStop() {
        currentSessionId.incrementAndGet()
        activeSession?.close()
        activeSession = null
        sessionJob?.cancel()
        sessionJob = null
        _state.value = CalibreSyncState.Disconnected
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        currentSessionId.incrementAndGet()
        activeSession?.close()
        activeSession = null
        serviceScope.cancel()
        if (_state.value !is CalibreSyncState.Error) {
            _state.value = CalibreSyncState.Disconnected
        }
        super.onDestroy()
    }

    companion object {
        private const val ACTION_CONNECT = "app.akaread.action.CALIBRE_CONNECT"
        private const val ACTION_DISCONNECT = "app.akaread.action.CALIBRE_DISCONNECT"
        private const val EXTRA_HOST = "extra_host"
        private const val EXTRA_PORT = "extra_port"

        private val _state = MutableStateFlow<CalibreSyncState>(CalibreSyncState.Disconnected)
        val state: StateFlow<CalibreSyncState> = _state.asStateFlow()

        fun connect(
            context: Context,
            host: String,
            port: Int,
        ) {
            val intent =
                Intent(context, CalibreSyncService::class.java).apply {
                    action = ACTION_CONNECT
                    putExtra(EXTRA_HOST, host)
                    putExtra(EXTRA_PORT, port)
                }
            context.startForegroundService(intent)
        }

        fun disconnect(context: Context) {
            val intent =
                Intent(context, CalibreSyncService::class.java).apply {
                    action = ACTION_DISCONNECT
                }
            runCatching { context.startService(intent) }
        }
    }
}
