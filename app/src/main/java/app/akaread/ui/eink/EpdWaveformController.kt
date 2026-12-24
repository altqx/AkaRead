package app.akaread.ui.eink

import java.lang.reflect.Method
import kotlin.math.hypot

enum class EpdWaveformMode {
    GC16,
    REGAL,
    DU,
    A2,
    ANIMATION,
    AUTO,
}

enum class EpdAction {
    PAGE_TURN,
    MICRO_HUD_TICK,
    PINCH_OR_PAN_START,
    PINCH_OR_PAN_END,
    FULL_REFRESH,
}

data class EpdDispatchResult(
    val action: EpdAction,
    val waveformMode: EpdWaveformMode,
    val triggeredFullRefresh: Boolean,
    val appliedToHardware: Boolean,
    val bridgeName: String?,
)

interface EpdHardwareBridge {
    val name: String

    fun isAvailable(): Boolean

    fun applyWaveform(
        view: Any?,
        mode: EpdWaveformMode,
    ): Boolean

    fun triggerFullRefresh(view: Any?): Boolean
}

class OnyxEpdBridge : EpdHardwareBridge {
    override val name: String = "onyx"

    private data class ReflectionHandles(
        val epdControllerClass: Class<*>,
        val updateModeClass: Class<*>,
        val setViewDefaultUpdateMode: Method?,
        val repaintEveryThing: Method?,
    )

    private val handles: ReflectionHandles? by lazy {
        runCatching {
            val controllerClass = Class.forName("com.onyx.android.sdk.api.device.epd.EpdController")
            val updateModeClass = Class.forName("com.onyx.android.sdk.api.device.epd.UpdateMode")
            val viewClass = Class.forName("android.view.View")
            val setMode =
                runCatching {
                    controllerClass.getMethod("setViewDefaultUpdateMode", viewClass, updateModeClass)
                }.getOrNull()
            val repaint =
                runCatching {
                    controllerClass.getMethod("repaintEveryThing", updateModeClass)
                }.getOrNull()
            ReflectionHandles(controllerClass, updateModeClass, setMode, repaint)
        }.getOrNull()
    }

    override fun isAvailable(): Boolean = handles != null

    override fun applyWaveform(
        view: Any?,
        mode: EpdWaveformMode,
    ): Boolean {
        val h = handles ?: return false
        val method = h.setViewDefaultUpdateMode ?: return false
        if (view == null) return false
        val enumName = mapOnyxUpdateModeName(mode)
        val enumConstant = resolveEnumConstant(h.updateModeClass, enumName) ?: return false
        return runCatching {
            method.invoke(null, view, enumConstant)
            true
        }.getOrDefault(false)
    }

    override fun triggerFullRefresh(view: Any?): Boolean {
        val h = handles ?: return false
        val method = h.repaintEveryThing ?: return false
        val gcConstant = resolveEnumConstant(h.updateModeClass, "GC") ?: return false
        return runCatching {
            method.invoke(null, gcConstant)
            true
        }.getOrDefault(false)
    }

    private fun mapOnyxUpdateModeName(mode: EpdWaveformMode): String =
        when (mode) {
            EpdWaveformMode.GC16 -> "GC"
            EpdWaveformMode.REGAL -> "REGAL"
            EpdWaveformMode.DU -> "DU"
            EpdWaveformMode.A2 -> "A2"
            EpdWaveformMode.ANIMATION -> "ANIMATION"
            EpdWaveformMode.AUTO -> "NONE"
        }

    private fun resolveEnumConstant(
        enumClass: Class<*>,
        name: String,
    ): Any? = enumClass.enumConstants?.firstOrNull { (it as? Enum<*>)?.name == name }
}

class QualcommEpdBridge : EpdHardwareBridge {
    override val name: String = "qualcomm"

    private data class ReflectionHandles(
        val controllerClass: Class<*>,
        val setModeMethod: Method?,
        val fullRefreshMethod: Method?,
    )

    private val handles: ReflectionHandles? by lazy {
        val candidates =
            listOf(
                "com.qualcomm.qti.epd.EpdController",
                "android.epd.EpdController",
            )
        candidates.firstNotNullOfOrNull { className ->
            runCatching {
                val clazz = Class.forName(className)
                val setMode =
                    runCatching { clazz.getMethod("setEpdMode", Int::class.javaPrimitiveType) }.getOrNull()
                val fullRefresh =
                    runCatching { clazz.getMethod("triggerFullRefresh") }.getOrNull()
                ReflectionHandles(clazz, setMode, fullRefresh)
            }.getOrNull()
        }
    }

    override fun isAvailable(): Boolean = handles != null

    override fun applyWaveform(
        view: Any?,
        mode: EpdWaveformMode,
    ): Boolean {
        val h = handles ?: return false
        val method = h.setModeMethod ?: return false
        val code = mapQualcommModeCode(mode)
        return runCatching {
            method.invoke(null, code)
            true
        }.getOrDefault(false)
    }

    override fun triggerFullRefresh(view: Any?): Boolean {
        val h = handles ?: return false
        val method = h.fullRefreshMethod ?: return false
        return runCatching {
            method.invoke(null)
            true
        }.getOrDefault(false)
    }

