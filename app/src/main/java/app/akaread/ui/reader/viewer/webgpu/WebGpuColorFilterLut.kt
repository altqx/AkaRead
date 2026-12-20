package app.akaread.ui.reader.viewer.webgpu

import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import ca.mpreg.webgpuviewer.filter.Lut3d

internal fun buildLutFromColorMatrix(
    matrix: FloatArray,
    size: Int = 9,
): Lut3d {
    require(matrix.size >= 20) { "ColorMatrix must have at least 20 elements, got ${matrix.size}" }
    require(size >= 2) { "LUT size must be >= 2, got $size" }

    val data = FloatArray(size * size * size * 3)
    val max = (size - 1).toFloat()
    var out = 0
    for (bi in 0 until size) {
        val b = bi / max
        for (gi in 0 until size) {
            val g = gi / max
            for (ri in 0 until size) {
                val r = ri / max
                data[out++] = (matrix[0] * r + matrix[1] * g + matrix[2] * b + matrix[3] + matrix[4] / 255f).coerceIn(0f, 1f)
                data[out++] = (matrix[5] * r + matrix[6] * g + matrix[7] * b + matrix[8] + matrix[9] / 255f).coerceIn(0f, 1f)
                data[out++] = (matrix[10] * r + matrix[11] * g + matrix[12] * b + matrix[13] + matrix[14] / 255f).coerceIn(0f, 1f)
            }
        }
    }
    return Lut3d(size, data)
}

internal fun buildLutFromColorFilter(filter: ColorFilter?): Lut3d? {
    val matrixFilter = filter as? ColorMatrixColorFilter ?: return null
    val matrix = ColorMatrix().also(matrixFilter::getColorMatrix).array
    return buildLutFromColorMatrix(matrix)
}

internal fun spreadOffset(
    index: Int,
    previousLoneIndex: Int?,
    shifted: Boolean,
): Int {
    val baseStart = if (previousLoneIndex != null) previousLoneIndex + 1 else 1
    val start = if (shifted) baseStart - 1 else baseStart
    return index - start
}
