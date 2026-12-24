package app.akaread.ui.reader.viewer

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import androidx.viewpager.widget.ViewPager
import java.util.WeakHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

data class BookFoldTransform(
    val visible: Boolean,
    val translationX: Float,
    val translationY: Float,
    val pivotX: Float,
    val pivotY: Float,
    val rotationY: Float,
    val rotationX: Float,
    val alpha: Float,
    val foldShadeFactor: Float,
    val isOnTop: Boolean = false,
)

object BookFoldFlipMath {
    private const val MAX_SINGLE_PAGE_ANGLE = 90f
    private const val MAX_DOUBLE_PAGE_ANGLE = 180f
    private const val MAX_LEAF_SHADE = 0.34f
    private const val MAX_UNDER_SHADE = 0.42f

    fun compute(
        position: Float,
        width: Float,
        height: Float,
        isDoublePage: Boolean,
        isReversed: Boolean,
        isVertical: Boolean,
        intensity: Float,
    ): BookFoldTransform {
        val clampedIntensity = if (intensity.isFinite()) intensity.coerceIn(0f, 1f) else 0f
        if (width <= 0f || height <= 0f || !position.isFinite()) {
            return identity(width, height)
        }
        if (position <= -1f || position >= 1f) {
            return BookFoldTransform(
                visible = false,
                translationX = 0f,
                translationY = 0f,
                pivotX = width * 0.5f,
                pivotY = height * 0.5f,
                rotationY = 0f,
                rotationX = 0f,
                alpha = 0f,
                foldShadeFactor = 0f,
                isOnTop = false,
            )
        }
        if (abs(position) < 0.0005f) {
            return identity(width, height)
        }

        val absPos = abs(position).coerceIn(0f, 1f)

        if (isVertical) {
            val turningOut = position < 0f
            return if (turningOut) {
                val shade = (sin(absPos * PI * 0.5).toFloat() * MAX_LEAF_SHADE * clampedIntensity).coerceIn(0f, MAX_LEAF_SHADE)
                BookFoldTransform(
                    visible = true,
                    translationX = 0f,
                    translationY = -position * height,
                    pivotX = width * 0.5f,
                    pivotY = 0f,
                    rotationY = 0f,
                    rotationX = (-position * MAX_SINGLE_PAGE_ANGLE).coerceIn(0f, MAX_SINGLE_PAGE_ANGLE),
                    alpha = 1f,
                    foldShadeFactor = shade,
                    isOnTop = true,
                )
            } else {
                val underShade = (absPos * MAX_UNDER_SHADE * clampedIntensity).coerceIn(0f, MAX_UNDER_SHADE)
                BookFoldTransform(
                    visible = true,
                    translationX = 0f,
                    translationY = -position * height,
                    pivotX = width * 0.5f,
                    pivotY = height * 0.5f,
                    rotationY = 0f,
                    rotationX = 0f,
                    alpha = 1f,
                    foldShadeFactor = underShade,
                    isOnTop = false,
                )
            }
        }

        if (isDoublePage) {
            val visible = absPos < 0.5f
            val angle = position * MAX_DOUBLE_PAGE_ANGLE
            val shade = (sin(absPos * PI).toFloat() * MAX_LEAF_SHADE * clampedIntensity).coerceIn(0f, MAX_LEAF_SHADE)
            return BookFoldTransform(
                visible = visible,
                translationX = -position * width,
                translationY = 0f,
                pivotX = width * 0.5f,
                pivotY = height * 0.5f,
                rotationY = if (visible) angle else 0f,
                rotationX = 0f,
                alpha = if (visible) 1f else 0f,
                foldShadeFactor = if (visible) shade else 0f,
                isOnTop = visible,
            )
        }

        val spineOnRight = isReversed
        val turningOut = if (spineOnRight) position > 0f else position < 0f
        return if (turningOut) {
            val pivotX = if (spineOnRight) width else 0f
            val rotationY = (position * MAX_SINGLE_PAGE_ANGLE).coerceIn(-MAX_SINGLE_PAGE_ANGLE, MAX_SINGLE_PAGE_ANGLE)
            val shade = (sin(absPos * PI * 0.5).toFloat() * MAX_LEAF_SHADE * clampedIntensity).coerceIn(0f, MAX_LEAF_SHADE)
            BookFoldTransform(
                visible = true,
                translationX = -position * width,
                translationY = 0f,
                pivotX = pivotX,
                pivotY = height * 0.5f,
                rotationY = rotationY,
                rotationX = 0f,
                alpha = 1f,
                foldShadeFactor = shade,
                isOnTop = true,
            )
        } else {
            val underShade = (absPos * MAX_UNDER_SHADE * clampedIntensity).coerceIn(0f, MAX_UNDER_SHADE)
            BookFoldTransform(
                visible = true,
                translationX = -position * width,
                translationY = 0f,
                pivotX = width * 0.5f,
                pivotY = height * 0.5f,
                rotationY = 0f,
                rotationX = 0f,
                alpha = 1f,
                foldShadeFactor = underShade,
                isOnTop = false,
            )
        }
    }

