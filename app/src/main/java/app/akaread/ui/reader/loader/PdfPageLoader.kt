package app.akaread.ui.reader.loader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.akaread.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.source.model.Page
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class PdfRenderConfig(
    val scale: Float = DEFAULT_RENDER_SCALE,
    val maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX,
    val backgroundColor: Int = Color.WHITE,
) {
    companion object {
        const val DEFAULT_RENDER_SCALE = 2.0f
        const val DEFAULT_MAX_DIMENSION_PX = 2560
    }
}

class PdfPageLoader(
    file: File,
    private val config: PdfRenderConfig = PdfRenderConfig(),
) : PageLoader() {
    // PdfRenderer allows only a single open PdfRenderer.Page at a time across the process.
    private val renderMutex = Mutex()
    private val closeLock = Any()
    private var activeUses = 0
    private var closeRequested = false
    private var closed = false
    private val fileDescriptor: ParcelFileDescriptor
    private val pdfRenderer: PdfRenderer

    init {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            pdfRenderer = PdfRenderer(pfd)
            fileDescriptor = pfd
        } catch (t: Throwable) {
            runCatching { pfd.close() }
            throw t
        }
    }

    override suspend fun getPages(): List<ReaderPage> =
        renderMutex.withLock {
            check(tryAcquireUse()) { "PdfPageLoader has been recycled" }
            try {
                val count = pdfRenderer.pageCount
                (0 until count).map { index ->
                    ReaderPage(index, pageFileName = "page_${index + 1}.png").apply {
                        stream = { ByteArrayInputStream(runBlocking { renderPagePngBytes(index) }) }
                        status = Page.State.READY
                    }
                }
            } finally {
                releaseUse()
            }
        }

    override suspend fun loadPage(page: ReaderPage) {
        check(!isRecycled)
    }

    suspend fun renderPagePngBytes(pageIndex: Int): ByteArray =
        renderMutex.withLock {
            if (!tryAcquireUse()) throw IOException("PdfPageLoader has been recycled")
            try {
                if (pageIndex < 0 || pageIndex >= pdfRenderer.pageCount) {
                    throw IOException("PDF page index out of bounds: $pageIndex")
                }
                pdfRenderer.openPage(pageIndex).use { page ->
                    val (targetWidth, targetHeight) =
                        computeRenderDimensions(
                            pageWidthPt = page.width,
                            pageHeightPt = page.height,
                            scale = config.scale,
                            maxDimensionPx = config.maxDimensionPx,
                        )
                    val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    try {
                        Canvas(bitmap).drawColor(config.backgroundColor)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val out = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        out.toByteArray()
                    } finally {
                        bitmap.recycle()
                    }
                }
            } finally {
                releaseUse()
            }
        }

    override fun recycle() {
        super.recycle()
        val shouldCloseNow =
            synchronized(closeLock) {
                closeRequested = true
                if (activeUses == 0 && !closed) {
                    closed = true
                    true
                } else {
                    false
                }
            }
        if (shouldCloseNow) {
            closeResources()
        }
    }

    private fun tryAcquireUse(): Boolean =
        synchronized(closeLock) {
            if (isRecycled || closeRequested || closed) {
                false
            } else {
                activeUses++
                true
            }
        }

    private fun releaseUse() {
        val shouldCloseNow =
            synchronized(closeLock) {
                activeUses--
                if (activeUses == 0 && closeRequested && !closed) {
                    closed = true
                    true
                } else {
                    false
                }
            }
        if (shouldCloseNow) {
            closeResources()
        }
    }

    private fun closeResources() {
        runCatching { pdfRenderer.close() }
        runCatching { fileDescriptor.close() }
    }

    companion object {
        internal fun computeRenderDimensions(
            pageWidthPt: Int,
            pageHeightPt: Int,
            scale: Float = PdfRenderConfig.DEFAULT_RENDER_SCALE,
            maxDimensionPx: Int = PdfRenderConfig.DEFAULT_MAX_DIMENSION_PX,
        ): Pair<Int, Int> {
            val safeWidth = pageWidthPt.coerceAtLeast(1)
            val safeHeight = pageHeightPt.coerceAtLeast(1)
            val safeScale = scale.coerceAtLeast(0.25f)
            val cap = maxDimensionPx.coerceAtLeast(64)

            val scaledWidth = (safeWidth * safeScale).roundToInt().coerceAtLeast(1)
            val scaledHeight = (safeHeight * safeScale).roundToInt().coerceAtLeast(1)
            val largest = max(scaledWidth, scaledHeight)
            if (largest <= cap) {
                return scaledWidth to scaledHeight
            }
            val factor = cap.toFloat() / largest.toFloat()
            return (scaledWidth * factor).roundToInt().coerceAtLeast(1) to
                (scaledHeight * factor).roundToInt().coerceAtLeast(1)
        }

        internal fun openFirstPageStream(
            file: File,
            config: PdfRenderConfig = PdfRenderConfig(scale = 1.0f, maxDimensionPx = 1024),
        ): InputStream? =
            runCatching {
                val loader = PdfPageLoader(file, config)
                try {
                    val bytes = runBlocking { loader.renderPagePngBytes(0) }
                    ByteArrayInputStream(bytes)
                } finally {
                    loader.recycle()
                }
            }.getOrNull()
    }
}
