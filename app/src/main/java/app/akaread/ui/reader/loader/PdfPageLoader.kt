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
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt

data class PdfRenderConfig(
    val scale: Float = DEFAULT_RENDER_SCALE,
    val maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX,
    val backgroundColor: Int = Color.WHITE,
    val jpegQuality: Int = DEFAULT_JPEG_QUALITY,
) {
    companion object {
        const val DEFAULT_RENDER_SCALE = 2.0f
        const val DEFAULT_MAX_DIMENSION_PX = 2560
        const val DEFAULT_JPEG_QUALITY = 92
    }
}

class PdfPageLoader(
    file: File,
    private val config: PdfRenderConfig = PdfRenderConfig(),
    cacheParentDir: File? = null,
    maxCachedPages: Int = DEFAULT_MAX_CACHED_PAGES,
) : PageLoader() {
    // PdfRenderer allows only a single open PdfRenderer.Page at a time across the process.
    private val renderMutex = Mutex()
    private val closeLock = Any()
    private var activeUses = 0
    private var closeRequested = false
    private var closed = false
    private val fileDescriptor: ParcelFileDescriptor
    private val pdfRenderer: PdfRenderer
    private val renderDiskCache: PdfRenderDiskCache? =
        cacheParentDir?.let { parent ->
            PdfRenderDiskCache(
                cacheDir = File(File(parent, PDF_RENDER_CACHE_DIR), UUID.randomUUID().toString()),
                maxEntries = maxCachedPages,
            )
        }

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
                    ReaderPage(index, pageFileName = "page_${index + 1}.jpg").apply {
                        stream = { openPageStream(index) }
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

    override suspend fun getPageDimensions(index: Int): Pair<Int, Int>? =
        renderMutex.withLock {
            if (!tryAcquireUse()) return@withLock null
            try {
                if (index < 0 || index >= pdfRenderer.pageCount) return@withLock null
                pdfRenderer.openPage(index).use { page ->
                    computeRenderDimensions(
                        pageWidthPt = page.width,
                        pageHeightPt = page.height,
                        scale = config.scale,
                        maxDimensionPx = config.maxDimensionPx,
                    )
                }
            } finally {
                releaseUse()
            }
        }

    private fun openPageStream(pageIndex: Int): InputStream {
        val diskCache = renderDiskCache
            ?: return ByteArrayInputStream(runBlocking { renderPageJpegBytes(pageIndex) })
        val cachedFile = runBlocking { diskCache.getOrRender(pageIndex) { tmp -> renderPageJpegToFile(pageIndex, tmp) } }
        return try {
            FileInputStream(cachedFile)
        } catch (_: FileNotFoundException) {
            val refreshed = runBlocking { diskCache.getOrRender(pageIndex) { tmp -> renderPageJpegToFile(pageIndex, tmp) } }
            FileInputStream(refreshed)
        }
    }

    suspend fun renderPageJpegBytes(pageIndex: Int): ByteArray =
        renderMutex.withLock {
            if (!tryAcquireUse()) throw IOException("PdfPageLoader has been recycled")
            try {
                if (pageIndex < 0 || pageIndex >= pdfRenderer.pageCount) {
                    throw IOException("PDF page index out of bounds: $pageIndex")
                }
                pdfRenderer.openPage(pageIndex).use { page ->
                    val bitmap = renderPageBitmapLocked(page)
                    try {
                        val out = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.JPEG, config.jpegQuality, out)
                        out.toByteArray()
                    } finally {
                        bitmap.recycle()
                    }
                }
            } finally {
                releaseUse()
            }
        }

    private suspend fun renderPageJpegToFile(
        pageIndex: Int,
        targetFile: File,
    ) {
        renderMutex.withLock {
            if (!tryAcquireUse()) throw IOException("PdfPageLoader has been recycled")
            try {
                if (pageIndex < 0 || pageIndex >= pdfRenderer.pageCount) {
                    throw IOException("PDF page index out of bounds: $pageIndex")
                }
                pdfRenderer.openPage(pageIndex).use { page ->
                    val bitmap = renderPageBitmapLocked(page)
                    try {
                        targetFile.outputStream().buffered().use { out ->
                            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, config.jpegQuality, out)) {
                                throw IOException("Failed to encode PDF page $pageIndex as JPEG")
                            }
                        }
                    } finally {
                        bitmap.recycle()
                    }
                }
            } finally {
                releaseUse()
            }
        }
    }

    private fun renderPageBitmapLocked(page: PdfRenderer.Page): Bitmap {
        val (targetWidth, targetHeight) =
            computeRenderDimensions(
                pageWidthPt = page.width,
                pageHeightPt = page.height,
                scale = config.scale,
                maxDimensionPx = config.maxDimensionPx,
            )
        val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(config.backgroundColor)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap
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
        renderDiskCache?.clear()
        runCatching { pdfRenderer.close() }
        runCatching { fileDescriptor.close() }
    }

    companion object {
        const val PDF_RENDER_CACHE_DIR = "pdf_render"
        const val DEFAULT_MAX_CACHED_PAGES = 10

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
                    val bytes = runBlocking { loader.renderPageJpegBytes(0) }
                    ByteArrayInputStream(bytes)
                } finally {
                    loader.recycle()
                }
            }.getOrNull()
    }
}

