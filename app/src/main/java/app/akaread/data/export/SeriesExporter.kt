package app.akaread.data.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadManager
import app.akaread.data.download.DownloadProvider
import app.akaread.data.metadata.COMIC_INFO_FILE
import app.akaread.data.metadata.getComicInfo
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.storage.StorageManager
import app.akaread.source.LocalSource
import app.akaread.source.SourceManager
import app.akaread.util.lang.compareToCaseInsensitiveNaturalOrder
import app.akaread.util.storage.DiskUtil
import app.akaread.util.storage.EpubFile
import app.akaread.util.storage.archive.ArchiveEntryCursor
import app.akaread.util.storage.archive.ArchiveFormat
import app.akaread.util.storage.archive.ArchivePasswordVault
import app.akaread.util.storage.archive.ArchiveReader
import app.akaread.util.storage.archive.LocalArchiveChapterSplitter
import app.akaread.util.storage.archive.archiveReader
import app.akaread.util.system.withIOContext
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.Source
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.Locale

enum class SeriesExportFormat {
    LOCAL_SOURCE,
    FLAT_CBZ,
    FXL_EPUB,
}

data class SeriesExportRequest(
    val mangaId: Long,
    val format: SeriesExportFormat,
    val preset: EreaderExportPreset = EreaderExportPreset.ORIGINAL,
    val rightToLeft: Boolean = true,
    val targetUri: Uri? = null,
)

data class SeriesExportResult(
    val format: SeriesExportFormat,
    val chapterCount: Int,
    val pageCount: Int,
    val outputDisplayPath: String,
)

