package app.akaread.ui.reader.viewer

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

data class BookCurlFrame(
    val progress: Float,
    val width: Float,
    val height: Float,
    val isDoublePage: Boolean,
    val isReversed: Boolean,
    val intensity: Float,
    val tiltRadians: Float,
    val leafWidth: Float,
    val spineX: Float,
    val peelSign: Float,
    val radius: Float,
    val foldU: Float,
    val crestU: Float,
    val crestScreenX: Float,
    val trailScreenX: Float,
    val castShadowWidthPx: Float,
    val castShadowAlpha: Float,
    val backShadowWidthPx: Float,
    val backShadowAlpha: Float,
    val crestSheenAlpha: Float,
)

object BookCurlGeometry {
    const val MESH_COLS = 48
    const val MESH_ROWS = 8
    const val VERTEX_COUNT = (MESH_COLS + 1) * (MESH_ROWS + 1)
    const val MAX_TILT_RADIANS = 0.16f

    private const val HALF_PI = (PI * 0.5).toFloat()
    private const val PI_F = PI.toFloat()

    fun computeFrame(
        progress: Float,
        width: Float,
        height: Float,
        isDoublePage: Boolean,
        isReversed: Boolean,
        intensity: Float,
        tiltRadians: Float = 0f,
    ): BookCurlFrame {
        val t = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
        val safeW = if (width.isFinite() && width > 0f) width else 0f
        val safeH = if (height.isFinite() && height > 0f) height else 0f
        val clampedIntensity = if (intensity.isFinite()) intensity.coerceIn(0f, 1f) else 0f
        val safeTilt =
            if (tiltRadians.isFinite()) {
                (tiltRadians * sin(t * PI).toFloat()).coerceIn(-MAX_TILT_RADIANS, MAX_TILT_RADIANS)
            } else {
                0f
            }

        val leafW = if (isDoublePage) safeW * 0.5f else safeW
        val spineX =
            when {
                isDoublePage -> safeW * 0.5f
                isReversed -> safeW
                else -> 0f
            }
        val peelSign = if (isReversed) -1f else 1f

        val sinWave = sin(t * PI).toFloat().coerceIn(0f, 1f)
        val maxRadius = leafW * if (isDoublePage) 0.14f else 0.12f
        val minRadius = (leafW * 0.008f).coerceAtLeast(0.5f)
        val radius = (minRadius + (maxRadius - minRadius) * sinWave.pow(0.7f)).coerceAtLeast(0.5f)

        val foldU =
            if (isDoublePage) {
                leafW * (1f - t) - HALF_PI * radius * sinWave
            } else {
                leafW * (1f - t) - HALF_PI * radius * t
            }
        val crestU = foldU + HALF_PI * radius
        val crestScreenX = spineX + peelSign * (foldU + radius)
        val trailU = (2f * foldU + PI_F * radius - leafW)
        val trailScreenX = spineX + peelSign * trailU

        val shadowEase = sinWave.pow(0.55f)
        val castShadowWidth = leafW * 0.17f * shadowEase * (0.4f + 0.6f * clampedIntensity)
        val castShadowAlpha = (0.44f * shadowEase * clampedIntensity).coerceIn(0f, 0.65f)
        val backShadowWidth = leafW * 0.08f * shadowEase * (0.4f + 0.6f * clampedIntensity)
        val backShadowAlpha = (0.24f * shadowEase * clampedIntensity).coerceIn(0f, 0.45f)
        val crestSheenAlpha = (0.22f * shadowEase * clampedIntensity).coerceIn(0f, 0.35f)

        return BookCurlFrame(
            progress = t,
            width = safeW,
            height = safeH,
            isDoublePage = isDoublePage,
            isReversed = isReversed,
            intensity = clampedIntensity,
            tiltRadians = safeTilt,
            leafWidth = leafW,
            spineX = spineX,
            peelSign = peelSign,
            radius = radius,
            foldU = foldU,
            crestU = crestU,
            crestScreenX = crestScreenX,
            trailScreenX = trailScreenX,
            castShadowWidthPx = castShadowWidth,
            castShadowAlpha = castShadowAlpha,
            backShadowWidthPx = backShadowWidth,
            backShadowAlpha = backShadowAlpha,
            crestSheenAlpha = crestSheenAlpha,
        )
    }