    private fun mapQualcommModeCode(mode: EpdWaveformMode): Int =
        when (mode) {
            EpdWaveformMode.AUTO -> 0
            EpdWaveformMode.DU -> 1
            EpdWaveformMode.GC16 -> 2
            EpdWaveformMode.REGAL -> 3
            EpdWaveformMode.A2 -> 4
            EpdWaveformMode.ANIMATION -> 5
        }
}

class EpdWaveformController(
    private val bridges: List<EpdHardwareBridge> = listOf(OnyxEpdBridge(), QualcommEpdBridge()),
    var preferRegalForPageTurns: Boolean = false,
    var panWaveformMode: EpdWaveformMode = EpdWaveformMode.A2,
    var fullRefreshEveryNPages: Int = DEFAULT_FULL_REFRESH_INTERVAL,
) {
    var pageTurnsSinceFullRefresh: Int = 0
        private set

    fun activeBridge(): EpdHardwareBridge? = bridges.firstOrNull { it.isAvailable() }

    fun resolveWaveform(action: EpdAction): EpdWaveformMode =
        when (action) {
            EpdAction.PAGE_TURN -> if (preferRegalForPageTurns) EpdWaveformMode.REGAL else EpdWaveformMode.GC16
            EpdAction.MICRO_HUD_TICK -> EpdWaveformMode.DU
            EpdAction.PINCH_OR_PAN_START ->
                if (panWaveformMode == EpdWaveformMode.ANIMATION) {
                    EpdWaveformMode.ANIMATION
                } else {
                    EpdWaveformMode.A2
                }
            EpdAction.PINCH_OR_PAN_END -> EpdWaveformMode.GC16
            EpdAction.FULL_REFRESH -> EpdWaveformMode.GC16
        }

    fun dispatch(
        action: EpdAction,
        view: Any? = null,
    ): EpdDispatchResult {
        val waveform = resolveWaveform(action)
        val bridge = activeBridge()
        var triggeredFullRefresh = false

        when (action) {
            EpdAction.PAGE_TURN -> {
                pageTurnsSinceFullRefresh++
                if (fullRefreshEveryNPages > 0 && pageTurnsSinceFullRefresh >= fullRefreshEveryNPages) {
                    triggeredFullRefresh = true
                    pageTurnsSinceFullRefresh = 0
                }
            }
            EpdAction.FULL_REFRESH -> {
                triggeredFullRefresh = true
                pageTurnsSinceFullRefresh = 0
            }
            else -> Unit
        }

        val applied =
            if (bridge != null) {
                if (triggeredFullRefresh) {
                    bridge.triggerFullRefresh(view)
                } else {
                    bridge.applyWaveform(view, waveform)
                }
            } else {
                false
            }

        return EpdDispatchResult(
            action = action,
            waveformMode = waveform,
            triggeredFullRefresh = triggeredFullRefresh,
            appliedToHardware = applied,
            bridgeName = bridge?.name,
        )
    }

    fun resetCadence() {
        pageTurnsSinceFullRefresh = 0
    }

    companion object {
        const val DEFAULT_FULL_REFRESH_INTERVAL = 6
    }
}

data class PanGuardDecision(
    val shouldRedraw: Boolean,
    val flushDx: Float = 0f,
    val flushDy: Float = 0f,
    val epdAction: EpdAction? = null,
)

class DeferredPanGuard(
    private val minRedrawIntervalMs: Long = 120L,
    private val minDeltaPx: Float = 24f,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private var isPanning: Boolean = false
    private var lastRedrawMs: Long = 0L
    private var pendingDx: Float = 0f
    private var pendingDy: Float = 0f

    fun onPanStart(nowMs: Long = clockMs()): PanGuardDecision {
        isPanning = true
        lastRedrawMs = nowMs
        pendingDx = 0f
        pendingDy = 0f
        return PanGuardDecision(
            shouldRedraw = false,
            epdAction = EpdAction.PINCH_OR_PAN_START,
        )
    }

    fun onPanDelta(
        dx: Float,
        dy: Float,
        nowMs: Long = clockMs(),
    ): PanGuardDecision {
        if (!isPanning) {
            onPanStart(nowMs)
        }
        pendingDx += dx
        pendingDy += dy
        val elapsed = nowMs - lastRedrawMs
        val distance = hypot(pendingDx.toDouble(), pendingDy.toDouble()).toFloat()
        if (elapsed >= minRedrawIntervalMs && distance >= minDeltaPx) {
            val outDx = pendingDx
            val outDy = pendingDy
            pendingDx = 0f
            pendingDy = 0f
            lastRedrawMs = nowMs
            return PanGuardDecision(
                shouldRedraw = true,
                flushDx = outDx,
                flushDy = outDy,
                epdAction = null,
            )
        }
        return PanGuardDecision(shouldRedraw = false)
    }

    fun onPanEnd(nowMs: Long = clockMs()): PanGuardDecision {
        val outDx = pendingDx
        val outDy = pendingDy
        val hadPending = outDx != 0f || outDy != 0f
        isPanning = false
        pendingDx = 0f
        pendingDy = 0f
        lastRedrawMs = nowMs
        return PanGuardDecision(
            shouldRedraw = hadPending,
            flushDx = outDx,
            flushDy = outDy,
            epdAction = EpdAction.PINCH_OR_PAN_END,
        )
    }
}
