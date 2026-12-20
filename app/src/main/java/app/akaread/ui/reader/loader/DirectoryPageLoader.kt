package app.akaread.ui.reader.loader

import app.akaread.ui.reader.audio.ReaderAudioManifest
import app.akaread.ui.reader.audio.resolveRelativeAudioPath
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.util.lang.compareToCaseInsensitiveNaturalOrder
import app.akaread.util.system.ImageUtil
import app.akaread.util.system.withIOContext
import eu.kanade.tachiyomi.source.model.Page
import java.io.File
import java.io.FileInputStream

/**
 * Loader used to load a chapter from a directory given on [file].
 */
class DirectoryPageLoader(
    val file: File,
) : PageLoader() {
    @Volatile
    private var loadedAudioManifest: ReaderAudioManifest? = null

    override val audioManifest: ReaderAudioManifest?
        get() = loadedAudioManifest

    /**
     * Returns the pages found on this directory ordered with a natural comparator.
     */
    override suspend fun getPages(): List<ReaderPage> {
        val allFiles = file.listFiles()?.toList().orEmpty()
        loadedAudioManifest = loadSidecarManifest(allFiles)
        return allFiles
            .filter { !it.isDirectory && !it.name.startsWith('.') && ImageUtil.isImage(it.name) { FileInputStream(it) } }
            .sortedWith { f1, f2 -> f1.name.compareToCaseInsensitiveNaturalOrder(f2.name) }
            .mapIndexed { i, img ->
                val streamFn = { FileInputStream(img) }
                ReaderPage(i, pageFileName = img.name).apply {
                    stream = streamFn
                    status = Page.State.READY
                }
            }
    }

    override suspend fun resolveAudioFile(
        page: ReaderPage,
        key: String,
    ): File? =
        withIOContext {
            val safeRelativePath = resolveRelativeAudioPath(key) ?: return@withIOContext null
            val rootCanonical = file.canonicalFile.path
            val candidate = File(file, safeRelativePath).canonicalFile
            if (candidate.path.startsWith(rootCanonical + File.separator) && candidate.isFile) {
                candidate
            } else {
                null
            }
        }

    /**
     * No additional action required to load the page
     */
    override suspend fun loadPage(page: ReaderPage) {}

    private fun loadSidecarManifest(files: List<File>): ReaderAudioManifest? {
        val bgmFile =
            files.firstOrNull { it.isFile && it.name.equals(ReaderAudioManifest.BGM_SIDECAR, ignoreCase = true) }
                ?: files.firstOrNull { it.isFile && it.name.equals(ReaderAudioManifest.OST_SIDECAR, ignoreCase = true) }
        val sfxFile =
            files.firstOrNull { it.isFile && it.name.equals(ReaderAudioManifest.SFX_SIDECAR, ignoreCase = true) }
        if (bgmFile == null && sfxFile == null) return null

        val bgmJson = bgmFile?.takeIf { it.length() <= MAX_MANIFEST_BYTES }?.runCatching { readText() }?.getOrNull()
        val sfxJson = sfxFile?.takeIf { it.length() <= MAX_MANIFEST_BYTES }?.runCatching { readText() }?.getOrNull()
        return ReaderAudioManifest.parse(bgmJson = bgmJson, sfxJson = sfxJson).takeIf { it.hasEntries }
    }

    private companion object {
        const val MAX_MANIFEST_BYTES = 1024L * 1024L
    }
}