    /**
     * Evaluates the cylindrical deformation of a point in leaf-local space `(u, v)` -> `(u', v', z', isBack)`.
     */
    fun deformPoint(
        frame: BookCurlFrame,
        u: Float,
        v: Float,
        out: FloatArray,
    ): Boolean {
        val r = frame.radius
        val cosTilt = cos(frame.tiltRadians)
        val sinTilt = sin(frame.tiltRadians)
        val anchorY = frame.height * 0.5f
        val d = (u - frame.foldU) * cosTilt + (v - anchorY) * sinTilt

        val dPrime: Float
        val zPrime: Float
        val isBack: Boolean
        when {
            d <= 0f -> {
                dPrime = d
                zPrime = 0f
                isBack = false
            }
            d < PI_F * r -> {
                val theta = d / r
                dPrime = r * sin(theta)
                zPrime = r * (1f - cos(theta))
                isBack = theta > HALF_PI
            }
            else -> {
                dPrime = PI_F * r - d
                zPrime = 2f * r
                isBack = true
            }
        }
        val delta = dPrime - d
        out[0] = u + delta * cosTilt
        out[1] = v + delta * sinTilt
        out[2] = zPrime
        return isBack
    }

    /**
     * Populates mesh vertices and per-vertex modulation colors for the **front** face of the curling leaf
     * (`fromBitmap`). Columns beyond the cylinder crest collapse onto the crest silhouette.
     */
    fun fillFrontMesh(
        frame: BookCurlFrame,
        verts: FloatArray,
        colors: IntArray,
        cols: Int = MESH_COLS,
        rows: Int = MESH_ROWS,
    ) {
        val w = frame.width
        val h = frame.height
        val r = frame.radius
        val halfPiR = HALF_PI * r
        val cosTilt = cos(frame.tiltRadians)
        val sinTilt = sin(frame.tiltRadians)
        val anchorY = h * 0.5f
        val spineX = frame.spineX
        val peelSign = frame.peelSign
        val intensity = frame.intensity

        var vIdx = 0
        var cIdx = 0
        for (row in 0..rows) {
            val v = (row.toFloat() / rows) * h
            for (col in 0..cols) {
                val texX = (col.toFloat() / cols) * w
                val rawU = (texX - spineX) * peelSign
                val u = if (frame.isDoublePage) rawU.coerceAtLeast(0f) else rawU
                val d = (u - frame.foldU) * cosTilt + (v - anchorY) * sinTilt

                val dPrime: Float
                val brightness: Float
                when {
                    d <= 0f -> {
                        dPrime = d
                        brightness = 1f
                    }
                    d <= halfPiR -> {
                        val theta = d / r
                        dPrime = r * sin(theta)
                        brightness = 1f - 0.18f * (1f - cos(theta)) * intensity
                    }
                    else -> {
                        dPrime = r
                        brightness = 1f - 0.18f * intensity
                    }
                }
                val delta = dPrime - d
                val uPrime = u + delta * cosTilt
                val vPrime = v + delta * sinTilt

                verts[vIdx++] = spineX + peelSign * uPrime
                verts[vIdx++] = vPrime
                colors[cIdx++] = shadeGrey(brightness)
            }
        }
    }

