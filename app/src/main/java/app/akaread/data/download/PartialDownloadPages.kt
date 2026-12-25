package app.akaread.data.download

import app.akaread.data.metadata.COMIC_INFO_FILE
import app.akaread.source.LocalSource
import app.akaread.ui.reader.audio.ReaderAudioManifest
import app.akaread.util.storage.DiskUtil
import java.util.Locale

data class PartialPageFile<T>(
    val pageIndex: Int,
    val splitOrder: Int,
    val name: String,
    val ref: T,
)

object PartialDownloadPages {
    private val PAGE_FILE_REGEX = Regex("""^(\d{3,})(?:__(\d{3}))?\.([A-Za-z0-9]+)$""")
    private val TEMP_PAGE_REGEX = Regex("""^(\d{3,})\.tmp$""", RegexOption.IGNORE_CASE)

    fun <T> scanCompletedPages(
        entries: Iterable<Pair<String, T>>,
        isFile: (T) -> Boolean = { true },
    ): Map<Int, List<PartialPageFile<T>>> {
        val inFlightIndices = HashSet<Int>()
        val candidates = mutableListOf<PartialPageFile<T>>()

        for ((rawName, ref) in entries) {
            if (!isFile(ref)) continue
            if (rawName.isBlank() || isMetadataOrHidden(rawName)) continue

            val tempMatch = TEMP_PAGE_REGEX.matchEntire(rawName)
            if (tempMatch != null) {
                val number = tempMatch.groupValues[1].toIntOrNull()
                if (number != null && number > 0) {
                    inFlightIndices.add(number - 1)
                }
                continue
            }

            if (rawName.endsWith(".tmp", ignoreCase = true)) continue

            val match = PAGE_FILE_REGEX.matchEntire(rawName) ?: continue
            val ext = match.groupValues[3].lowercase(Locale.ROOT)
            if (ext !in LocalSource.SUPPORTED_IMAGE_EXTENSIONS) continue
            val pageNumber = match.groupValues[1].toIntOrNull() ?: continue
            if (pageNumber <= 0) continue
            val splitOrder = match.groupValues[2].toIntOrNull() ?: 0

            candidates.add(
                PartialPageFile(
                    pageIndex = pageNumber - 1,
                    splitOrder = splitOrder,
                    name = rawName,
                    ref = ref,
                ),
            )
        }

        if (candidates.isEmpty()) return emptyMap()
        return candidates
            .filter { it.pageIndex !in inFlightIndices }
            .groupBy { it.pageIndex }
            .mapValues { (_, list) ->
                list.sortedWith(compareBy<PartialPageFile<T>>({ it.splitOrder }, { it.name }))
            }.toSortedMap()
    }

    fun <T> flattenOrderedPages(
        entries: Iterable<Pair<String, T>>,
        isFile: (T) -> Boolean = { true },
    ): List<PartialPageFile<T>> = scanCompletedPages(entries, isFile).values.flatten()

    private fun isMetadataOrHidden(name: String): Boolean {
        if (name.startsWith('.')) return true
        return name.equals(COMIC_INFO_FILE, ignoreCase = true) ||
            name.equals(DiskUtil.NOMEDIA_FILE, ignoreCase = true) ||
            name.equals(ReaderAudioManifest.BGM_SIDECAR, ignoreCase = true) ||
            name.equals(ReaderAudioManifest.OST_SIDECAR, ignoreCase = true) ||
            name.equals(ReaderAudioManifest.SFX_SIDECAR, ignoreCase = true) ||
            name.equals(Downloader.OFFLINE_AUDIO_DIR_NAME, ignoreCase = true)
    }
}
