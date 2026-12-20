package app.akaread.ui.reader.viewer.webgpu

import org.junit.Assert.assertEquals
import org.junit.Test

class WebGpuColorFilterLutTest {
    private fun lutRgb(
        data: FloatArray,
        size: Int,
        ri: Int,
        gi: Int,
        bi: Int,
    ): Triple<Float, Float, Float> {
        val idx = ((bi * size + gi) * size + ri) * 3
        return Triple(data[idx], data[idx + 1], data[idx + 2])
    }

    private fun assertRgb(
        expectedR: Float,
        expectedG: Float,
        expectedB: Float,
        actual: Triple<Float, Float, Float>,
        delta: Float = 1e-4f,
    ) {
        assertEquals(expectedR, actual.first, delta)
        assertEquals(expectedG, actual.second, delta)
        assertEquals(expectedB, actual.third, delta)
    }

    @Test
    fun colorMatrixLutMapsIdentityGrayscaleInvertAndCombinedInCubeOrder() {
        val size = 3
        val identity =
            floatArrayOf(
                1f, 0f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 1f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            )
        val grayscale =
            floatArrayOf(
                0.213f, 0.715f, 0.072f, 0f, 0f,
                0.213f, 0.715f, 0.072f, 0f, 0f,
                0.213f, 0.715f, 0.072f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            )
        val invert =
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            )
        val grayscaleAndInvert =
            floatArrayOf(
                -0.213f, -0.715f, -0.072f, 0f, 255f,
                -0.213f, -0.715f, -0.072f, 0f, 255f,
                -0.213f, -0.715f, -0.072f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            )

        val idLut = buildLutFromColorMatrix(identity, size)
        assertEquals(size, idLut.size)
        assertEquals(size * size * size * 3, idLut.data.size)
        assertRgb(1f, 0f, 0f, lutRgb(idLut.data, size, 2, 0, 0))
        assertRgb(0f, 0.5f, 1f, lutRgb(idLut.data, size, 0, 1, 2))

        val grayLut = buildLutFromColorMatrix(grayscale, size)
        assertRgb(0.213f, 0.213f, 0.213f, lutRgb(grayLut.data, size, 2, 0, 0))
        assertRgb(0.715f, 0.715f, 0.715f, lutRgb(grayLut.data, size, 0, 2, 0))
        assertRgb(0.072f, 0.072f, 0.072f, lutRgb(grayLut.data, size, 0, 0, 2))

        val invLut = buildLutFromColorMatrix(invert, size)
        assertRgb(1f, 1f, 1f, lutRgb(invLut.data, size, 0, 0, 0))
        assertRgb(0f, 0.5f, 1f, lutRgb(invLut.data, size, 2, 1, 0))
        assertRgb(0f, 0f, 0f, lutRgb(invLut.data, size, 2, 2, 2))

        val bothLut = buildLutFromColorMatrix(grayscaleAndInvert, size)
        assertRgb(1f - 0.213f, 1f - 0.213f, 1f - 0.213f, lutRgb(bothLut.data, size, 2, 0, 0))
        assertRgb(1f - 0.715f, 1f - 0.715f, 1f - 0.715f, lutRgb(bothLut.data, size, 0, 2, 0))
        assertRgb(0f, 0f, 0f, lutRgb(bothLut.data, size, 2, 2, 2))
    }

    @Test
    fun colorMatrixLutIncludesAlphaOffsetAndClampsToUnitRange() {
        val matrix =
            floatArrayOf(
                2f, 0f, 0f, 0.25f, 0f,
                0f, 1f, 0f, -0.5f, 0f,
                0f, 0f, 1f, 0f, 127.5f,
                0f, 0f, 0f, 1f, 0f,
            )
        val lut = buildLutFromColorMatrix(matrix, size = 2)
        assertRgb(0.25f, 0f, 0.5f, lutRgb(lut.data, 2, 0, 0, 0))
        assertRgb(1f, 0.5f, 1f, lutRgb(lut.data, 2, 1, 1, 1))
    }

    @Test(expected = IllegalArgumentException::class)
    fun colorMatrixLutRejectsShortMatrix() {
        buildLutFromColorMatrix(FloatArray(19))
    }

    @Test
    fun spreadOffsetShiftsParityBeforeAndAfterLonePage() {
        fun isAnchor(
            index: Int,
            previousLone: Int?,
            shifted: Boolean,
        ): Boolean {
            val offset = spreadOffset(index, previousLone, shifted)
            return offset >= 0 && offset % 2 == 0
        }

        assertEquals(listOf(false, true, false, true), (0..3).map { isAnchor(it, null, shifted = false) })
        assertEquals(listOf(true, false, true, false), (0..3).map { isAnchor(it, null, shifted = true) })

        assertEquals(listOf(true, false, true, false), (3..6).map { isAnchor(it, 2, shifted = false) })
        assertEquals(listOf(false, true, false, true), (3..6).map { isAnchor(it, 2, shifted = true) })
    }
}
