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
import app.akaread.util.storage.archive.ArchiveFormat
import app.akaread.util.storage.archive.ArchivePasswordVault
import app.akaread.util.storage.archive.LocalArchiveChapterSplitter
import app.akaread.util.storage.archive.archiveReader
import app.akaread.util.system.withIOContext
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.Source
import java.io.ByteArrayOutputStream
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
                    allChapters
                } else {
                    allChapters.filter { downloadProvider.findChapterDir(it, manga, source) != null }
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
        chapters: List<Chapter>,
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
        chapters.forEachIndexed { idx, chapter ->
            val artifact = downloadProvider.findChapterDir(chapter, manga, source) ?: return@forEachIndexed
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
                val pages = collectChapterPages(manga, source, chapter)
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
        chapters: List<Chapter>,
        targetUri: Uri?,
        onProgress: (Int, Int) -> Unit,
    ): SeriesExportResult {
        val baseName =
            DiskUtil.buildValidFilename(
                manga.title,
                disallowNonAscii = preferences.disallowNonAsciiFilenames().get(),
            )
        val (outputFile, displayPath) = resolveExportTarget(targetUri, "$baseName.cbz")

        val cbzInputs =
            chapters.mapIndexed { idx, chapter ->
                val pages = collectChapterPages(manga, source, chapter)
                onProgress(idx + 1, chapters.size)
                FlatCbzChapterInput(name = chapter.name, pages = pages)
            }
        val cover = readCoverPageInput(manga)
        val comicInfo = buildSeriesComicInfoXml(manga, source)

        val result =
            outputFile.openOutputStream().use { out ->
                flatCbzExporter.export(
                    output = out,
                    chapters = cbzInputs,
                    coverImage = cover,
                    comicInfoXml = comicInfo,
                )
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
        chapters: List<Chapter>,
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

        val chapterInputs =
            chapters.mapIndexed { idx, chapter ->
                val pages = collectChapterPages(manga, source, chapter)
                onProgress(idx + 1, chapters.size)
                EpubChapterInput(
                    title = chapter.name,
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

        val result =
            outputFile.openOutputStream().use { out ->
                epubFxlWriter.write(
                    output = out,
                    metadata = metadata,
                    chapters = chapterInputs,
                    coverImage = coverImage,
                )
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
        chapter: Chapter,
    ): List<FlatCbzPageInput> {
        if (manga.source == LocalSource.ID && source is LocalSource) {
            return collectLocalChapterPages(manga, source, chapter)
        }
        val chapterArtifact = downloadProvider.findChapterDir(chapter, manga, source) ?: return emptyList()
        return if (chapterArtifact.isFile) {
            val reader = chapterArtifact.archiveReader(context)
            val entryNames =
                reader.use { r ->
                    r.useEntries { entries ->
                        entries
                            .filter { it.isFile && !ArchiveFormat.isHiddenEntry(it.name) }
                            .filter { ArchiveFormat.extensionOf(it.name) in LocalSource.SUPPORTED_IMAGE_EXTENSIONS }
                            .map { it.name }
                            .sortedWith { a, b -> a.compareToCaseInsensitiveNaturalOrder(b) }
                            .toList()
                    }
                }
            entryNames.map { entryName ->
                FlatCbzPageInput(
                    extension = ArchiveFormat.extensionOf(entryName).ifBlank { "jpg" },
                    readBytes = {
                        chapterArtifact.archiveReader(context).use { r ->
                            r.getInputStream(entryName)?.use { it.readBytes() } ?: ByteArray(0)
                        }
                    },
                )
            }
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
                val candidates = archivePasswordVault.candidatesFor(format.file.canonicalPath, manga.url)
                val entryNames =
                    try {
                        format.file.archiveReader(passphrases = candidates).use { r ->
                            r.useEntries { entries ->
                                entries
                                    .filter { it.isFile && !ArchiveFormat.isHiddenEntry(it.name) }
                                    .filter {
                                        val prefix = format.entryFolderPrefix
                                        prefix == null || LocalArchiveChapterSplitter.matchesFolderDirectChild(it.name, prefix)
                                    }.filter { ArchiveFormat.extensionOf(it.name) in LocalSource.SUPPORTED_IMAGE_EXTENSIONS }
                                    .map { it.name }
                                    .sortedWith { a, b -> a.compareToCaseInsensitiveNaturalOrder(b) }
                                    .toList()
                            }
                        }
                    } finally {
                        candidates.forEach { it.fill('\u0000') }
                    }
                entryNames.map { entryName ->
                    FlatCbzPageInput(
                        extension = ArchiveFormat.extensionOf(entryName).ifBlank { "jpg" },
                        readBytes = {
                            val pw = archivePasswordVault.candidatesFor(format.file.canonicalPath, manga.url)
                            try {
                                format.file.archiveReader(passphrases = pw).use { r ->
                                    r.getInputStream(entryName)?.use { it.readBytes() } ?: ByteArray(0)
                                }
                            } finally {
                                pw.forEach { it.fill('\u0000') }
                            }
                        },
                    )
                }
            }
            is LocalSource.Format.Epub -> {
                val images = EpubFile(format.file).use { it.getImagesFromPages() }
                images.map { imgPath ->
                    FlatCbzPageInput(
                        extension = ArchiveFormat.extensionOf(imgPath).ifBlank { "jpg" },
                        readBytes = {
                            EpubFile(format.file).use { epub ->
                                epub.getEntry(imgPath)?.let { epub.getInputStream(it).use { s -> s.readBytes() } } ?: ByteArray(0)
                            }
                        },
                    )
                }
            }
            is LocalSource.Format.Pdf -> emptyList()
        }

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

    private companion object {
        const val JPEG_QUALITY = 85
    }
}