internal class PdfRenderDiskCache(
    val cacheDir: File,
    private val maxEntries: Int = PdfPageLoader.DEFAULT_MAX_CACHED_PAGES,
) {
    private val lruLock = Any()
    private val lru = LinkedHashMap<Int, File>(maxEntries + 1, 0.75f, true)
    private val pageLocks = ConcurrentHashMap<Int, Mutex>()

    @Volatile
    private var cleared = false

    suspend fun getOrRender(
        pageIndex: Int,
        renderToTempFile: suspend (File) -> Unit,
    ): File {
        if (cleared) throw IOException("PdfRenderDiskCache has been cleared")
        synchronized(lruLock) {
            lru[pageIndex]?.takeIf { it.isFile && it.length() > 0L }?.let { return it }
        }

        val pageMutex = pageLocks.computeIfAbsent(pageIndex) { Mutex() }
        return pageMutex.withLock {
            if (cleared) throw IOException("PdfRenderDiskCache has been cleared")
            synchronized(lruLock) {
                lru[pageIndex]?.takeIf { it.isFile && it.length() > 0L }?.let { return@withLock it }
            }

            if (!cacheDir.exists() && !cacheDir.mkdirs() && !cacheDir.isDirectory) {
                throw IOException("Failed to create PDF render cache directory: $cacheDir")
            }

            val tmpFile = File(cacheDir, "page_${pageIndex}_${UUID.randomUUID()}.tmp")
            val targetFile = File(cacheDir, "page_$pageIndex.jpg")
            try {
                renderToTempFile(tmpFile)
                if (!tmpFile.isFile || tmpFile.length() <= 0L) {
                    throw IOException("Rendered PDF page $pageIndex produced empty file")
                }
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
            } catch (t: Throwable) {
                tmpFile.delete()
                throw t
            }

            synchronized(lruLock) {
                if (cleared) {
                    targetFile.delete()
                    throw IOException("PdfRenderDiskCache has been cleared")
                }
                lru[pageIndex] = targetFile
                while (lru.size > maxEntries.coerceAtLeast(1)) {
                    val eldest = lru.entries.iterator().next()
                    if (eldest.key == pageIndex) break
                    lru.remove(eldest.key)
                    eldest.value.delete()
                }
            }
            targetFile
        }
    }

    fun clear() {
        synchronized(lruLock) {
            cleared = true
            lru.clear()
        }
        pageLocks.clear()
        cacheDir.deleteRecursively()
    }

    internal fun cachedKeysSnapshot(): List<Int> = synchronized(lruLock) { lru.keys.toList() }
}
