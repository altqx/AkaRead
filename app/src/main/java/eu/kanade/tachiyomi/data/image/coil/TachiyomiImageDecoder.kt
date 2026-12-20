package eu.kanade.tachiyomi.data.image.coil

import ca.mpreg.imagedecoder.ImageDecoder
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import eu.kanade.tachiyomi.util.system.ImageUtil
import okio.BufferedSource

/**
 * A [Decoder] that uses built-in [ImageDecoder] to decode images that is not supported by the system.
 */
class TachiyomiImageDecoder(
    private val resources: ImageSource,
    private val options: Options,
) : Decoder {
    override suspend fun decode(): DecodeResult {
        val bitmap =
            resources.sourceOrNull()?.use { source ->
                ImageDecoder.open(source.inputStream()).use { decoder ->
                    check(decoder.width > 0 && decoder.height > 0) { "Failed to initialize decoder." }
                    decoder.decodeToBitmap()
                }
            }

        check(bitmap != null) { "Failed to decode image." }

        return DecodeResult(
            image = bitmap.asImage(),
            isSampled = false,
        )
    }

    class Factory : Decoder.Factory {
        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader,
        ): Decoder? {
            if (!isApplicable(result.source.source())) return null
            return TachiyomiImageDecoder(result.source, options)
        }

        private fun isApplicable(source: BufferedSource): Boolean {
            val type =
                source.peek().inputStream().use {
                    ImageUtil.findImageType(it)
                }
            return when (type) {
                ImageUtil.ImageType.AVIF, ImageUtil.ImageType.JXL, ImageUtil.ImageType.HEIF -> true
                else -> false
            }
        }

        override fun equals(other: Any?) = other is Factory

        override fun hashCode() = javaClass.hashCode()
    }
}
