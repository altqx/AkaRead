package app.akaread.ui.reader.loader

import eu.kanade.tachiyomi.source.model.Page
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.util.storage.EpubFile
import java.io.File
import java.io.IOException

/**
 * Loader used to load a chapter from a .epub file.
 */
class EpubPageLoader(
    file: File,
) : PageLoader() {
    private val epub = EpubFile(file)

    /**
     * Recycles this loader and the open zip.
     */
    override fun recycle() {
        super.recycle()
        epub.close()
    }

    override suspend fun getPages(): List<ReaderPage> =
        epub
            .getImagesFromPages()
            .mapIndexed { i, path ->
                val streamFn = {
                    val entry =
                        epub.getEntry(path)
                            ?: throw IOException("EPUB entry not found: $path")
                    epub.getInputStream(entry)
                }
                ReaderPage(i).apply {
                    stream = streamFn
                    status = Page.State.READY
                }
            }

    override suspend fun loadPage(page: ReaderPage) {
        check(!isRecycled)
    }
}