class SeriesExporter(
    private val context: Context,
    private val db: DatabaseHelper,
    private val sourceManager: SourceManager,
    private val downloadManager: DownloadManager,
    private val storageManager: StorageManager,
    private val coverCache: CoverCache,
    private val preferences: PreferencesHelper,
    private val archivePasswordVault: ArchivePasswordVault,
) {
    private val downloadProvider = DownloadProvider(context)
    private val flatCbzExporter = FlatCbzExporter()
    private val epubFxlWriter = EpubFxlWriter()

    suspend fun exportSeries(
        request: SeriesExportRequest,
        onProgress: (completedChapters: Int, totalChapters: Int) -> Unit = { _, _ -> },
    ): SeriesExportResult =
        withIOContext {
            sourceManager.awaitLoaded()
            val manga = db.getManga(request.mangaId).executeAsBlocking() ?: throw IOException("Series not found")
            val source = sourceManager.getOrStub(manga.source)
            val allChapters =
                db
                    .getChapters(manga)
                    .executeAsBlocking()
                    .sortedWith(
                        compareBy<Chapter>({ if (it.isRecognizedNumber) 0 else 1 }, { it.chapter_number }, { it.source_order }),
                    )

            val exportableChapters =
                if (manga.source == LocalSource.ID) {
                    allChapters.map { ExportableChapter(it, downloadedArtifact = null) }
                } else {
                    allChapters.mapNotNull { chapter ->
                        downloadProvider.findChapterDir(chapter, manga, source)?.let { artifact ->
                            ExportableChapter(chapter, downloadedArtifact = artifact)
                        }
                    }
                }

            if (exportableChapters.isEmpty()) {
                throw IOException("No downloaded or local chapters available to export")
            }

            when (request.format) {
                SeriesExportFormat.LOCAL_SOURCE ->
                    exportToLocalSource(manga, source, exportableChapters, onProgress)
                SeriesExportFormat.FLAT_CBZ ->
                    exportToFlatCbz(manga, source, exportableChapters, request.targetUri, onProgress)
                SeriesExportFormat.FXL_EPUB ->
                    exportToFxlEpub(manga, source, exportableChapters, request, onProgress)
            }
        }

    private fun exportToLocalSource(
        manga: Manga,
        source: Source,
        chapters: List<ExportableChapter>,
        onProgress: (Int, Int) -> Unit,
    ): SeriesExportResult {
        if (manga.source == LocalSource.ID) {
            throw IOException("Series is already in Local Source")
        }
        val localRoot =
            storageManager.getLocalSourceDirectory()
                ?: LocalSource.getLegacyBaseDirectories(context).firstOrNull()?.also { it.mkdirs() }?.let(UniFile::fromFile)
                ?: throw IOException("Local Source directory is unavailable")
        val sanitizedSeriesName =
            DiskUtil.buildValidFilename(
                manga.title,
                disallowNonAscii = preferences.disallowNonAsciiFilenames().get(),
            )
        val seriesDir =
            localRoot.findFile(sanitizedSeriesName, true)
                ?: localRoot.createDirectory(sanitizedSeriesName)
                ?: throw IOException("Failed to create Local Source directory for ${manga.title}")
        DiskUtil.createNoMediaFile(seriesDir, context)

        var exportedChapters = 0
        var totalPages = 0
        chapters.forEachIndexed { idx, exportable ->
            val chapter = exportable.chapter
            val artifact = exportable.downloadedArtifact ?: return@forEachIndexed
            val targetName =
                DiskUtil.buildValidFilename(
                    chapter.name,
                    disallowNonAscii = preferences.disallowNonAsciiFilenames().get(),
                )
            if (artifact.isFile) {
                val ext = artifact.name?.substringAfterLast('.', "cbz") ?: "cbz"
                val finalName = "$targetName.$ext"
                val tmpName = ".$finalName.tmp"
                seriesDir.findFile(tmpName)?.delete()
                val tmpFile = seriesDir.createFile(tmpName) ?: throw IOException("Failed to create $tmpName")
                try {
                    artifact.openInputStream().use { input ->
                        tmpFile.openOutputStream().use { output -> input.copyTo(output) }
                    }
                    seriesDir.findFile(finalName)?.delete()
                    if (!tmpFile.renameTo(finalName)) {
                        throw IOException("Failed to finalize $finalName")
                    }
                } catch (e: Throwable) {
                    tmpFile.delete()
                    throw e
                }
                exportedChapters++
            } else if (artifact.isDirectory) {
                ChapterExportSession().use { session ->
                    val pages = collectChapterPages(manga, source, exportable, idx, session)
                    val finalName = "$targetName.cbz"
                    val tmpName = ".$finalName.tmp"
                    seriesDir.findFile(tmpName)?.delete()
                    val tmpFile = seriesDir.createFile(tmpName) ?: throw IOException("Failed to create $tmpName")
                    try {
                        tmpFile.openOutputStream().use { out ->
                            flatCbzExporter.export(
                                output = out,
                                chapters = listOf(FlatCbzChapterInput(chapter.name, pages)),
                            )
                        }
                        seriesDir.findFile(finalName)?.delete()
                        if (!tmpFile.renameTo(finalName)) {
                            throw IOException("Failed to finalize $finalName")
                        }
                        totalPages += pages.size
                        exportedChapters++
                    } catch (e: Throwable) {
                        tmpFile.delete()
                        throw e
                    }
                }
            }
            onProgress(idx + 1, chapters.size)
        }

        val coverFile = coverCache.getCustomCoverFile(manga).takeIf { it.exists() }
            ?: coverCache.getCoverFile(manga)?.takeIf { it.exists() }
        if (coverFile != null) {
            seriesDir.findFile(LocalSource.DEFAULT_COVER_NAME)?.delete()
            seriesDir.createFile(LocalSource.DEFAULT_COVER_NAME)?.openOutputStream()?.use { out ->
                coverFile.inputStream().use { it.copyTo(out) }
            }
        }

        val comicInfoXml = buildSeriesComicInfoXml(manga, source)
        seriesDir.findFile(COMIC_INFO_FILE)?.delete()
        seriesDir.createFile(COMIC_INFO_FILE)?.openOutputStream()?.use {
            it.write(comicInfoXml.toByteArray(Charsets.UTF_8))
        }

        return SeriesExportResult(
            format = SeriesExportFormat.LOCAL_SOURCE,
            chapterCount = exportedChapters,
            pageCount = totalPages,
            outputDisplayPath = seriesDir.filePath ?: seriesDir.uri.toString(),
        )
    }

    private fun exportToFlatCbz(
        manga: Manga,
        source: Source,
        chapters: List<ExportableChapter>,
        targetUri: Uri?,
        onProgress: (Int, Int) -> Unit,
    ): SeriesExportResult {
        val baseName =
            DiskUtil.buildValidFilename(
                manga.title,
                disallowNonAscii = preferences.disallowNonAsciiFilenames().get(),
            )
        val (outputFile, displayPath) = resolveExportTarget(targetUri, "$baseName.cbz")

        val result =
            ChapterExportSession().use { session ->
                val cbzInputs =
                    chapters.mapIndexed { idx, exportable ->
                        val pages = collectChapterPages(manga, source, exportable, idx, session)
                        onProgress(idx + 1, chapters.size)
                        FlatCbzChapterInput(name = exportable.chapter.name, pages = pages)
                    }
                val cover = readCoverPageInput(manga)
                val comicInfo = buildSeriesComicInfoXml(manga, source)

                outputFile.openOutputStream().use { out ->
                    flatCbzExporter.export(
                        output = out,
                        chapters = cbzInputs,
                        coverImage = cover,
                        comicInfoXml = comicInfo,
                    )
                }
            }
        return SeriesExportResult(
            format = SeriesExportFormat.FLAT_CBZ,
            chapterCount = result.chapterCount,
            pageCount = result.pageCount,
            outputDisplayPath = displayPath,
        )
    }

    private fun exportToFxlEpub(
        manga: Manga,
        source: Source,
        chapters: List<ExportableChapter>,
        request: SeriesExportRequest,
        onProgress: (Int, Int) -> Unit,
    ): SeriesExportResult {
        val baseName =
            DiskUtil.buildValidFilename(
                manga.title,
                disallowNonAscii = preferences.disallowNonAsciiFilenames().get(),
            )
        val suffix =
            if (request.preset == EreaderExportPreset.ORIGINAL) "" else "_${request.preset.id.lowercase(Locale.ROOT)}"
        val (outputFile, displayPath) = resolveExportTarget(request.targetUri, "$baseName$suffix.epub")

        val result =
            ChapterExportSession().use { session ->
                val chapterInputs =
                    chapters.mapIndexed { idx, exportable ->
                        val pages = collectChapterPages(manga, source, exportable, idx, session)
                        onProgress(idx + 1, chapters.size)
                        EpubChapterInput(
                            title = exportable.chapter.name,
                            pageCount = pages.size,
                            openPage = { pageIdx ->
                                val raw = pages[pageIdx].readBytes()
                                transcodeForPreset(raw, pages[pageIdx].extension, request.preset)
                            },
                        )
                    }
                val coverImage =
                    readCoverPageInput(manga)?.let { cover ->
                        transcodeForPreset(cover.readBytes(), cover.extension, request.preset)
                    }
                val metadata =
                    EpubExportMetadata(
                        title = manga.title,
                        author = manga.author,
                        description = manga.description,
                        language = source.lang.takeIf { it.isNotBlank() && it != "all" && it != "other" } ?: "en",
                        rightToLeft = request.rightToLeft,
                        preset = request.preset,
                    )

                outputFile.openOutputStream().use { out ->
                    epubFxlWriter.write(
                        output = out,
                        metadata = metadata,
                        chapters = chapterInputs,
                        coverImage = coverImage,
                    )
                }
            }
        return SeriesExportResult(
            format = SeriesExportFormat.FXL_EPUB,
            chapterCount = result.chapterCount,
            pageCount = result.pageCount,
            outputDisplayPath = displayPath,
        )
    }

    private fun resolveExportTarget(
        targetUri: Uri?,
        fileName: String,
    ): Pair<UniFile, String> {
        if (targetUri != null) {
            val file = UniFile.fromUri(context, targetUri) ?: throw IOException("Unable to open export URI")
            return file to (file.filePath ?: targetUri.toString())
        }
        val exportsDir =
            storageManager.getExportsDirectory()
                ?: throw IOException("Base storage location is not configured; pick an export destination")
        exportsDir.findFile(fileName)?.delete()
        val created = exportsDir.createFile(fileName) ?: throw IOException("Failed to create export file $fileName")
        return created to (created.filePath ?: created.uri.toString())
    }

    private fun collectChapterPages(
        manga: Manga,
        source: Source,
        exportable: ExportableChapter,
        chapterKey: Int,
        session: ChapterExportSession,
    ): List<FlatCbzPageInput> {
        val chapter = exportable.chapter
        if (manga.source == LocalSource.ID && source is LocalSource) {
            return collectLocalChapterPages(manga, source, chapter, chapterKey, session)
        }
        val chapterArtifact = exportable.downloadedArtifact ?: return emptyList()
        return if (chapterArtifact.isFile) {
            buildArchiveChapterPages(
                session = session,
                chapterKey = chapterKey,
                openReader = { chapterArtifact.archiveReader(context) },
            )
        } else {
            val pages = runCatching { downloadManager.buildPageList(source, manga, chapter) }.getOrDefault(emptyList())
            pages.mapNotNull { page ->
                val uri = page.uri ?: return@mapNotNull null
                val name = UniFile.fromUri(context, uri)?.name.orEmpty()
                FlatCbzPageInput(
                    extension = ArchiveFormat.extensionOf(name).ifBlank { "jpg" },
                    readBytes = { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0) },
                )
            }
        }
    }

    private fun collectLocalChapterPages(
        manga: Manga,
        localSource: LocalSource,
        chapter: Chapter,
        chapterKey: Int,
        session: ChapterExportSession,
    ): List<FlatCbzPageInput> =
        when (val format = localSource.getFormat(chapter)) {
            is LocalSource.Format.Directory ->
                format.file
                    .listFiles()
                    .orEmpty()
                    .filter { it.isFile && !LocalSource.isHiddenDotFile(it.name) && LocalSource.isImageFile(it) }
                    .sortedWith { a, b -> a.name.compareToCaseInsensitiveNaturalOrder(b.name) }
                    .map { file ->
                        FlatCbzPageInput(
                            extension = file.extension.ifBlank { "jpg" },
                            readBytes = { file.readBytes() },
                        )
                    }
            is LocalSource.Format.Archive -> {
                val canonicalPath = format.file.canonicalPath
                buildArchiveChapterPages(
                    session = session,
                    chapterKey = chapterKey,
                    openReader = {
                        val candidates = archivePasswordVault.candidatesFor(canonicalPath, manga.url)
                        try {
                            format.file.archiveReader(passphrases = candidates)
                        } finally {
                            candidates.forEach { it.fill('\u0000') }
                        }
                    },
                    entryFolderPrefix = format.entryFolderPrefix,
                )
            }
            is LocalSource.Format.Epub ->
                buildEpubChapterPages(
                    session = session,
                    chapterKey = chapterKey,
                    openEpub = { EpubFile(format.file) },
                )
            is LocalSource.Format.Pdf -> emptyList()
        }

    private data class ExportableChapter(
        val chapter: Chapter,
        val downloadedArtifact: UniFile?,
    )

    private fun readCoverPageInput(manga: Manga): FlatCbzPageInput? {
        val coverFile =
            coverCache.getCustomCoverFile(manga).takeIf { it.exists() }
                ?: coverCache.getCoverFile(manga)?.takeIf { it.exists() }
                ?: return null
        return FlatCbzPageInput(
            extension = coverFile.extension.ifBlank { "jpg" },
            readBytes = { coverFile.readBytes() },
        )
    }

    private fun buildSeriesComicInfoXml(
        manga: Manga,
        source: Source,
    ): String {
        val dummyChapter = Chapter.create().apply { name = manga.title }
        return getComicInfo(
            manga = manga,
            chapter = dummyChapter,
            urls = emptyList(),
            categories = runCatching { db.getCategoriesForManga(manga).executeAsBlocking().map { it.name } }.getOrNull(),
            sourceName = source.name,
            language = source.lang,
            readingModeType = manga.readingModeType,
            seriesType = null,
        ).toXml()
    }

    private fun transcodeForPreset(
        rawBytes: ByteArray,
        extension: String,
        preset: EreaderExportPreset,
    ): ExportedPageImage {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight

        if (preset == EreaderExportPreset.ORIGINAL || srcW <= 0 || srcH <= 0) {
            return ExportedPageImage(
                bytes = rawBytes,
                extension = extension,
                width = srcW.coerceAtLeast(1200),
                height = srcH.coerceAtLeast(1800),
            )
        }

        val maxW = preset.targetWidth
        val maxH = preset.targetHeight
        val needsResize = srcW > maxW || srcH > maxH
        val needsGrayscale = preset.grayscaleDefault
        if (!needsResize && !needsGrayscale) {
            return ExportedPageImage(bytes = rawBytes, extension = extension, width = srcW, height = srcH)
        }

        val sampleSize = computeInSampleSize(srcW, srcH, maxW, maxH)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: return ExportedPageImage(rawBytes, extension, srcW, srcH)

        var working = decoded
        try {
            val scale = minOf(maxW.toFloat() / working.width, maxH.toFloat() / working.height, 1f)
            val targetW = (working.width * scale).toInt().coerceAtLeast(1)
            val targetH = (working.height * scale).toInt().coerceAtLeast(1)
            val processed = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(processed)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                if (needsGrayscale) {
                    val matrix = ColorMatrix().apply { setSaturation(0f) }
                    paint.colorFilter = ColorMatrixColorFilter(matrix)
                }
                val dstRect = android.graphics.Rect(0, 0, targetW, targetH)
                canvas.drawBitmap(working, null, dstRect, paint)
                val out = ByteArrayOutputStream()
                processed.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                return ExportedPageImage(
                    bytes = out.toByteArray(),
                    extension = "jpg",
                    width = targetW,
                    height = targetH,
                )
            } finally {
                processed.recycle()
            }
        } finally {
            working.recycle()
        }
    }

    private fun computeInSampleSize(
        srcW: Int,
        srcH: Int,
        reqW: Int,
        reqH: Int,
    ): Int {
        var sample = 1
        while ((srcW / (sample * 2)) >= reqW && (srcH / (sample * 2)) >= reqH) {
            sample *= 2
        }
        return sample
    }

    internal class ChapterExportSession : Closeable {
        private val preopened = HashMap<Int, Closeable>()
        private var activeKey = -1
        private var activeHandle: Closeable? = null

        fun keepPreopened(
            chapterKey: Int,
            handle: Closeable,
        ): Boolean {
            if (preopened.size >= MAX_PREOPENED_CHAPTERS) return false
            preopened.put(chapterKey, handle)?.closeQuietly()
            return true
        }

        @Suppress("UNCHECKED_CAST")
        fun <T : Closeable> borrow(
            chapterKey: Int,
            open: () -> T,
        ): T {
            if (activeKey == chapterKey && activeHandle != null) {
                return activeHandle as T
            }
            closeActive()
            val handle = (preopened.remove(chapterKey) as? T) ?: open()
            activeKey = chapterKey
            activeHandle = handle
            return handle
        }

        fun releaseChapter(chapterKey: Int) {
            if (activeKey == chapterKey) {
                closeActive()
            }
            preopened.remove(chapterKey)?.closeQuietly()
        }

        private fun closeActive() {
            val handle = activeHandle
            activeHandle = null
            activeKey = -1
            handle?.closeQuietly()
        }

        override fun close() {
            closeActive()
            val remaining = preopened.values.toList()
            preopened.clear()
            remaining.forEach { it.closeQuietly() }
        }
    }

    internal class ArchiveSessionHandle(
        private val reader: ArchiveReader,
        val cursor: ArchiveEntryCursor,
    ) : Closeable {
        override fun close() {
            cursor.closeQuietly()
            reader.closeQuietly()
        }
    }

    internal companion object {
        const val JPEG_QUALITY = 85
        private const val MAX_PREOPENED_CHAPTERS = 8

        private fun Closeable.closeQuietly() {
            try {
                close()
            } catch (_: Throwable) {
            }
        }

        internal fun buildArchiveChapterPages(
            session: ChapterExportSession,
            chapterKey: Int,
            openReader: () -> ArchiveReader,
            entryFolderPrefix: String? = null,
        ): List<FlatCbzPageInput> {
            val initialReader = openReader()
            val entryNames =
                try {
                    initialReader.useEntries { entries ->
                        entries
                            .filter { it.isFile && !ArchiveFormat.isHiddenEntry(it.name) }
                            .filter {
                                entryFolderPrefix == null ||
                                    LocalArchiveChapterSplitter.matchesFolderDirectChild(it.name, entryFolderPrefix)
                            }.filter { ArchiveFormat.extensionOf(it.name) in LocalSource.SUPPORTED_IMAGE_EXTENSIONS }
                            .map { it.name }
                            .sortedWith { a, b -> a.compareToCaseInsensitiveNaturalOrder(b) }
                            .toList()
                    }
                } catch (e: Throwable) {
                    initialReader.closeQuietly()
                    throw e
                }

            if (entryNames.isEmpty()) {
                initialReader.closeQuietly()
                return emptyList()
            }

            val handle =
                try {
                    ArchiveSessionHandle(initialReader, initialReader.openSequentialCursor())
                } catch (e: Throwable) {
                    initialReader.closeQuietly()
                    throw e
                }
            if (!session.keepPreopened(chapterKey, handle)) {
                handle.close()
            }

            return entryNames.mapIndexed { pageIdx, entryName ->
                FlatCbzPageInput(
                    extension = ArchiveFormat.extensionOf(entryName).ifBlank { "jpg" },
                    readBytes = {
                        val active =
                            session.borrow(chapterKey) {
                                val r = openReader()
                                try {
                                    ArchiveSessionHandle(r, r.openSequentialCursor())
                                } catch (e: Throwable) {
                                    r.closeQuietly()
                                    throw e
                                }
                            }
                        try {
                            active.cursor.openEntry(entryName)?.use { it.readBytes() } ?: ByteArray(0)
                        } finally {
                            if (pageIdx == entryNames.lastIndex) {
                                session.releaseChapter(chapterKey)
                            }
                        }
                    },
                )
            }
        }

        internal fun buildEpubChapterPages(
            session: ChapterExportSession,
            chapterKey: Int,
            openEpub: () -> EpubFile,
        ): List<FlatCbzPageInput> {
            val initialEpub = openEpub()
            val images =
                try {
                    initialEpub.getImagesFromPages()
                } catch (e: Throwable) {
                    initialEpub.closeQuietly()
                    throw e
                }
            if (images.isEmpty()) {
                initialEpub.closeQuietly()
                return emptyList()
            }
            if (!session.keepPreopened(chapterKey, initialEpub)) {
                initialEpub.closeQuietly()
            }
            return images.mapIndexed { pageIdx, imgPath ->
                FlatCbzPageInput(
                    extension = ArchiveFormat.extensionOf(imgPath).ifBlank { "jpg" },
                    readBytes = {
                        val epub = session.borrow(chapterKey, openEpub)
                        try {
                            epub.getEntry(imgPath)?.let { epub.getInputStream(it).use { s -> s.readBytes() } } ?: ByteArray(0)
                        } finally {
                            if (pageIdx == images.lastIndex) {
                                session.releaseChapter(chapterKey)
                            }
                        }
                    },
                )
            }
        }
    }
}
