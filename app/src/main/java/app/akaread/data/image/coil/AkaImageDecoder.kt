package app.akaread.data.image.coil

import ca.mpreg.imagedecoder.ImageDecoder
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.size.isOriginal
import coil3.size.pxOrElse
import app.akaread.util.system.ImageUtil
import okio.BufferedSource

/**
 * A [Decoder] that uses built-in [ImageDecoder] to decode images that is not supported by the system.
 */
class AkaImageDecoder(
    private val resources: ImageSource,
    private val options: Options,
) : Decoder {
    override suspend fun decode(): DecodeResult {
        var sampleSize = 1
        val bitmap =
            resources.sourceOrNull()?.use { source ->
                ImageDecoder.open(source.inputStream()).use { decoder ->
                    val srcWidth = decoder.width
                    val srcHeight = decoder.height
                    check(srcWidth > 0 && srcHeight > 0) { "Failed to initialize decoder." }
                    sampleSize =
                        if (options.size.isOriginal) {
                            1
                        } else {
                            val dstWidth = options.size.width.pxOrElse { srcWidth }
                            val dstHeight = options.size.height.pxOrElse { srcHeight }
                            DecodeUtils
                                .calculateInSampleSize(
                                    srcWidth = srcWidth,
                                    srcHeight = srcHeight,
                                    dstWidth = dstWidth,
                                    dstHeight = dstHeight,
                                    scale = options.scale,
                                ).coerceAtLeast(1)
                        }
                    decoder.decodeToBitmap(null, sampleSize)
                }
            }

        check(bitmap != null) { "Failed to decode image." }

        return DecodeResult(
            image = bitmap.asImage(),
            isSampled = sampleSize > 1,
        )
    }

    class Factory : Decoder.Factory {
        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader,
        ): Decoder? {
            if (!isApplicable(result.source.source())) return null
            return AkaImageDecoder(result.source, options)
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
