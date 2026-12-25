package app.akaread.ui.reader.cast

import android.app.Activity
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import app.akaread.data.preference.PreferencesHelper
import app.akaread.ui.reader.model.ReaderChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicLong

class ReaderCastCoordinator(
    private val context: Context,
    private val preferences: PreferencesHelper,
) {
    private val versionCounter = AtomicLong(1L)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state =
        MutableStateFlow(
            CastSessionState(
                config =
                    CastPresentationConfig(
                        fitMode = CastFitMode.fromWire(preferences.castFitMode().get()),
                        orientation = CastOrientation.fromWire(preferences.castOrientation().get()),
                    ),
            ),
        )
    val state: StateFlow<CastSessionState> = _state.asStateFlow()

    private val _commands = MutableSharedFlow<CastRemoteCommand>(extraBufferCapacity = 8)
    val commands: SharedFlow<CastRemoteCommand> = _commands.asSharedFlow()

    @Volatile
    private var activeChapter: ReaderChapter? = null

    private var httpServer: LocalCastHttpServer? = null
    private var activePresentation: ReaderExternalPresentation? = null
    private var boundDisplayId: Int? = null
    private var displayListenerRegistered = false

    private val displayManager: DisplayManager?
        get() = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

    private val displayListener =
        object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = refreshAvailableDisplays()

            override fun onDisplayRemoved(displayId: Int) {
                if (boundDisplayId == displayId) {
                    dismissPresentation()
                }
                refreshAvailableDisplays()
            }

            override fun onDisplayChanged(displayId: Int) = refreshAvailableDisplays()
        }

    fun registerDisplayDiscovery() {
        val dm = displayManager ?: return
        if (!displayListenerRegistered) {
            dm.registerDisplayListener(displayListener, mainHandler)
            displayListenerRegistered = true
        }
        refreshAvailableDisplays()
    }

    fun unregisterDisplayDiscovery() {
        val dm = displayManager
        if (displayListenerRegistered && dm != null) {
            runCatching { dm.unregisterDisplayListener(displayListener) }
            displayListenerRegistered = false
        }
    }

    fun refreshAvailableDisplays() {
        val displays =
            displayManager
                ?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
                .orEmpty()
                .map { CastDisplayTarget(displayId = it.displayId, name = it.name.ifBlank { "Display ${it.displayId}" }) }
        _state.update { it.copy(availableDisplays = displays) }
    }

    fun updateActiveReaderPosition(
        seriesTitle: String,
        chapter: ReaderChapter?,
        pageIndex: Int,
    ) {
        activeChapter = chapter
        val chapterId = chapter?.chapter?.id ?: 0L
        val totalPages = chapter?.pages?.size ?: 0
        val chapterName = chapter?.chapter?.name.orEmpty()
        _state.update { current ->
            current.copy(
                seriesTitle = seriesTitle,
                chapterName = chapterName,
                chapterId = chapterId,
                pageIndex = pageIndex.coerceAtLeast(0),
                totalPages = totalPages,
                version = versionCounter.incrementAndGet(),
            )
        }
        if (_state.value.mode != CastMode.IDLE) {
            ReaderCastService.update(context, "$seriesTitle · ${pageIndex + 1}/$totalPages")
        }
    }

    fun updateConfig(
        fitMode: CastFitMode = _state.value.config.fitMode,
        orientation: CastOrientation = _state.value.config.orientation,
    ) {
        preferences.castFitMode().set(fitMode.wireValue)
        preferences.castOrientation().set(orientation.wireValue)
        _state.update { current ->
            current.copy(
                config = current.config.copy(fitMode = fitMode, orientation = orientation),
                version = versionCounter.incrementAndGet(),
            )
        }
    }

    fun startExternalDisplay(
        activity: Activity,
        displayId: Int,
    ): Boolean {
        val display =
            displayManager
                ?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
                ?.firstOrNull { it.displayId == displayId }
                ?: return false
        stopWebReceiverInternal()
        dismissPresentation()

        val presentation =
            ReaderExternalPresentation(
                activity = activity,
                display = display,
                stateFlow = state,
                pageLoader = ::loadActiveChapterPage,
            )
        return try {
            presentation.show()
            activePresentation = presentation
            boundDisplayId = display.displayId
            _state.update { current ->
                current.copy(
                    mode = CastMode.EXTERNAL_DISPLAY,
                    externalDisplayName = display.name,
                    serverUrl = null,
                    pairingToken = null,
                    version = versionCounter.incrementAndGet(),
                )
            }
            ReaderCastService.start(context, display.name)
            true
        } catch (e: Exception) {
            Timber.w(e, "Failed to show ReaderExternalPresentation")
            runCatching { presentation.dismiss() }
            false
        }
    }

    fun startWebReceiver(): String? {
        dismissPresentation()
        stopWebReceiverInternal()

        val preferredPort = preferences.castReceiverPort().get().coerceIn(1024, 65535)
        val server =
            LocalCastHttpServer(
                stateFlow = state,
                pageLoader = ::loadActiveChapterPage,
                onCommand = ::dispatchRemoteCommand,
                preferredPort = preferredPort,
            )
        return try {
            val port = server.start()
            httpServer = server
            val lanIp = findLanIpv4Address() ?: "127.0.0.1"
            val url = "http://$lanIp:$port/?t=${server.sessionToken}"
            _state.update { current ->
                current.copy(
                    mode = CastMode.WEB_RECEIVER,
                    serverUrl = url,
                    pairingToken = server.sessionToken,
                    externalDisplayName = null,
                    version = versionCounter.incrementAndGet(),
                )
            }
            ReaderCastService.start(context, "http://$lanIp:$port")
            url
        } catch (e: Exception) {
            Timber.w(e, "Failed to start LocalCastHttpServer")
            runCatching { server.close() }
            null
        }
    }

    fun dismissPresentation(stopService: Boolean = true) {
        runCatching { activePresentation?.dismiss() }
        activePresentation = null
        boundDisplayId = null
        if (_state.value.mode == CastMode.EXTERNAL_DISPLAY) {
            _state.update {
                it.copy(
                    mode = CastMode.IDLE,
                    externalDisplayName = null,
                    version = versionCounter.incrementAndGet(),
                )
            }
            if (stopService) {
                ReaderCastService.stop(context)
            }
        }
    }

    fun stopAll(stopService: Boolean = true) {
        val wasActive = _state.value.mode != CastMode.IDLE || httpServer != null || activePresentation != null
        dismissPresentation(stopService = false)
        stopWebReceiverInternal()
        if (wasActive) {
            _state.update { current ->
                current.copy(
                    mode = CastMode.IDLE,
                    serverUrl = null,
                    pairingToken = null,
                    externalDisplayName = null,
                    version = versionCounter.incrementAndGet(),
                )
            }
            if (stopService) {
                ReaderCastService.stop(context)
            }
        }
    }

    fun clearActiveChapter() {
        activeChapter = null
    }

    fun dispatchRemoteCommand(command: CastRemoteCommand) {
        if (command == CastRemoteCommand.STOP) {
            stopAll()
            return
        }
        _commands.tryEmit(command)
    }

    private fun stopWebReceiverInternal() {
        runCatching { httpServer?.close() }
        httpServer = null
    }

    private suspend fun loadActiveChapterPage(
        chapterId: Long,
        pageIndex: Int,
    ): CastPagePayload? =
        withContext(Dispatchers.IO) {
            val chapter = activeChapter ?: return@withContext null
            if ((chapter.chapter.id ?: 0L) != chapterId) return@withContext null
            val page = chapter.pages?.getOrNull(pageIndex) ?: return@withContext null
            val streamProvider = page.stream ?: return@withContext null
            val bytes =
                runCatching {
                    streamProvider().use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            total += read
                            if (total > MAX_CAST_PAGE_BYTES) return@runCatching null
                            out.write(buf, 0, read)
                        }
                        out.toByteArray()
                    }
                }.getOrNull() ?: return@withContext null
            CastPagePayload(
                contentType = sniffImageContentType(bytes),
                bytes = bytes,
            )
        }

    companion object {
        private const val MAX_CAST_PAGE_BYTES = 32 * 1024 * 1024

        internal fun sniffImageContentType(bytes: ByteArray): String {
            if (bytes.size >= 4 &&
                bytes[0] == 0x89.toByte() &&
                bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() &&
                bytes[3] == 0x47.toByte()
            ) {
                return "image/png"
            }
            if (bytes.size >= 12 &&
                bytes[0] == 'R'.code.toByte() &&
                bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() &&
                bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() &&
                bytes[9] == 'E'.code.toByte() &&
                bytes[10] == 'B'.code.toByte() &&
                bytes[11] == 'P'.code.toByte()
            ) {
                return "image/webp"
            }
            if (bytes.size >= 3 &&
                bytes[0] == 'G'.code.toByte() &&
                bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte()
            ) {
                return "image/gif"
            }
            return "image/jpeg"
        }

        private fun findLanIpv4Address(): String? =
            runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
                var fallback: String? = null
                while (interfaces.hasMoreElements()) {
                    val iface = interfaces.nextElement()
                    if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress ?: continue
                            if (addr.isSiteLocalAddress) return@runCatching ip
                            if (fallback == null) fallback = ip
                        }
                    }
                }
                fallback
            }.getOrNull()
    }
}