    private fun identity(
        width: Float,
        height: Float,
    ): BookFoldTransform =
        BookFoldTransform(
            visible = true,
            translationX = 0f,
            translationY = 0f,
            pivotX = width * 0.5f,
            pivotY = height * 0.5f,
            rotationY = 0f,
            rotationX = 0f,
            alpha = 1f,
            foldShadeFactor = 0f,
            isOnTop = false,
        )
}

class BookFoldPageTransformer(
    private val isVertical: Boolean,
    private val isReversedProvider: () -> Boolean,
    private val isDoublePageProvider: () -> Boolean,
    private val intensityProvider: () -> Float,
) : ViewPager.PageTransformer {
    override fun transformPage(
        page: View,
        position: Float,
    ) {
        val width = page.width.toFloat()
        val height = page.height.toFloat()
        if (width <= 0f || height <= 0f) return

        val density = page.resources.displayMetrics.density.coerceAtLeast(1f)
        page.cameraDistance = maxOf(width, height) * CAMERA_DISTANCE_MULTIPLIER * density

        val transform =
            BookFoldFlipMath.compute(
                position = position,
                width = width,
                height = height,
                isDoublePage = isDoublePageProvider(),
                isReversed = isReversedProvider(),
                isVertical = isVertical,
                intensity = intensityProvider(),
            )

        page.visibility = if (transform.visible) View.VISIBLE else View.INVISIBLE
        page.translationX = transform.translationX
        page.translationY = transform.translationY
        page.translationZ = if (transform.isOnTop) 1f else 0f
        page.pivotX = transform.pivotX
        page.pivotY = transform.pivotY
        page.rotationY = transform.rotationY
        page.rotationX = transform.rotationX
        page.alpha = transform.alpha

        applyFoldShade(page, transform.foldShadeFactor)
    }

    companion object {
        private const val CAMERA_DISTANCE_MULTIPLIER = 16f
        private val shadeDrawables = WeakHashMap<View, ColorDrawable>()

        private fun applyFoldShade(
            page: View,
            foldShadeFactor: Float,
        ) {
            if (foldShadeFactor > 0.005f) {
                val drawable = shadeDrawables.getOrPut(page) { ColorDrawable(Color.BLACK) }
                drawable.alpha = (foldShadeFactor.coerceIn(0f, 0.7f) * 255f).roundToInt()
                if (page.foreground !== drawable) {
                    page.foreground = drawable
                }
            } else {
                clearFoldShade(page)
            }
        }

        private fun clearFoldShade(page: View) {
            val drawable = shadeDrawables[page] ?: return
            if (page.foreground === drawable) {
                page.foreground = null
            }
        }

        fun resetPage(page: View) {
            page.visibility = View.VISIBLE
            page.translationX = 0f
            page.translationY = 0f
            page.translationZ = 0f
            page.rotationY = 0f
            page.rotationX = 0f
            page.alpha = 1f
            clearFoldShade(page)
        }
    }
}

object SpreadPairingHelper {
    fun pairSpreadPages(
        pageCount: Int,
        lonePageIndices: Set<Int> = emptySet(),
        virtualBlankPageAtStart: Boolean = false,
    ): List<Pair<Int, Int?>> {
        if (pageCount <= 0) return emptyList()
        val result = mutableListOf<Pair<Int, Int?>>()
        var index = 0
        if (virtualBlankPageAtStart && index < pageCount) {
            result.add(index to null)
            index++
        }
        while (index < pageCount) {
            if (index in lonePageIndices) {
                result.add(index to null)
                index++
                continue
            }
            val next = index + 1
            if (next < pageCount && next !in lonePageIndices) {
                result.add(index to next)
                index += 2
            } else {
                result.add(index to null)
                index++
            }
        }
        return result
    }

    fun effectiveSpreadGapPx(
        hingeGapPx: Int,
        configuredSpreadGapPx: Int,
    ): Int = maxOf(hingeGapPx.coerceAtLeast(0), configuredSpreadGapPx.coerceAtLeast(0))
}
