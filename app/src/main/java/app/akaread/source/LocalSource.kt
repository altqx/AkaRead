package app.akaread.source

import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.UnmeteredSource

import android.content.Context
import app.akaread.R
import app.akaread.data.metadata.COMIC_INFO_FILE
import app.akaread.data.metadata.ComicInfo
import app.akaread.data.metadata.ComicInfoPublishingStatus
import app.akaread.data.metadata.copyFromComicInfo
import app.akaread.data.readinglist.MetronInfoParser
import app.akaread.data.readinglist.childElements
import app.akaread.data.readinglist.firstChildElement
import app.akaread.data.readinglist.firstChildText
import app.akaread.data.readinglist.parseSecureXmlDocument
import app.akaread.data.storage.StorageManager
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.ui.reader.loader.PdfPageLoader
import app.akaread.util.chapter.ChapterRecognition
import app.akaread.util.lang.compareToCaseInsensitiveNaturalOrder
import app.akaread.util.storage.DiskUtil
import app.akaread.util.storage.EpubFile
import app.akaread.util.storage.archive.ArchiveEntry
import app.akaread.util.storage.archive.ArchiveFormat
import app.akaread.util.storage.archive.ArchivePasswordVault
import app.akaread.util.storage.archive.ArchiveReader
import app.akaread.util.storage.archive.EncryptedArchiveException
import app.akaread.util.storage.archive.LocalArchiveChapterSplitter
import app.akaread.util.storage.archive.LocalArchiveSplitResult
import app.akaread.util.storage.archive.archiveReader
import app.akaread.util.system.ImageUtil
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class LocalSource(
    private val context: Context,
) : CatalogueSource,
    UnmeteredSource {
    companion object {
        const val ID = 0L
        const val HELP_URL = "https://mihon.app/docs/guides/local-source/"

        internal const val NO_XML_FILE = ".noxml"
        internal const val DEFAULT_COVER_NAME = "cover.jpg"
        internal const val BROWSE_CONCURRENCY = 4
        internal const val CHAPTER_SCAN_CONCURRENCY = 4
        internal const val MAX_COMIC_INFO_BYTES = 1024 * 1024
        internal val SUPPORTED_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "avif", "heif", "heic", "jxl")

        private val LATEST_THRESHOLD = TimeUnit.MILLISECONDS.convert(7, TimeUnit.DAYS)
        private val langMap = ConcurrentHashMap<String, String>()
        private val defaultJson = Json { ignoreUnknownKeys = true }

        internal fun resolveSafeChild(
            baseDir: File,
            relativePath: String,
        ): File? {
            if (relativePath.isBlank() || '\u0000' in relativePath) return null
            return runCatching {
                val baseCanonical = baseDir.canonicalFile
                val candidate = File(baseCanonical, relativePath).canonicalFile
                val basePrefix =
                    if (baseCanonical.path.endsWith(File.separator)) {
                        baseCanonical.path
                    } else {
                        baseCanonical.path + File.separator
                    }
                candidate.takeIf { it.path.startsWith(basePrefix) }
            }.getOrNull()
        }

        fun getMangaLang(
            manga: SManga,
            context: Context,
        ): String =
            langMap.getOrPut(manga.url) {
                resolveMangaLang(getBaseDirectories(context), manga.url) ?: "other"
            }

        fun updateCover(
            context: Context,
            manga: SManga,
            input: InputStream,
        ): File? {
            val baseDirs = getBaseDirectories(context)
            val dir =
                baseDirs.firstOrNull { resolveSafeChild(it, manga.url)?.isDirectory == true }
                    ?: baseDirs.firstOrNull { resolveSafeChild(it, manga.url) != null }
            if (dir == null) {
                input.close()
                return null
            }
            val cover =
                writeCoverFile(
                    baseDir = dir,
                    mangaDirName = manga.url,
                    input = input,
                    onNoMediaCreated = { DiskUtil.scanMedia(context, it) },
                )
            manga.thumbnail_url = cover.absolutePath
            return cover
        }

        internal fun isHiddenDotFile(name: String): Boolean = name.startsWith('.')

        internal fun isImageFile(file: File): Boolean =
            file.extension.lowercase(Locale.ROOT) in SUPPORTED_IMAGE_EXTENSIONS ||
                ImageUtil.isImage(file.name) { file.inputStream() }

        internal fun findCoverFile(
            parent: File,
            isImage: (File) -> Boolean = ::isImageFile,
        ): File? =
            parent
                .listFiles()
                ?.asSequence()
                ?.filter { it.isFile && !isHiddenDotFile(it.name) && it.nameWithoutExtension.equals("cover", ignoreCase = true) }
                ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                ?.firstOrNull(isImage)

        internal fun findCoverFile(
            baseDirs: List<File>,
            mangaUrl: String,
            isImage: (File) -> Boolean = ::isImageFile,
        ): File? =
            baseDirs
                .asSequence()
                .mapNotNull { resolveSafeChild(it, mangaUrl) }
                .mapNotNull { findCoverFile(it, isImage) }
                .firstOrNull { it.exists() }

        internal fun ensureNoMediaFile(
            dir: File,
            onCreated: ((File) -> Unit)? = null,
        ): File? {
            if (!dir.isDirectory) return null
            val nomedia = File(dir, DiskUtil.NOMEDIA_FILE)
            if (nomedia.exists()) return nomedia
            return runCatching {
                if (nomedia.createNewFile()) {
                    onCreated?.invoke(dir)
                }
                nomedia
            }.getOrNull()
        }

        internal fun writeCoverFile(
            baseDir: File,
            mangaDirName: String,
            input: InputStream,
            isImage: (File) -> Boolean = ::isImageFile,
            onNoMediaCreated: ((File) -> Unit)? = null,
        ): File {
            val mangaDir =
                resolveSafeChild(baseDir, mangaDirName) ?: run {
                    runCatching { input.close() }
                    throw IOException("Invalid manga directory path")
                }
            mangaDir.mkdirs()
            val cover = findCoverFile(mangaDir, isImage) ?: File(mangaDir, DEFAULT_COVER_NAME)
            val tempFile = File(mangaDir, ".${cover.name}.${System.nanoTime()}.tmp")
            try {
                var copied = 0L
                input.use { stream ->
                    tempFile.outputStream().use { out ->
                        copied = stream.copyTo(out)
                    }
                }
                if (copied <= 0L) {
                    throw IOException("Empty cover image stream")
                }
                if (!tempFile.renameTo(cover)) {
                    tempFile.copyTo(cover, overwrite = true)
                    tempFile.delete()
                }
            } finally {
                if (tempFile.exists()) {
                    tempFile.delete()
                }
            }
            ensureNoMediaFile(baseDir, onNoMediaCreated)
            ensureNoMediaFile(mangaDir, onNoMediaCreated)
            return cover
        }

        internal fun listMangaDirectories(
            baseDirs: List<File>,
            query: String,
            modifiedAfter: Long,
            sortByDate: Boolean,
            ascending: Boolean,
        ): List<File> {
            val filtered =
                baseDirs
                    .asSequence()
                    .mapNotNull { it.listFiles()?.toList() }
                    .flatten()
                    .filter { it.isDirectory && !isHiddenDotFile(it.name) }
                    .filter { if (modifiedAfter == 0L) it.name.contains(query, ignoreCase = true) else it.lastModified() >= modifiedAfter }
                    .distinctBy { it.name }

            val sorted =
                when {
                    sortByDate && ascending -> filtered.sortedBy(File::lastModified)
                    sortByDate -> filtered.sortedByDescending(File::lastModified)
                    ascending -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                    else -> filtered.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name })
                }
            return sorted.toList()
        }

        internal fun listChapterFiles(
            baseDirs: List<File>,
            mangaUrl: String,
        ): List<File> =
            baseDirs
                .asSequence()
                .mapNotNull { resolveSafeChild(it, mangaUrl)?.listFiles()?.toList() }
                .flatten()
                .filter { !isHiddenDotFile(it.name) && (it.isDirectory || ArchiveFormat.isSupportedLocalChapterExtension(it.extension)) }
                .toList()

        internal suspend fun browseLocalManga(
            baseDirs: List<File>,
            query: String,
            modifiedAfter: Long,
            sortByDate: Boolean,
            ascending: Boolean,
            concurrency: Int = BROWSE_CONCURRENCY,
            isImage: (File) -> Boolean = ::isImageFile,
            extractCoverFromChapter: (File, SManga) -> File? = { _, _ -> null },
        ): List<SManga> =
            withContext(Dispatchers.IO) {
                val mangaDirs = listMangaDirectories(baseDirs, query, modifiedAfter, sortByDate, ascending)
                val semaphore = Semaphore(concurrency)
                coroutineScope {
                    mangaDirs
                        .map { mangaDir ->
                            async {
                                semaphore.withPermit {
                                    val manga =
                                        SManga.create().apply {
                                            title = mangaDir.name
                                            url = mangaDir.name
                                        }
                                    val existingCover = findCoverFile(baseDirs, manga.url, isImage)
                                    if (existingCover != null) {
                                        manga.thumbnail_url = existingCover.absolutePath
                                    } else {
                                        val firstChapter =
                                            listChapterFiles(baseDirs, manga.url)
                                                .minWithOrNull { a, b ->
                                                    a.chapterDisplayName().compareToCaseInsensitiveNaturalOrder(b.chapterDisplayName())
                                                }
                                        if (firstChapter != null) {
                                            extractCoverFromChapter(firstChapter, manga)?.let {
                                                manga.thumbnail_url = it.absolutePath
                                            }
                                        }
                                    }
                                    manga
                                }
                            }
                        }.awaitAll()
                }
            }

        internal fun resolveMangaLang(
            baseDirs: List<File>,
            mangaUrl: String,
            json: Json = defaultJson,
        ): String? {
            val mangaDirs = baseDirs.mapNotNull { resolveSafeChild(it, mangaUrl) }.filter { it.isDirectory }
            findRootComicInfoFile(mangaDirs)?.let { file ->
                runCatching { file.inputStream().use { ComicInfo.parse(it) } }.getOrNull()?.language?.let { return it }
            }
            findRootMetronInfoFile(mangaDirs)?.let { file ->
                runCatching { file.readBytes() }
                    .getOrNull()
                    ?.let { bytes -> runCatching { parseMetronMetadata(bytes) }.getOrNull() }
                    ?.language
                    ?.let { return it }
            }
            findLegacyJsonEntry(mangaDirs)?.let { (_, file) ->
                runCatching { file.inputStream().use { json.decodeFromStream<MangaJson>(it) } }.getOrNull()?.lang?.let { return it }
            }
            return null
        }

        internal fun resolveMangaMetadata(
            baseDirs: List<File>,
            manga: SManga,
            json: Json = defaultJson,
            readChapterComicInfo: (File) -> ByteArray? = { readChapterComicInfoBytes(it, manga.url) },
            onLanguage: (String) -> Unit = {},
            readChapterMetronInfo: (File) -> ByteArray? = { readChapterMetronInfoBytes(it, manga.url) },
        ): SManga {
            val mangaDirs = baseDirs.mapNotNull { resolveSafeChild(it, manga.url) }.filter { it.isDirectory }
            if (mangaDirs.isEmpty()) return manga

            val noXmlFiles = findNoXmlFiles(mangaDirs)
            val rootComicInfo = findRootComicInfoFile(mangaDirs)
            val rootMetronInfo = findRootMetronInfoFile(mangaDirs)
            if (rootComicInfo != null) {
                val comicInfo =
                    runCatching { rootComicInfo.inputStream().use { ComicInfo.parse(it) } }
                        .onFailure { Timber.e(it, "Failed to parse $COMIC_INFO_FILE for ${manga.title}") }
                        .getOrNull()
                if (comicInfo != null) {
                    noXmlFiles.forEach(File::delete)
                    comicInfo.language?.let(onLanguage)
                    val updated = manga.copyWithComicInfo(comicInfo)
                    if (rootMetronInfo != null) {
                        val metronBytes =
                            runCatching { rootMetronInfo.readBytes() }
                                .onFailure { Timber.e(it, "Failed to read ${MetronInfoParser.METRON_INFO_FILE} for ${manga.title}") }
                                .getOrNull()
                        if (metronBytes != null) {
                            val metron =
                                runCatching { parseMetronMetadata(metronBytes) }
                                    .onFailure { Timber.e(it, "Failed to parse ${MetronInfoParser.METRON_INFO_FILE} for ${manga.title}") }
                                    .getOrNull()
                            if (metron != null) {
                                applyMetronMetadata(
                                    target = updated,
                                    metron = metron,
                                    overwriteExisting = false,
                                    allowTitleFallback = comicInfo.series.isNullOrBlank(),
                                )
                                if (comicInfo.language == null) {
                                    metron.language?.let(onLanguage)
                                }
                            } else {
                                Timber.w("Failed to parse ${MetronInfoParser.METRON_INFO_FILE} for ${manga.title}")
                            }
                        }
                    }
                    return updated
                }
                if (rootMetronInfo == null) {
                    return manga
                }
            }

            if (rootMetronInfo != null) {
                val metronBytes =
                    runCatching { rootMetronInfo.readBytes() }
                        .onFailure { Timber.e(it, "Failed to read ${MetronInfoParser.METRON_INFO_FILE} for ${manga.title}") }
                        .getOrNull()
                if (metronBytes != null) {
                    val metron =
                        runCatching { parseMetronMetadata(metronBytes) }
                            .onFailure { Timber.e(it, "Failed to parse ${MetronInfoParser.METRON_INFO_FILE} for ${manga.title}") }
                            .getOrNull()
                    if (metron != null) {
                        noXmlFiles.forEach(File::delete)
                        metron.language?.let(onLanguage)
                        return manga.copyWithMetronMetadata(metron)
                    }
                    Timber.w("Failed to parse ${MetronInfoParser.METRON_INFO_FILE} for ${manga.title}")
                }
            }

            findLegacyJsonEntry(mangaDirs)?.let { (dir, jsonFile) ->
                val obj =
                    runCatching { jsonFile.inputStream().use { json.decodeFromStream<MangaJson>(it) } }
                        .onFailure { Timber.e(it, "Failed to read legacy metadata ${jsonFile.name}") }
                        .getOrNull()
                        ?: return manga
                obj.lang?.let(onLanguage)
                val updated =
                    SManga.create().apply {
                        url = manga.url
                        title = obj.title ?: manga.title
                        author = obj.author ?: manga.author
                        artist = obj.artist ?: manga.artist
                        description = obj.description ?: manga.description
                        genre = obj.genre?.joinToString(", ") ?: manga.genre
                        status = obj.status ?: manga.status
                        thumbnail_url = manga.thumbnail_url
                    }
                runCatching {
                    val target = File(dir, COMIC_INFO_FILE)
                    writeBytesSafely(target, obj.toComicInfo(updated).toXml().toByteArray(Charsets.UTF_8))
                    if (target.isFile && target.length() > 0L) {
                        jsonFile.delete()
                        noXmlFiles.forEach(File::delete)
                    }
                }.onFailure { Timber.e(it, "Failed to migrate ${jsonFile.name} to $COMIC_INFO_FILE") }
                return updated
            }

            if (noXmlFiles.isNotEmpty()) {
                return manga
            }

            val chapterFiles =
                listChapterFiles(baseDirs, manga.url)
                    .sortedWith { a, b ->
                        b.chapterDisplayName().compareToCaseInsensitiveNaturalOrder(a.chapterDisplayName())
                    }
            var hadReadFailure = false
            for (chapterFile in chapterFiles) {
                val comicBytes =
                    runCatching { readChapterComicInfo(chapterFile) }
                        .onFailure {
                            hadReadFailure = true
                            Timber.e(it, "Failed to read $COMIC_INFO_FILE from ${chapterFile.name}")
                        }.getOrNull()
                val comicInfo =
                    comicBytes?.let {
                        runCatching { ComicInfo.parse(it.inputStream()) }
                            .onFailure { Timber.e(it, "Failed to parse $COMIC_INFO_FILE from ${chapterFile.name}") }
                            .getOrNull()
                    }

                val metronBytes =
                    runCatching { readChapterMetronInfo(chapterFile) }
                        .onFailure { Timber.e(it, "Failed to read ${MetronInfoParser.METRON_INFO_FILE} from ${chapterFile.name}") }
                        .getOrNull()
                val metron =
                    metronBytes?.let {
                        runCatching { parseMetronMetadata(it) }
                            .onFailure { Timber.e(it, "Failed to parse ${MetronInfoParser.METRON_INFO_FILE} from ${chapterFile.name}") }
                            .getOrNull()
                    }

                if (comicInfo != null && comicBytes != null) {
                    val targetDir = chapterFile.parentFile ?: mangaDirs.first()
                    runCatching { writeBytesSafely(File(targetDir, COMIC_INFO_FILE), comicBytes) }
                        .onFailure { Timber.e(it, "Failed to write extracted $COMIC_INFO_FILE for ${manga.title}") }
                    val updated = manga.copyWithComicInfo(comicInfo)
                    if (metron != null && metronBytes != null) {
                        runCatching { writeBytesSafely(File(targetDir, MetronInfoParser.METRON_INFO_FILE), metronBytes) }
                            .onFailure { Timber.e(it, "Failed to write extracted ${MetronInfoParser.METRON_INFO_FILE} for ${manga.title}") }
                        applyMetronMetadata(
                            target = updated,
                            metron = metron,
                            overwriteExisting = false,
                            allowTitleFallback = comicInfo.series.isNullOrBlank(),
                        )
                    }
                    (comicInfo.language ?: metron?.language)?.let(onLanguage)
                    return updated
                }

                if (metron != null && metronBytes != null) {
                    val targetDir = chapterFile.parentFile ?: mangaDirs.first()
                    runCatching { writeBytesSafely(File(targetDir, MetronInfoParser.METRON_INFO_FILE), metronBytes) }
                        .onFailure { Timber.e(it, "Failed to write extracted ${MetronInfoParser.METRON_INFO_FILE} for ${manga.title}") }
                    metron.language?.let(onLanguage)
                    return manga.copyWithMetronMetadata(metron)
                }
            }

            if (chapterFiles.isNotEmpty() && !hadReadFailure) {
                runCatching { File(mangaDirs.first(), NO_XML_FILE).createNewFile() }
            }
            return manga
        }

        internal fun writeComicInfoMetadata(
            directory: File,
            manga: SManga,
            lang: String?,
        ) {
            val comicInfoFile = findRootComicInfoFile(listOf(directory)) ?: File(directory, COMIC_INFO_FILE)
            val existing =
                comicInfoFile
                    .takeIf { it.isFile }
                    ?.let { file -> runCatching { file.inputStream().use { ComicInfo.parse(it) } }.getOrNull() }
            val resolvedLanguage = if (lang != null) normalizeLanguage(lang) else existing?.language
            val updated =
                (existing ?: ComicInfo()).copy(
                    series = manga.title.ifBlank { null },
                    writer = manga.author?.takeIf { it.isNotBlank() },
                    penciller = manga.artist?.takeIf { it.isNotBlank() },
                    summary = manga.description?.takeIf { it.isNotBlank() },
                    genre =
                        manga.genre
                            ?.split(',')
                            ?.map { it.trim() }
                            ?.filter { it.isNotEmpty() }
                            ?.joinToString(", ")
                            ?.takeIf { it.isNotEmpty() },
                    publishingStatus = ComicInfoPublishingStatus.toComicInfoValue(manga.status),
                    language = resolvedLanguage,
                )
            writeBytesSafely(comicInfoFile, updated.toXml().toByteArray(Charsets.UTF_8))
            findNoXmlFiles(listOf(directory)).forEach(File::delete)
            directory
                .listFiles()
                ?.filter { it.isFile && !isHiddenDotFile(it.name) && it.extension.equals("json", ignoreCase = true) }
                ?.forEach(File::delete)
        }

        private fun resolveFormat(file: File): Format? =
            when {
                file.isDirectory -> Format.Directory(file)
                ArchiveFormat.isSupportedArchiveExtension(file.extension) -> Format.Archive(file)
                ArchiveFormat.isEpubExtension(file.extension) -> Format.Epub(file)
                ArchiveFormat.isPdfExtension(file.extension) -> Format.Pdf(file)
                else -> null
            }

        private fun readChapterComicInfoBytes(
            chapterFile: File,
            seriesUrl: String? = null,
        ): ByteArray? =
            when (val format = resolveFormat(chapterFile)) {
                is Format.Directory ->
                    format.file
                        .listFiles()
                        ?.firstOrNull { it.isFile && it.name.equals(COMIC_INFO_FILE, ignoreCase = true) }
                        ?.takeIf { it.length() <= MAX_COMIC_INFO_BYTES }
                        ?.inputStream()
                        ?.use { it.readBytesCapped() }
                is Format.Archive -> {
                    val passphrases = vaultPassphrasesFor(format.file, seriesUrl)
                    try {
                        format.file.archiveReader(passphrases = passphrases).use { reader ->
                            val entryName = reader.useEntries { entries -> ArchiveFormat.findComicInfoEntry(entries)?.name }
                            entryName?.let { name -> reader.getInputStream(name)?.use { it.readBytesCapped() } }
                        }
                    } catch (_: EncryptedArchiveException) {
                        null
                    } finally {
                        passphrases.forEach { it.fill('\u0000') }
                    }
                }
                is Format.Epub ->
                    EpubFile(format.file).use { epub ->
                        epub.getEntry(COMIC_INFO_FILE)?.let { entry -> epub.getInputStream(entry).use { it.readBytesCapped() } }
                    }
                is Format.Pdf, null -> null
            }

        private fun InputStream.readBytesCapped(maxBytes: Int = MAX_COMIC_INFO_BYTES): ByteArray? {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) return null
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }

        private fun findRootComicInfoFile(mangaDirs: List<File>): File? =
            mangaDirs
                .asSequence()
                .flatMap { it.listFiles().orEmpty().asSequence() }
                .firstOrNull { it.isFile && it.name.equals(COMIC_INFO_FILE, ignoreCase = true) }

        private fun findRootMetronInfoFile(mangaDirs: List<File>): File? =
            mangaDirs
                .asSequence()
                .flatMap { it.listFiles().orEmpty().asSequence() }
                .firstOrNull {
                    it.isFile &&
                        it.length() <= MAX_COMIC_INFO_BYTES &&
                        it.name.equals(MetronInfoParser.METRON_INFO_FILE, ignoreCase = true)
                }

        private fun readChapterMetronInfoBytes(
            chapterFile: File,
            seriesUrl: String? = null,
        ): ByteArray? =
            when (val format = resolveFormat(chapterFile)) {
                is Format.Directory ->
                    format.file
                        .listFiles()
                        ?.firstOrNull { it.isFile && it.name.equals(MetronInfoParser.METRON_INFO_FILE, ignoreCase = true) }
                        ?.takeIf { it.length() <= MAX_COMIC_INFO_BYTES }
                        ?.inputStream()
                        ?.use { it.readBytesCapped() }
                is Format.Archive -> {
                    if (format.file.length() == 0L) return null
                    val passphrases = vaultPassphrasesFor(format.file, seriesUrl)
                    try {
                        format.file.archiveReader(passphrases = passphrases).use { reader ->
                            val entryName =
                                reader.useEntries { entries ->
                                    entries
                                        .firstOrNull { entry ->
                                            entry.isFile &&
                                                !ArchiveFormat.isHiddenEntry(entry.name) &&
                                                entry.name
                                                    .substringAfterLast('/')
                                                    .substringAfterLast('\\')
                                                    .equals(MetronInfoParser.METRON_INFO_FILE, ignoreCase = true)
                                        }?.name
                                }
                            entryName?.let { name -> reader.getInputStream(name)?.use { it.readBytesCapped() } }
                        }
                    } catch (_: EncryptedArchiveException) {
                        null
                    } catch (_: Exception) {
                        null
                    } finally {
                        passphrases.forEach { it.fill('\u0000') }
                    }
                }
                is Format.Epub -> {
                    if (format.file.length() == 0L) return null
                    runCatching {
                        EpubFile(format.file).use { epub ->
                            epub.getEntry(MetronInfoParser.METRON_INFO_FILE)?.let { entry ->
                                epub.getInputStream(entry).use { it.readBytesCapped() }
                            }
                        }
                    }.getOrNull()
                }
                is Format.Pdf, null -> null
            }

        private data class ParsedMetronMetadata(
            val title: String?,
            val description: String?,
            val genres: List<String>,
            val authors: List<String>,
            val artists: List<String>,
            val status: Int?,
            val language: String?,
        )

        internal fun applyMetronInfoBytes(
            target: SManga,
            bytes: ByteArray,
            overwriteExisting: Boolean,
        ): Boolean {
            val parsed = parseMetronMetadata(bytes) ?: return false
            applyMetronMetadata(target, parsed, overwriteExisting)
            return true
        }

        private fun parseMetronMetadata(bytes: ByteArray): ParsedMetronMetadata? {
            val metronInfo = MetronInfoParser.parse(bytes.inputStream()) ?: return null
            val root =
                runCatching { parseSecureXmlDocument(bytes.inputStream()).documentElement }
                    .getOrNull()
                    ?: return ParsedMetronMetadata(
                        title = metronInfo.seriesName,
                        description = null,
                        genres = emptyList(),
                        authors = emptyList(),
                        artists = emptyList(),
                        status = null,
                        language = null,
                    )

            val seriesElement = root.firstChildElement("Series")
            val description =
                root.firstChildText("Summary")
                    ?: root.firstChildText("Description")
                    ?: seriesElement?.firstChildText("Summary")

            val genres = linkedSetOf<String>()
            root.firstChildElement("Genres")?.childElements("Genre")?.forEach { elem ->
                elem.textContent?.trim()?.takeIf { it.isNotEmpty() }?.let { genres += it }
            }
            root.firstChildElement("Tags")?.childElements("Tag")?.forEach { elem ->
                elem.textContent?.trim()?.takeIf { it.isNotEmpty() }?.let { genres += it }
            }
            root.firstChildText("Genre")?.split(',')?.forEach { token ->
                token.trim().takeIf { it.isNotEmpty() }?.let { genres += it }
            }

            val authors = linkedSetOf<String>()
            val artists = linkedSetOf<String>()
            val unroledCreators = linkedSetOf<String>()
            root.firstChildElement("Credits")?.childElements("Credit")?.forEach { creditElem ->
                val creator = creditElem.firstChildText("Creator") ?: return@forEach
                val roles =
                    creditElem
                        .firstChildElement("Roles")
                        ?.childElements("Role")
                        ?.mapNotNull { it.textContent?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotEmpty) }
                        .orEmpty()
                if (roles.isEmpty()) {
                    unroledCreators += creator
                } else {
                    var matched = false
                    for (role in roles) {
                        if (role in METRON_WRITER_ROLES) {
                            authors += creator
                            matched = true
                        }
                        if (role in METRON_ARTIST_ROLES) {
                            artists += creator
                            matched = true
                        }
                    }
                    if (!matched) {
                        unroledCreators += creator
                    }
                }
            }
            if (authors.isEmpty()) {
                root.firstChildText("Writer")?.let { authors += it }
                root.firstChildText("Author")?.let { authors += it }
            }
            if (artists.isEmpty()) {
                root.firstChildText("Artist")?.let { artists += it }
                root.firstChildText("Penciller")?.let { artists += it }
            }
            if (authors.isEmpty() && unroledCreators.isNotEmpty()) {
                authors += unroledCreators
            }

            val rawStatus = root.firstChildText("Status") ?: seriesElement?.firstChildText("Status")
            val status = parseMetronStatus(rawStatus)
            val language =
                normalizeLanguage(
                    seriesElement?.firstChildText("Language")
                        ?: root.firstChildText("Language")
                        ?: root.firstChildText("LanguageISO"),
                )

            return ParsedMetronMetadata(
                title = metronInfo.seriesName,
                description = description,
                genres = genres.toList(),
                authors = authors.toList(),
                artists = artists.toList(),
                status = status,
                language = language,
            )
        }

        private fun parseMetronStatus(raw: String?): Int? {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val mapped = ComicInfoPublishingStatus.toSMangaValue(trimmed)
            if (mapped != SManga.UNKNOWN || trimmed.equals("unknown", ignoreCase = true)) {
                return mapped
            }
            return when (trimmed.lowercase(Locale.ROOT)) {
                "continuing" -> SManga.ONGOING
                "ended", "finished", "complete" -> SManga.COMPLETED
                "hiatus" -> SManga.ON_HIATUS
                "abandoned", "canceled" -> SManga.CANCELLED
                else -> null
            }
        }

        private fun applyMetronMetadata(
            target: SManga,
            metron: ParsedMetronMetadata,
            overwriteExisting: Boolean,
            allowTitleFallback: Boolean = false,
        ) {
            if (!metron.title.isNullOrBlank() && (overwriteExisting || allowTitleFallback || target.title.isBlank())) {
                target.title = metron.title
            }
            if (!metron.description.isNullOrBlank() && (overwriteExisting || target.description.isNullOrBlank())) {
                target.description = metron.description
            }
            if (metron.authors.isNotEmpty() && (overwriteExisting || target.author.isNullOrBlank())) {
                target.author = metron.authors.joinToString(", ")
            }
            if (metron.artists.isNotEmpty() && (overwriteExisting || target.artist.isNullOrBlank())) {
                target.artist = metron.artists.joinToString(", ")
            }
            if (metron.genres.isNotEmpty()) {
                if (overwriteExisting || target.genre.isNullOrBlank()) {
                    target.genre = metron.genres.joinToString(", ")
                } else {
                    val existing =
                        target.genre
                            .orEmpty()
                            .split(',')
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                    target.genre = (existing + metron.genres).distinct().joinToString(", ")
                }
            }
            if (metron.status != null && (overwriteExisting || target.status == SManga.UNKNOWN)) {
                target.status = metron.status
            }
        }

        private fun SManga.copyWithMetronMetadata(metron: ParsedMetronMetadata): SManga =
            SManga.create().apply {
                url = this@copyWithMetronMetadata.url
                title = this@copyWithMetronMetadata.title
                author = this@copyWithMetronMetadata.author
                artist = this@copyWithMetronMetadata.artist
                description = this@copyWithMetronMetadata.description
                genre = this@copyWithMetronMetadata.genre
                status = this@copyWithMetronMetadata.status
                thumbnail_url = this@copyWithMetronMetadata.thumbnail_url
                applyMetronMetadata(this, metron, overwriteExisting = true)
            }

        private val METRON_WRITER_ROLES = setOf("writer", "story", "script", "author", "plotter")
        private val METRON_ARTIST_ROLES = setOf("artist", "penciller", "penciler", "inker", "illustrator", "colorist", "cover", "art")

        private fun findNoXmlFiles(mangaDirs: List<File>): List<File> =
            mangaDirs
                .flatMap { it.listFiles().orEmpty().toList() }
                .filter { it.isFile && it.name.equals(NO_XML_FILE, ignoreCase = true) }

        private fun findLegacyJsonEntry(mangaDirs: List<File>): Pair<File, File>? =
            mangaDirs
                .asSequence()
                .flatMap { dir ->
                    dir
                        .listFiles()
                        .orEmpty()
                        .asSequence()
                        .filter { it.isFile && !isHiddenDotFile(it.name) && it.extension.equals("json", ignoreCase = true) }
                        .sortedWith(
                            compareBy<File>(
                                {
                                    when (it.name.lowercase(Locale.ROOT)) {
                                        "details.json" -> 0
                                        "info.json" -> 1
                                        else -> 2
                                    }
                                },
                                { it.name.lowercase(Locale.ROOT) },
                            ),
                        ).map { dir to it }
                }.firstOrNull()

        private fun writeBytesSafely(
            target: File,
            bytes: ByteArray,
        ) {
            val temp = File(target.parentFile, ".${target.name}.tmp")
            try {
                temp.writeBytes(bytes)
                if (temp.renameTo(target)) return
                target.writeBytes(bytes)
            } finally {
                if (temp.exists()) {
                    temp.delete()
                }
            }
        }

        private fun normalizeLanguage(language: String?): String? =
            language
                ?.trim()
                ?.takeIf {
                    it.isNotEmpty() &&
                        !it.equals("other", ignoreCase = true) &&
                        !it.equals("all", ignoreCase = true) &&
                        !it.equals("und", ignoreCase = true)
                }

        private fun File.chapterDisplayName(): String = if (isDirectory) name else nameWithoutExtension

        private fun SManga.copyWithComicInfo(comicInfo: ComicInfo): SManga =
            SManga.create().apply {
                url = this@copyWithComicInfo.url
                title = this@copyWithComicInfo.title
                author = this@copyWithComicInfo.author
                artist = this@copyWithComicInfo.artist
                description = this@copyWithComicInfo.description
                genre = this@copyWithComicInfo.genre
                status = this@copyWithComicInfo.status
                thumbnail_url = this@copyWithComicInfo.thumbnail_url
                copyFromComicInfo(comicInfo)
            }

        private fun MangaJson.toComicInfo(fallback: SManga? = null): ComicInfo =
            ComicInfo(
                series = title?.takeIf { it.isNotBlank() } ?: fallback?.title?.takeIf { it.isNotBlank() },
                writer = author?.takeIf { it.isNotBlank() } ?: fallback?.author?.takeIf { it.isNotBlank() },
                penciller = artist?.takeIf { it.isNotBlank() } ?: fallback?.artist?.takeIf { it.isNotBlank() },
                summary = description?.takeIf { it.isNotBlank() } ?: fallback?.description?.takeIf { it.isNotBlank() },
                genre =
                    (genre?.toList() ?: fallback?.genre?.split(','))
                        ?.map { it.trim() }
                        ?.filter { it.isNotEmpty() }
                        ?.joinToString(", ")
                        ?.takeIf { it.isNotEmpty() },
                publishingStatus = (status ?: fallback?.status)?.let(ComicInfoPublishingStatus::toComicInfoValue),
                language = normalizeLanguage(lang),
            )

        internal fun sortLocalChapters(chapters: List<SChapter>): List<SChapter> {
            val hasSplitArchives = chapters.any { it.url.count { ch -> ch == '/' } >= 2 }
            if (!hasSplitArchives) {
                return chapters.sortedWith { c1, c2 ->
                    val c = c2.chapter_number.compareTo(c1.chapter_number)
                    if (c == 0) c2.name.compareToCaseInsensitiveNaturalOrder(c1.name) else c
                }
            }
            return chapters.sortedWith { c1, c2 ->
                val archive1 = c1.url.split('/').getOrNull(1).orEmpty()
                val archive2 = c2.url.split('/').getOrNull(1).orEmpty()
                val archiveOrder = archive2.compareToCaseInsensitiveNaturalOrder(archive1)
                if (archiveOrder != 0) {
                    archiveOrder
                } else {
                    val folder1 = c1.url.split('/').drop(2).joinToString("/")
                    val folder2 = c2.url.split('/').drop(2).joinToString("/")
                    val folderOrder = folder2.compareToCaseInsensitiveNaturalOrder(folder1)
                    if (folderOrder != 0) {
                        folderOrder
                    } else {
                        c2.name.compareToCaseInsensitiveNaturalOrder(c1.name)
                    }
                }
            }
        }

        internal suspend fun loadChaptersFromFiles(
            manga: SManga,
            orderedFiles: List<File>,
            splitTankobon: Boolean,
            concurrency: Int = CHAPTER_SCAN_CONCURRENCY,
            passphrasesFor: (File) -> List<CharArray> = { vaultPassphrasesFor(it, manga.url) },
            onInvalidFormat: (File) -> Format = { throw IllegalArgumentException("Invalid local chapter format: ${it.name}") },
        ): List<SChapter> {
            val chapters =
                if (orderedFiles.size <= 1 || concurrency <= 1) {
                    orderedFiles.flatMap { chapterFile ->
                        inspectChapterFile(manga, chapterFile, splitTankobon, passphrasesFor, onInvalidFormat)
                    }
                } else {
                    withContext(Dispatchers.IO) {
                        val semaphore = Semaphore(concurrency)
                        coroutineScope {
                            orderedFiles
                                .map { chapterFile ->
                                    async {
                                        semaphore.withPermit {
                                            inspectChapterFile(manga, chapterFile, splitTankobon, passphrasesFor, onInvalidFormat)
                                        }
                                    }
                                }.awaitAll()
                                .flatten()
                        }
                    }
                }

            ChapterRecognition.parseChapterNumbers(manga, chapters)

            return sortLocalChapters(chapters)
        }

        private fun inspectChapterFile(
            manga: SManga,
            chapterFile: File,
            splitTankobon: Boolean,
            passphrasesFor: (File) -> List<CharArray>,
            onInvalidFormat: (File) -> Format,
        ): List<SChapter> {
            val format = resolveFormat(chapterFile) ?: onInvalidFormat(chapterFile)
            if (format is Format.Archive) {
                return inspectArchiveChapterFile(manga, chapterFile, splitTankobon, passphrasesFor(chapterFile))
            }
            return listOf(
                SChapter.create().apply {
                    url = "${manga.url}/${chapterFile.name}"
                    name = chapterFile.chapterDisplayName()
                    date_upload = chapterFile.lastModified()

                    if (format is Format.Epub) {
                        runCatching {
                            EpubFile(format.file).use { epub ->
                                epub.fillChapterMetadata(this)
                            }
                        }.onFailure { Timber.e(it, "Failed to read EPUB metadata for ${chapterFile.name}") }
                    } else {
                        runCatching { readChapterComicInfoBytes(chapterFile, manga.url) }
                            .onFailure { Timber.e(it, "Failed to read $COMIC_INFO_FILE for ${chapterFile.name}") }
                            .getOrNull()
                            ?.let { bytes -> ComicInfo.parse(bytes.inputStream()) }
                            ?.let { copyFromComicInfo(it) }
                    }
                },
            )
        }

        private fun inspectArchiveChapterFile(
            manga: SManga,
            chapterFile: File,
            splitTankobon: Boolean,
            passphrases: List<CharArray>,
        ): List<SChapter> {
            var comicInfo: ComicInfo? = null
            try {
                chapterFile.archiveReader(passphrases = passphrases).use { reader ->
                    val entriesList = reader.useEntries { it.toList() }
                    val split =
                        if (splitTankobon) {
                            LocalArchiveChapterSplitter.analyze(
                                entries = entriesList.asSequence(),
                                naturalComparator = Comparator { a, b -> a.compareToCaseInsensitiveNaturalOrder(b) },
                            ) as? LocalArchiveSplitResult.SplitChapters
                        } else {
                            null
                        }

                    if (split != null) {
                        val rootComicName =
                            entriesList.firstOrNull {
                                it.isFile &&
                                    !ArchiveFormat.isHiddenEntry(it.name) &&
                                    '/' !in (LocalArchiveChapterSplitter.normalizeEntryPath(it.name).orEmpty()) &&
                                    it.name.equals(COMIC_INFO_FILE, ignoreCase = true)
                            }?.name
                        val volumeComicInfo =
                            runCatching {
                                rootComicName
                                    ?.let { name -> reader.getInputStream(name)?.use { it.readBytesCapped() } }
                                    ?.let { bytes -> ComicInfo.parse(bytes.inputStream()) }
                            }.getOrNull()

                        return split.folders.reversed().map { folder ->
                            SChapter.create().apply {
                                url = "${manga.url}/${chapterFile.name}/${folder.normalizedPath}"
                                name = folder.displayName
                                date_upload = chapterFile.lastModified()
                                if (volumeComicInfo != null) {
                                    val temp = SChapter.create().apply { copyFromComicInfo(volumeComicInfo) }
                                    if (temp.date_upload > 0L) date_upload = temp.date_upload
                                    if (!temp.scanlator.isNullOrBlank()) scanlator = temp.scanlator
                                }
                            }
                        }
                    }

                    val comicInfoEntry = ArchiveFormat.findComicInfoEntry(entriesList.asSequence())
                    comicInfo =
                        runCatching {
                            comicInfoEntry
                                ?.let { entry -> reader.getInputStream(entry.name)?.use { it.readBytesCapped() } }
                                ?.let { bytes -> ComicInfo.parse(bytes.inputStream()) }
                        }.onFailure { Timber.e(it, "Failed to read $COMIC_INFO_FILE for ${chapterFile.name}") }
                            .getOrNull()
                }
            } catch (_: EncryptedArchiveException) {
            } catch (e: Exception) {
                Timber.e(e, "Failed to inspect archive ${chapterFile.name}")
            } finally {
                passphrases.forEach { it.fill('\u0000') }
            }

            return listOf(
                SChapter.create().apply {
                    url = "${manga.url}/${chapterFile.name}"
                    name = chapterFile.chapterDisplayName()
                    date_upload = chapterFile.lastModified()
                    comicInfo?.let { copyFromComicInfo(it) }
                },
            )
        }

        internal fun resolveArchiveAndFolder(
            baseDirs: List<File>,
            chapterUrl: String,
        ): Pair<File, String?>? {
            if (chapterUrl.isBlank() || '\u0000' in chapterUrl) return null
            for (dir in baseDirs) {
                val direct = resolveSafeChild(dir, chapterUrl)
                if (direct != null && direct.exists()) {
                    return direct to null
                }
            }
            val segments = chapterUrl.replace('\\', '/').split('/')
            if (segments.size < 3) return null
            val mangaAndArchive = "${segments[0]}/${segments[1]}"
            val folderRaw = segments.drop(2).joinToString("/")
            val normalizedFolder = LocalArchiveChapterSplitter.normalizeEntryPath(folderRaw) ?: return null
            for (dir in baseDirs) {
                val archiveFile = resolveSafeChild(dir, mangaAndArchive) ?: continue
                if (archiveFile.isFile && ArchiveFormat.isSupportedArchiveExtension(archiveFile.extension)) {
                    return archiveFile to normalizedFolder
                }
            }
            return null
        }

        internal fun vaultPassphrasesFor(
            archiveFile: File,
            seriesUrl: String?,
        ): List<CharArray> =
            runCatching {
                AppGraph.get().archivePasswordVault.candidatesFor(
                    archiveId = archiveFile.canonicalPath,
                    seriesId = seriesUrl,
                )
            }.getOrDefault(emptyList())

        internal fun getLegacyBaseDirectories(context: Context): List<File> {
            val folders = listOf(context.getString(R.string.app_name), "TachiyomiS97", "Tachiyomi")
            return DiskUtil.getExternalStorages(context).flatMap { storage ->
                folders.map { folder -> File(storage, "$folder/local") }
            }
        }

        private fun getBaseDirectories(context: Context): List<File> {
            val unifiedDir =
                runCatching {
                    AppGraph.get().storageManager
                        .getLocalSourceDirectory()
                        ?.filePath
                        ?.let(::File)
                }.getOrNull()
            return (listOfNotNull(unifiedDir) + getLegacyBaseDirectories(context)).distinct()
        }
    }

    private val json: Json by fromAppGraph { it.json }

    override val id = ID
    override val name = context.getString(R.string.local_source)
    override val lang = "other"
    override val supportsLatest = true

    override fun toString() = name

    override suspend fun getPopularManga(page: Int) = getSearchManga(page, "", popularFilters)

    override suspend fun getSearchManga(
        page: Int,
        query: String,
        filters: FilterList,
    ): MangasPage {
        val baseDirs = getBaseDirectories(context)
        val modifiedAfter = if (filters === latestFilters) System.currentTimeMillis() - LATEST_THRESHOLD else 0L
        val state = ((if (filters.isEmpty()) popularFilters else filters)[0] as OrderBy).state
        val mangas =
            browseLocalManga(
                baseDirs = baseDirs,
                query = query,
                modifiedAfter = modifiedAfter,
                sortByDate = state?.index == 1,
                ascending = state?.ascending ?: true,
                extractCoverFromChapter = { chapterFile, manga ->
                    try {
                        extractCoverFromChapterFile(chapterFile, baseDirs, manga)
                    } catch (e: Exception) {
                        Timber.e(e, "Error updating cover for ${manga.title}")
                        null
                    }
                },
            )
        return MangasPage(mangas, false)
    }

    override suspend fun getLatestUpdates(page: Int) = getSearchManga(page, "", latestFilters)

    override suspend fun getMangaDetails(manga: SManga): SManga =
        withContext(Dispatchers.IO) {
            val baseDirs = getBaseDirectories(context)
            val existingCover = findCoverFile(baseDirs, manga.url)
            val baseManga =
                if (manga.thumbnail_url.isNullOrBlank() && existingCover != null) {
                    SManga.create().apply {
                        url = manga.url
                        title = manga.title
                        author = manga.author
                        artist = manga.artist
                        description = manga.description
                        genre = manga.genre
                        status = manga.status
                        thumbnail_url = existingCover.absolutePath
                    }
                } else {
                    manga
                }
            resolveMangaMetadata(
                baseDirs = baseDirs,
                manga = baseManga,
                json = json,
                onLanguage = { langMap[manga.url] = it },
            )
        }

    fun updateMangaInfo(
        manga: SManga,
        lang: String?,
    ) {
        val directory =
            getBaseDirectories(context)
                .mapNotNull { resolveSafeChild(it, manga.url) }
                .find { it.isDirectory }
                ?: return
        lang?.let { langMap[manga.url] = it }
        writeComicInfoMetadata(directory, manga, lang)
    }

    @Serializable
    data class MangaJson(
        val title: String? = null,
        val author: String? = null,
        val artist: String? = null,
        val description: String? = null,
        val genre: Array<String>? = null,
        val status: Int? = null,
        val lang: String? = null,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as MangaJson

            if (title != other.title) return false
            return true
        }

        override fun hashCode(): Int = title.hashCode()
    }

    override suspend fun getChapterList(manga: SManga): List<SChapter> =
        withContext(Dispatchers.IO) {
            val baseDirs = getBaseDirectories(context)
            val splitTankobon =
                runCatching { AppGraph.get().preferencesHelper.splitLocalTankobonArchives().get() }
                    .getOrDefault(true)
            val orderedFiles =
                listChapterFiles(baseDirs, manga.url)
                    .sortedWith { f1, f2 ->
                        f2.chapterDisplayName().compareToCaseInsensitiveNaturalOrder(f1.chapterDisplayName())
                    }

            loadChaptersFromFiles(
                manga = manga,
                orderedFiles = orderedFiles,
                splitTankobon = splitTankobon,
                onInvalidFormat = { throw Exception(context.getString(R.string.local_invalid_format)) },
            )
        }

    override suspend fun getPageList(chapter: SChapter) = throw Exception("Unused")

    fun getFormat(chapter: SChapter): Format {
        val baseDirs = getBaseDirectories(context)
        val (file, folderPrefix) =
            resolveArchiveAndFolder(baseDirs, chapter.url)
                ?: throw Exception(context.getString(R.string.chapter_not_found))
        return if (folderPrefix != null) {
            Format.Archive(file = file, entryFolderPrefix = folderPrefix)
        } else {
            getFormat(file)
        }
    }

    private fun getFormat(file: File): Format = resolveFormat(file) ?: throw Exception(context.getString(R.string.local_invalid_format))

    private fun extractCoverFromChapterFile(
        chapterFile: File,
        baseDirs: List<File>,
        manga: SManga,
    ): File? {
        val mangaDir = chapterFile.parentFile ?: return null
        val baseDir = mangaDir.parentFile ?: baseDirs.firstOrNull() ?: return null
        val format = resolveFormat(chapterFile) ?: return null
        return openFirstChapterImage(format, manga.url) { stream ->
            writeCoverFile(
                baseDir = baseDir,
                mangaDirName = mangaDir.name,
                input = stream,
                onNoMediaCreated = { DiskUtil.scanMedia(context, it) },
            )
        }?.also { manga.thumbnail_url = it.absolutePath }
    }

    private fun <T> openFirstChapterImage(
        format: Format,
        seriesUrl: String?,
        block: (InputStream) -> T,
    ): T? =
        when (format) {
            is Format.Directory ->
                format.file
                    .listFiles()
                    ?.asSequence()
                    ?.filter { it.isFile && !isHiddenDotFile(it.name) }
                    ?.sortedWith { f1, f2 -> f1.name.compareToCaseInsensitiveNaturalOrder(f2.name) }
                    ?.firstOrNull(::isImageFile)
                    ?.inputStream()
                    ?.use(block)
            is Format.Archive -> {
                val passphrases = vaultPassphrasesFor(format.file, seriesUrl)
                try {
                    format.file.archiveReader(passphrases = passphrases).use { reader ->
                        val entry =
                            reader.useEntries { entries ->
                                entries
                                    .filter { it.isFile && !ArchiveFormat.isHiddenEntry(it.name) }
                                    .sortedWith { f1, f2 -> f1.name.compareToCaseInsensitiveNaturalOrder(f2.name) }
                                    .firstOrNull { isArchiveImageEntry(it, reader) }
                            }
                        entry?.let { reader.getInputStream(it.name)?.use(block) }
                    }
                } catch (_: EncryptedArchiveException) {
                    null
                } finally {
                    passphrases.forEach { it.fill('\u0000') }
                }
            }
            is Format.Epub ->
                EpubFile(format.file).use { epub ->
                    epub
                        .getImagesFromPages()
                        .firstOrNull { !ArchiveFormat.isHiddenEntry(it) }
                        ?.let { epub.getEntry(it) }
                        ?.let { epub.getInputStream(it).use(block) }
                }
            is Format.Pdf -> PdfPageLoader.openFirstPageStream(format.file)?.use(block)
        }

    private fun isArchiveImageEntry(
        entry: ArchiveEntry,
        reader: ArchiveReader,
    ): Boolean =
        ArchiveFormat.extensionOf(entry.name) in SUPPORTED_IMAGE_EXTENSIONS ||
            ImageUtil.isImage(entry.name) {
                reader.getInputStream(entry.name) ?: throw IOException("Archive entry not found: ${entry.name}")
            }

    override fun getFilterList() = popularFilters

    private val popularFilters = FilterList(OrderBy(context))
    private val latestFilters = FilterList(OrderBy(context).apply { state = Filter.Sort.Selection(1, false) })

    private class OrderBy(
        context: Context,
    ) : Filter.Sort(
            context.getString(R.string.order_by),
            arrayOf(context.getString(R.string.title), context.getString(R.string.date)),
            Selection(0, true),
        )

    sealed class Format {
        data class Directory(
            val file: File,
        ) : Format()

        data class Archive(
            val file: File,
            val entryFolderPrefix: String? = null,
        ) : Format()

        data class Epub(
            val file: File,
        ) : Format()

        data class Pdf(
            val file: File,
        ) : Format()
    }
}
