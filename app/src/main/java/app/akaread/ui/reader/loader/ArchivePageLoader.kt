package app.akaread.ui.reader.loader

import app.akaread.di.AppGraph
import app.akaread.ui.reader.audio.ReaderAudioManifest
import app.akaread.ui.reader.audio.resolveRelativeAudioPath
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.util.lang.compareToCaseInsensitiveNaturalOrder
import app.akaread.util.storage.archive.ArchiveFormat
import app.akaread.util.storage.archive.ArchiveReader
import app.akaread.util.storage.archive.LocalArchiveChapterSplitter
import app.akaread.util.system.ImageUtil
import app.akaread.util.system.withIOContext
import eu.kanade.tachiyomi.source.model.Page
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID

internal class ArchivePageLoader(
    private val reader: ArchiveReader,
    private val audioCacheParentDir: File? = null,
    private val entryFolderPrefix: String? = null,
) : PageLoader() {
    @Volatile
    private var loadedAudioManifest: ReaderAudioManifest? = null

    private var bgmBasePrefix: String = ""
    private var sfxBasePrefix: String = ""
    private var entryNamesByLower: Map<String, String> = emptyMap()
    private val extractLock = Any()
    private var tempAudioDir: File? = null

    override val audioManifest: ReaderAudioManifest?
        get() = loadedAudioManifest

    override suspend fun getPages(): List<ReaderPage> =
        reader.useEntries { entries ->
            val fileEntries =
                entries
                    .filter { it.isFile && !ArchiveFormat.isHiddenEntry(it.name) }
                    .toList()

            val lookup = HashMap<String, String>(fileEntries.size)
            var bgmEntry: String? = null
            var ostEntry: String? = null
            var sfxEntry: String? = null
            for (entry in fileEntries) {
                val normalized = entry.name.replace('\\', '/').trimStart('/').lowercase()
                lookup.putIfAbsent(normalized, entry.name)
                val base = normalized.substringAfterLast('/')
                when {
                    base == ReaderAudioManifest.BGM_SIDECAR && bgmEntry == null -> bgmEntry = entry.name
                    base == ReaderAudioManifest.OST_SIDECAR && ostEntry == null -> ostEntry = entry.name
                    base == ReaderAudioManifest.SFX_SIDECAR && sfxEntry == null -> sfxEntry = entry.name
                }
            }
            entryNamesByLower = lookup

            val chosenBgmEntry = bgmEntry ?: ostEntry
            bgmBasePrefix = entryDirPrefix(chosenBgmEntry)
            sfxBasePrefix = entryDirPrefix(sfxEntry)

            val bgmJson = chosenBgmEntry?.let(::readManifestEntryText)
            val sfxJson = sfxEntry?.let(::readManifestEntryText)
            loadedAudioManifest =
                if (bgmJson != null || sfxJson != null) {
                    ReaderAudioManifest.parse(bgmJson = bgmJson, sfxJson = sfxJson).takeIf { it.hasEntries }
                } else {
                    null
                }

            val scopedImageEntries =
                if (entryFolderPrefix != null) {
                    fileEntries.filter { LocalArchiveChapterSplitter.matchesFolderDirectChild(it.name, entryFolderPrefix) }
                } else {
                    fileEntries
                }

            scopedImageEntries
                .filter { ImageUtil.isImage(it.name) { openEntry(it.name) } }
                .sortedWith { f1, f2 -> f1.name.compareToCaseInsensitiveNaturalOrder(f2.name) }
                .mapIndexed { i, entry ->
                    ReaderPage(i, pageFileName = entry.name).apply {
                        stream = { openEntry(entry.name) }
                        status = Page.State.READY
                    }
                }
        }

    override suspend fun resolveAudioFile(
        page: ReaderPage,
        key: String,
    ): File? {
        if (isRecycled) return null
        val safeRelativePath = resolveRelativeAudioPath(key) ?: return null
        val resolvedEntry = resolveArchiveEntryName(safeRelativePath) ?: return null

        return withIOContext {
            synchronized(extractLock) {
                if (isRecycled) return@synchronized null
                val cacheRoot = ensureTempAudioDir() ?: return@synchronized null
                val cacheRootCanonical = cacheRoot.canonicalFile.path
                val targetFile = File(cacheRoot, safeRelativePath).canonicalFile
                if (!targetFile.path.startsWith(cacheRootCanonical + File.separator)) {
                    return@synchronized null
                }
                if (targetFile.isFile && targetFile.length() > 0L) {
                    return@synchronized targetFile
                }

                targetFile.parentFile?.mkdirs()
                val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
                try {
                    openEntry(resolvedEntry).use { input ->
                        tmpFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    if (!tmpFile.renameTo(targetFile)) {
                        tmpFile.copyTo(targetFile, overwrite = true)
                        tmpFile.delete()
                    }
                    targetFile.takeIf { it.isFile && it.length() > 0L }
                } catch (e: Throwable) {
                    tmpFile.delete()
                    Timber.w(e, "Failed to extract archive audio entry %s", resolvedEntry)
                    null
                }
            }
        }
    }

    private fun resolveArchiveEntryName(safeRelativePath: String): String? {
        val candidates =
            listOf(
                "$bgmBasePrefix$safeRelativePath",
                "$sfxBasePrefix$safeRelativePath",
                safeRelativePath,
            ).distinct()
        for (candidate in candidates) {
            val match = entryNamesByLower[candidate.trimStart('/').lowercase()]
            if (match != null) return match
        }
        return null
    }

    private fun entryDirPrefix(entryName: String?): String {
        val normalized = entryName?.replace('\\', '/')?.trimStart('/') ?: return ""
        val dir = normalized.substringBeforeLast('/', "")
        return if (dir.isEmpty()) "" else "$dir/"
    }

    private fun readManifestEntryText(entryName: String): String? =
        runCatching {
            openEntry(entryName).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    total += read
                    if (total > MAX_MANIFEST_BYTES) return@runCatching null
                    out.write(buf, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
        }.getOrNull()

    private fun ensureTempAudioDir(): File? {
        tempAudioDir?.let { if (it.exists() || it.mkdirs()) return it }
        val parent = audioCacheParentDir ?: runCatching { AppGraph.get().application.cacheDir }.getOrNull() ?: return null
        val dir = File(File(parent, ARCHIVE_AUDIO_CACHE_DIR), UUID.randomUUID().toString())
        if (!dir.mkdirs() && !dir.isDirectory) return null
        tempAudioDir = dir
        return dir
    }

    private fun openEntry(name: String) = reader.getInputStream(name) ?: throw IOException("Archive entry not found: $name")

    override suspend fun loadPage(page: ReaderPage) {
        check(!isRecycled)
    }

    override fun recycle() {
        super.recycle()
        reader.close()
        synchronized(extractLock) {
            tempAudioDir?.deleteRecursively()
            tempAudioDir = null
        }
    }

    private companion object {
        const val ARCHIVE_AUDIO_CACHE_DIR = "reader_audio_archive_cache"
        const val MAX_MANIFEST_BYTES = 1024 * 1024
    }
}
