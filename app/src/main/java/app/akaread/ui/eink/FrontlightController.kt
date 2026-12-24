package app.akaread.ui.eink

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.reflect.Method
import kotlin.math.roundToInt

enum class FrontlightChannel {
    BRIGHTNESS,
    WARMTH,
}

enum class FrontlightEdge {
    LEFT,
    RIGHT,
}

data class FrontlightState(
    val brightnessPercent: Int = 50,
    val warmthPercent: Int = 50,
    val appliedToHardware: Boolean = false,
)

interface FrontlightHardwareBridge {
    val name: String

    fun isAvailable(): Boolean

    fun setBrightness(
        context: Any?,
        levelPercent: Int,
    ): Boolean

    fun setWarmth(
        context: Any?,
        levelPercent: Int,
    ): Boolean
}

class OnyxFrontlightBridge : FrontlightHardwareBridge {
    override val name: String = "onyx_frontlight"

    private data class ReflectionHandles(
        val controllerClass: Class<*>,
        val setColdMethod: Method?,
        val setWarmMethod: Method?,
    )

    private val handles: ReflectionHandles? by lazy {
        runCatching {
            val clazz = Class.forName("com.onyx.android.sdk.api.device.FrontLightController")
            val contextClass = Class.forName("android.content.Context")
            val setCold =
                runCatching {
                    clazz.getMethod("setColdLightDeviceValue", contextClass, Int::class.javaPrimitiveType)
                }.getOrNull()
            val setWarm =
                runCatching {
                    clazz.getMethod("setWarmLightDeviceValue", contextClass, Int::class.javaPrimitiveType)
                }.getOrNull()
            ReflectionHandles(clazz, setCold, setWarm)
        }.getOrNull()
    }

    override fun isAvailable(): Boolean = handles != null

    override fun setBrightness(
        context: Any?,
        levelPercent: Int,
    ): Boolean {
        val h = handles ?: return false
        val method = h.setColdMethod ?: return false
        if (context == null) return false
        val scaled = ((levelPercent.coerceIn(0, 100) / 100f) * 255f).roundToInt()
        return runCatching {
            method.invoke(null, context, scaled)
            true
        }.getOrDefault(false)
    }

    override fun setWarmth(
        context: Any?,
        levelPercent: Int,
    ): Boolean {
        val h = handles ?: return false
        val method = h.setWarmMethod ?: return false
        if (context == null) return false
        val scaled = ((levelPercent.coerceIn(0, 100) / 100f) * 255f).roundToInt()
        return runCatching {
            method.invoke(null, context, scaled)
            true
        }.getOrDefault(false)
    }
}

class FrontlightController(
    private val bridges: List<FrontlightHardwareBridge> = listOf(OnyxFrontlightBridge()),
    initialBrightness: Int = 50,
    initialWarmth: Int = 50,
) {
    private val _state =
        MutableStateFlow(
            FrontlightState(
                brightnessPercent = initialBrightness.coerceIn(MIN_PERCENT, MAX_PERCENT),
                warmthPercent = initialWarmth.coerceIn(MIN_PERCENT, MAX_PERCENT),
                appliedToHardware = false,
            ),
        )
    val state: StateFlow<FrontlightState> = _state.asStateFlow()

    val current: FrontlightState
        get() = _state.value

    fun activeBridge(): FrontlightHardwareBridge? = bridges.firstOrNull { it.isAvailable() }

    fun channelForEdge(edge: FrontlightEdge): FrontlightChannel =
        when (edge) {
            FrontlightEdge.LEFT -> FrontlightChannel.BRIGHTNESS
            FrontlightEdge.RIGHT -> FrontlightChannel.WARMTH
        }

    fun detectEdge(
        touchX: Float,
        viewportWidth: Float,
        edgeZoneFraction: Float = DEFAULT_EDGE_ZONE_FRACTION,
    ): FrontlightEdge? {
        if (viewportWidth <= 0f) return null
        val zone = (viewportWidth * edgeZoneFraction.coerceIn(0.05f, 0.4f))
        return when {
            touchX <= zone -> FrontlightEdge.LEFT
            touchX >= viewportWidth - zone -> FrontlightEdge.RIGHT
            else -> null
        }
    }

    /**
     * Adjusts the channel bound to [edge] (left = brightness, right = warmth).
     * Negative [deltaY] represents an upward swipe (increasing the value); positive [deltaY]
     * represents a downward swipe (decreasing the value).
     */
    fun applyEdgeSwipe(
        edge: FrontlightEdge,
        deltaY: Float,
        viewportHeight: Float,
        sensitivity: Float = 1.0f,
        context: Any? = null,
    ): FrontlightState {
        if (viewportHeight <= 0f) return _state.value
        val deltaPercent = ((-deltaY / viewportHeight) * 100f * sensitivity).roundToInt()
        return when (channelForEdge(edge)) {
            FrontlightChannel.BRIGHTNESS -> setBrightness(_state.value.brightnessPercent + deltaPercent, context)
            FrontlightChannel.WARMTH -> setWarmth(_state.value.warmthPercent + deltaPercent, context)
        }
    }

    fun setBrightness(
        percent: Int,
        context: Any? = null,
    ): FrontlightState {
        val clamped = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
        val applied = activeBridge()?.setBrightness(context, clamped) ?: false
        val updated = _state.value.copy(brightnessPercent = clamped, appliedToHardware = applied)
        _state.value = updated
        return updated
    }

    fun setWarmth(
        percent: Int,
        context: Any? = null,
    ): FrontlightState {
        val clamped = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
        val applied = activeBridge()?.setWarmth(context, clamped) ?: false
        val updated = _state.value.copy(warmthPercent = clamped, appliedToHardware = applied)
        _state.value = updated
        return updated
    }

    companion object {
        const val MIN_PERCENT = 0
        const val MAX_PERCENT = 100
        const val DEFAULT_EDGE_ZONE_FRACTION = 0.15f
    }
}
