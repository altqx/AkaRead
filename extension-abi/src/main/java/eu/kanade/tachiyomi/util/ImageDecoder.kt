package eu.kanade.tachiyomi.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Paint
import java.io.IOException
import java.io.InputStream
import ca.mpreg.imagedecoder.ImageDecoder as NativeImageDecoder

/**
 * Decodes images using the app-provided native image decoder.
 *
 * @since extensions-lib 1.7
 */
object ImageDecoder {
    /**
     * Decodes [stream] into an sRGB [Bitmap.Config.ARGB_8888] bitmap.
     *
     * @throws IOException if the stream cannot be read or decoded.
     */
    @Throws(IOException::class)
    fun decode(stream: InputStream): Bitmap =
        try {
            NativeImageDecoder.open(stream).use { decoder ->
                val decoded = decoder.decodeToBitmap()
                if (decoded.config == Bitmap.Config.ARGB_8888) {
                    decoded
                } else {
                    toSrgbArgb8888(decoded)
                }
            }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Failed to decode image", e)
        }

    private fun toSrgbArgb8888(source: Bitmap): Bitmap {
        var target: Bitmap? = null
        try {
            val converted =
                Bitmap.createBitmap(
                    source.width,
                    source.height,
                    Bitmap.Config.ARGB_8888,
                    source.hasAlpha(),
                    ColorSpace.get(ColorSpace.Named.SRGB),
                )
            target = converted
            Canvas(converted).drawBitmap(source, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
            return converted
        } catch (e: Throwable) {
            target?.takeUnless { it.isRecycled }?.recycle()
            throw e
        } finally {
            if (!source.isRecycled) {
                source.recycle()
            }
        }
    }
}
