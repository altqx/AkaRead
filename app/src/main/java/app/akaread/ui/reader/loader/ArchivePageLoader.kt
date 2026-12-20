package app.akaread.ui.reader.loader

import eu.kanade.tachiyomi.source.model.Page
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.util.lang.compareToCaseInsensitiveNaturalOrder
import app.akaread.util.storage.archive.ArchiveFormat
import app.akaread.util.storage.archive.ArchiveReader
import app.akaread.util.system.ImageUtil
import java.io.IOException

internal class ArchivePageLoader(
    private val reader: ArchiveReader,
) : PageLoader() {
    override suspend fun getPages(): List<ReaderPage> =
        reader.useEntries { entries ->
            entries
                .filter { it.isFile && !ArchiveFormat.isHiddenEntry(it.name) && ImageUtil.isImage(it.name) { openEntry(it.name) } }
                .sortedWith { f1, f2 -> f1.name.compareToCaseInsensitiveNaturalOrder(f2.name) }
                .mapIndexed { i, entry ->
                    ReaderPage(i).apply {
                        stream = { openEntry(entry.name) }
                        status = Page.State.READY
                    }
                }.toList()
        }

    private fun openEntry(name: String) = reader.getInputStream(name) ?: throw IOException("Archive entry not found: $name")

    override suspend fun loadPage(page: ReaderPage) {
        check(!isRecycled)
    }

    override fun recycle() {
        super.recycle()
        reader.close()
    }
}
