package eu.kanade.tachiyomi.ui.reader.loader

import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import eu.kanade.tachiyomi.util.storage.archive.ArchiveFormat
import eu.kanade.tachiyomi.util.storage.archive.ArchiveReader
import eu.kanade.tachiyomi.util.system.ImageUtil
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
