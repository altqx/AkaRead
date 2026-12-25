package app.akaread.ui.reader.viewer.webtoon

import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import androidx.core.content.getSystemService
import app.akaread.di.AppGraph
import ca.mpreg.imagedecoder.ImageDecoder
import app.akaread.util.system.GLUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import timber.log.Timber
import java.io.InputStream

object WebtoonStripDecoder {
    private const val HIGH_RAM_BYTES_THRESHOLD = 6L * 1024 * 1024 * 1024

    private val decodeSemaphore: Semaphore by lazy {
        val permits =
            runCatching {
                val am = AppGraph.get().application.getSystemService<ActivityManager>()
                if (am == null) {
                    2
                } else {
                    val memInfo = ActivityManager.MemoryInfo()
                    am.getMemoryInfo(memInfo)
                    computeDecodePermits(
                        isLowRamDevice = am.isLowRamDevice,
                        totalMemBytes = memInfo.totalMem,
                    )
                }
            }.getOrDefault(2)
        Semaphore(permits)
    }

    internal fun computeDecodePermits(
        isLowRamDevice: Boolean,
        totalMemBytes: Long,
        availableProcessors: Int = Runtime.getRuntime().availableProcessors(),
    ): Int {
        if (isLowRamDevice) return 1
        return if (totalMemBytes >= HIGH_RAM_BYTES_THRESHOLD && availableProcessors >= 6) 3 else 2
    }

    val maxStripHeight: Int by lazy {
        clampMaxStripHeight(runCatching { GLUtil.maxTextureSize }.getOrDefault(DEFAULT_MAX_STRIP_HEIGHT))
    }

    suspend fun decode(
        openStream: () -> InputStream,
        cropBorders: Boolean,
        targetWidth: Int,
        maxStripHeight: Int = WebtoonStripDecoder.maxStripHeight,
    ): WebtoonStripImageView.StripsImage? {
        if (cropBorders) return null
        return decodeSemaphore.withPermit {
            currentCoroutineContext().ensureActive()
            val outcome =
                try {
                    decodeWithImageDecoder(openStream, targetWidth, maxStripHeight)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Timber.w(e, "ImageDecoder strip decode failed, falling back to BitmapRegionDecoder")
                    StripDecodeOutcome.Unavailable
                }
            when (outcome) {
                is StripDecodeOutcome.Decoded -> return@withPermit outcome.image
                StripDecodeOutcome.NotTallEnough -> return@withPermit null
                StripDecodeOutcome.Unavailable -> Unit
            }
            currentCoroutineContext().ensureActive()
            decodeWithBitmapRegionDecoder(openStream, targetWidth, maxStripHeight)
        }
    }

    private sealed interface StripDecodeOutcome {
        data class Decoded(
            val image: WebtoonStripImageView.StripsImage,
        ) : StripDecodeOutcome

        data object NotTallEnough : StripDecodeOutcome

        data object Unavailable : StripDecodeOutcome
    }

    private suspend fun decodeWithImageDecoder(
        openStream: () -> InputStream,
        targetWidth: Int,
        maxStripHeight: Int,
    ): StripDecodeOutcome =
        openStream().use { stream ->
            ImageDecoder.open(stream).use { decoder ->
                if (!shouldUseStripedRendering(decoder.width, decoder.height, isAnimated = false, maxStripHeight)) {
                    return StripDecodeOutcome.NotTallEnough
                }
                val plan = createStripPlan(decoder.width, decoder.height, targetWidth, maxStripHeight)
                val strips = ArrayList<Bitmap>(plan.slices.size)
                try {
                    for (slice in plan.slices) {
                        currentCoroutineContext().ensureActive()
                        val region = Rect(0, slice.top, decoder.width, slice.bottom)
                        val bitmap = decoder.decodeToBitmap(region, plan.sampleSize)
                        strips.add(bitmap)
                    }
                } catch (t: Throwable) {
                    strips.forEach { if (!it.isRecycled) it.recycle() }
                    throw t
                }
                StripDecodeOutcome.Decoded(WebtoonStripImageView.StripsImage(strips = strips))
            }
        }

    private suspend fun decodeWithBitmapRegionDecoder(
        openStream: () -> InputStream,
        targetWidth: Int,
        maxStripHeight: Int,
    ): WebtoonStripImageView.StripsImage? {
        val decoder =
            openStream().use { stream ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    BitmapRegionDecoder.newInstance(stream)
                } else {
                    @Suppress("DEPRECATION")
                    BitmapRegionDecoder.newInstance(stream, false)
                }
            } ?: return null
        try {
            if (!shouldUseStripedRendering(decoder.width, decoder.height, isAnimated = false, maxStripHeight)) {
                return null
            }
            val plan = createStripPlan(decoder.width, decoder.height, targetWidth, maxStripHeight)
            val options = BitmapFactory.Options().apply { inSampleSize = plan.sampleSize }
            val strips = ArrayList<Bitmap>(plan.slices.size)
            try {
                for (slice in plan.slices) {
                    currentCoroutineContext().ensureActive()
                    val region = Rect(0, slice.top, decoder.width, slice.bottom)
                    val bitmap =
                        decoder.decodeRegion(region, options)
                            ?: error("BitmapRegionDecoder returned null for region $region")
                    strips.add(bitmap)
                }
            } catch (t: Throwable) {
                strips.forEach { if (!it.isRecycled) it.recycle() }
                throw t
            }
            return WebtoonStripImageView.StripsImage(strips = strips)
        } finally {
            decoder.recycle()
        }
    }
}