    /**
     * Populates mesh vertices and per-vertex modulation colors for the **back** face of the curling leaf.
     *
     * - Single-page mode samples `fromBitmap` directly (the fold geometry mirrors it horizontally).
     * - Double-page mode samples `toBitmap`'s opposite half with `u = (spineX - texX) * peelSign`,
     *   so the incoming opposite page unfolds un-mirrored and lands 1:1 pixel-exact at `t = 1`.
     */
    fun fillBackMesh(
        frame: BookCurlFrame,
        verts: FloatArray,
        colors: IntArray,
        cols: Int = MESH_COLS,
        rows: Int = MESH_ROWS,
    ) {
        val w = frame.width
        val h = frame.height
        val r = frame.radius
        val halfPiR = HALF_PI * r
        val piR = PI_F * r
        val cosTilt = cos(frame.tiltRadians)
        val sinTilt = sin(frame.tiltRadians)
        val anchorY = h * 0.5f
        val spineX = frame.spineX
        val peelSign = frame.peelSign
        val intensity = frame.intensity

        var vIdx = 0
        var cIdx = 0
        for (row in 0..rows) {
            val v = (row.toFloat() / rows) * h
            for (col in 0..cols) {
                val texX = (col.toFloat() / cols) * w
                val rawU =
                    if (frame.isDoublePage) {
                        (spineX - texX) * peelSign
                    } else {
                        (texX - spineX) * peelSign
                    }
                val u = if (frame.isDoublePage) rawU.coerceAtLeast(0f) else rawU
                val d = (u - frame.foldU) * cosTilt + (v - anchorY) * sinTilt

                val dPrime: Float
                val brightness: Float
                when {
                    d < halfPiR -> {
                        dPrime = r
                        brightness = 1f - 0.28f * intensity
                    }
                    d < piR -> {
                        val theta = d / r
                        dPrime = r * sin(theta)
                        val trough = ((PI_F - theta) / HALF_PI).coerceIn(0f, 1f)
                        val crestLift = sin(((theta - HALF_PI) / HALF_PI) * PI_F).coerceIn(0f, 1f)
                        val shade = (1f - 0.28f * trough * intensity + 0.06f * crestLift * intensity).coerceIn(0.65f, 1f)
                        brightness = shade
                    }
                    else -> {
                        dPrime = piR - d
                        val flatShade = if (frame.isDoublePage) 1f else (1f - 0.05f * intensity)
                        brightness = flatShade
                    }
                }
                val delta = dPrime - d
                val uPrime = u + delta * cosTilt
                val vPrime = v + delta * sinTilt

                verts[vIdx++] = spineX + peelSign * uPrime
                verts[vIdx++] = vPrime
                colors[cIdx++] = shadeGrey(brightness)
            }
        }
    }

    /**
     * Computes horizontal clip bounds `[left, right]` in screen X for the stationary/revealed halves
     * and the front/back curl regions.
     */
    fun hasVisibleBackside(frame: BookCurlFrame): Boolean {
        if (frame.leafWidth <= 0f || frame.progress <= 0.0005f) return false
        return frame.crestU < frame.leafWidth
    }

    fun computeTiltRadiansFromDrag(
        dragDeltaY: Float,
        viewportHeight: Float,
    ): Float {
        if (viewportHeight <= 0f || !dragDeltaY.isFinite()) return 0f
        val normalized = (dragDeltaY / viewportHeight).coerceIn(-1f, 1f)
        return (normalized * MAX_TILT_RADIANS).coerceIn(-MAX_TILT_RADIANS, MAX_TILT_RADIANS)
    }

    fun leadingPageLeft(
        scrollX: Int,
        positionOffset: Float,
        pageWidth: Int,
    ): Int = scrollX - (positionOffset * pageWidth).roundToInt()

    fun isCurlActive(positionOffset: Float): Boolean =
        positionOffset.isFinite() && positionOffset > 0.0005f && positionOffset < 0.9995f

    private fun shadeGrey(brightness: Float): Int {
        val c = (brightness.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (c shl 16) or (c shl 8) or c
    }

    fun approxEqual(
        a: Float,
        b: Float,
        eps: Float = 1e-3f,
    ): Boolean = abs(a - b) <= eps
}
