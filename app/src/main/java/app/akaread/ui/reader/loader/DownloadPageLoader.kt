package app.akaread.ui.reader.loader

import android.app.Application
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadManager
import app.akaread.data.download.DownloadProvider
import app.akaread.di.fromAppGraph
import app.akaread.ui.reader.audio.ReaderAudioManifest
import app.akaread.ui.reader.audio.resolveRelativeAudioPath
import app.akaread.ui.reader.model.ReaderChapter
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.util.storage.archive.archiveReader
import app.akaread.util.system.withIOContext
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Page
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Loader used to load a chapter from the downloaded chapters.
 */
class DownloadPageLoader(
    private val chapter: ReaderChapter,
    private val manga: Manga,
    private val source: Source,
    private val downloadManager: DownloadManager,
    private val downloadProvider: DownloadProvider,
) : PageLoader() {
    // Needed to open input streams
    private val context: Application by fromAppGraph { it.application }

    private var archivePageLoader: ArchivePageLoader? = null
    private var chapterDir: UniFile? = null

    @Volatile
    private var directoryAudioManifest: ReaderAudioManifest? = null

    private val extractLock = Any()
    private var tempAudioDir: File? = null

    override val audioManifest: ReaderAudioManifest?
        get() = archivePageLoader?.audioManifest ?: directoryAudioManifest

    override fun recycle() {
        super.recycle()
        archivePageLoader?.recycle()
        archivePageLoader = null
        synchronized(extractLock) {
            tempAudioDir?.deleteRecursively()
            tempAudioDir = null
        }
    }

    /**
     * Returns the pages found on this downloaded chapter.
     */
    override suspend fun getPages(): List<ReaderPage> {
        val dbChapter = chapter.chapter
        val chapterPath = downloadProvider.findChapterDir(dbChapter, manga, source)
        return if (chapterPath?.isFile == true) {
            getPagesFromArchive(chapterPath)
        } else {
            chapterDir = chapterPath
            getPagesFromDirectory(chapterPath)
        }
    }

    private suspend fun getPagesFromArchive(chapterPath: UniFile): List<ReaderPage> {
        val loader = ArchivePageLoader(chapterPath.archiveReader(context), context.cacheDir)
        val previous = archivePageLoader
        archivePageLoader = loader
        previous?.recycle()
        return try {
            loader.getPages()
        } catch (e: Throwable) {
            if (archivePageLoader === loader) {
                archivePageLoader = null
            }
            loader.recycle()
            throw e
        }
    }

    private fun getPagesFromDirectory(chapterPath: UniFile?): List<ReaderPage> {
        val filesByUri =
            chapterPath
                ?.listFiles()
                .orEmpty()
                .associateBy({ it.uri }, { it.name })
        directoryAudioManifest = loadDirectoryAudioManifest(chapterPath)

        val pages = downloadManager.buildPageList(source, manga, chapter.chapter)
        return pages.map { page ->
            ReaderPage(
                index = page.index,
                url = page.url,
                imageUrl = page.imageUrl,
                stream = {
                    val uri = page.uri ?: throw IOException("Missing page URI")
                    context.contentResolver.openInputStream(uri)
                        ?: throw IOException("Failed to open page stream: $uri")
                },
                musicKey = page.musicKey,
                pageFileName = filesByUri[page.uri],
            ).apply {
                status = Page.State.READY
            }
        }
    }

    override suspend fun resolveAudioFile(
        page: ReaderPage,
        key: String,
    ): File? {
        if (isRecycled) return null
        archivePageLoader?.let { return it.resolveAudioFile(page, key) }

        val dir = chapterDir ?: return null
        val safeRelativePath = resolveRelativeAudioPath(key) ?: return null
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

                val audioUniFile = findRelativeUniFile(dir, safeRelativePath) ?: return@synchronized null
                targetFile.parentFile?.mkdirs()
                val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
                try {
                    audioUniFile.openInputStream().use { input ->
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
                    Timber.w(e, "Failed to copy downloaded chapter audio %s", safeRelativePath)
                    null
                }
            }
        }
    }

    private fun loadDirectoryAudioManifest(dir: UniFile?): ReaderAudioManifest? {
        if (dir == null) return null
        val bgmFile =
            dir.findFile(ReaderAudioManifest.BGM_SIDECAR, true)
                ?: dir.findFile(ReaderAudioManifest.OST_SIDECAR, true)
        val sfxFile = dir.findFile(ReaderAudioManifest.SFX_SIDECAR, true)
        if (bgmFile == null && sfxFile == null) return null

        val bgmJson = bgmFile?.let(::readUniFileText)
        val sfxJson = sfxFile?.let(::readUniFileText)
        return ReaderAudioManifest.parse(bgmJson = bgmJson, sfxJson = sfxJson).takeIf { it.hasEntries }
    }

    private fun readUniFileText(file: UniFile): String? =
        runCatching {
            file.openInputStream().use { input ->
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

    private fun findRelativeUniFile(
        root: UniFile,
        safeRelativePath: String,
    ): UniFile? {
        var current: UniFile = root
        for (segment in safeRelativePath.split('/')) {
            current = current.findFile(segment, true) ?: return null
        }
        return current.takeIf { it.isFile }
    }

    private fun ensureTempAudioDir(): File? {
        tempAudioDir?.let { if (it.exists() || it.mkdirs()) return it }
        val dir = File(File(context.cacheDir, DOWNLOAD_AUDIO_CACHE_DIR), UUID.randomUUID().toString())
        if (!dir.mkdirs() && !dir.isDirectory) return null
        tempAudioDir = dir
        return dir
    }

    override suspend fun loadPage(page: ReaderPage) {
        archivePageLoader?.loadPage(page)
    }

    private companion object {
        const val DOWNLOAD_AUDIO_CACHE_DIR = "reader_audio_download_cache"
        const val MAX_MANIFEST_BYTES = 1024 * 1024
    }
}
