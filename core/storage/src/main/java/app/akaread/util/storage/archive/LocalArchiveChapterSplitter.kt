package app.akaread.util.storage.archive

import java.util.Locale

data class ArchiveChapterFolder(
    val normalizedPath: String,
    val displayName: String,
)

sealed class LocalArchiveSplitResult {
    data object SingleChapter : LocalArchiveSplitResult()

    data class SplitChapters(
        val folders: List<ArchiveChapterFolder>,
    ) : LocalArchiveSplitResult()
}

object LocalArchiveChapterSplitter {
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "avif", "heif", "heic", "jxl")

    fun normalizeEntryPath(rawPath: String): String? {
        if (rawPath.isBlank() || '\u0000' in rawPath) return null
        val unified = rawPath.replace('\\', '/')
        if (unified.length >= 2 && unified[0].isLetter() && unified[1] == ':') return null
        val trimmed = unified.trimStart('/').trimEnd('/')
        if (trimmed.isEmpty()) return null
        val segments = trimmed.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        return segments.joinToString("/")
    }

    fun isSafeFolderPath(folderPath: String): Boolean = normalizeEntryPath(folderPath) != null

    fun analyze(
        entries: Sequence<ArchiveEntry>,
        naturalComparator: Comparator<String> = Comparator(String::compareTo),
    ): LocalArchiveSplitResult {
        val imageDirs = LinkedHashSet<String>()
        for (entry in entries) {
            if (!entry.isFile || ArchiveFormat.isHiddenEntry(entry.name)) continue
            val normalized = normalizeEntryPath(entry.name) ?: continue
            if (isIgnoredSystemPath(normalized)) continue
            val ext = ArchiveFormat.extensionOf(normalized)
            if (ext !in IMAGE_EXTENSIONS) continue
            val parentDir = normalized.substringBeforeLast('/', "")
            imageDirs.add(parentDir)
        }

        if (imageDirs.size < 2) return LocalArchiveSplitResult.SingleChapter
        if ("" in imageDirs) return LocalArchiveSplitResult.SingleChapter

        val dirList = imageDirs.toList()
        for (i in dirList.indices) {
            val prefix = "${dirList[i]}/"
            for (j in dirList.indices) {
                if (i != j && dirList[j].startsWith(prefix)) {
                    return LocalArchiveSplitResult.SingleChapter
                }
            }
        }

        val commonPrefixSegments = findCommonDirectoryPrefix(dirList)
        val sortedDirs = dirList.sortedWith(naturalComparator)
        val folders =
            sortedDirs.map { path ->
                val display =
                    if (commonPrefixSegments.isNotEmpty()) {
                        val segments = path.split('/')
                        segments.drop(commonPrefixSegments.size).joinToString(" / ").ifBlank {
                            segments.last()
                        }
                    } else {
                        path.replace('/', ' ').trim().ifBlank { path }
                    }
                ArchiveChapterFolder(
                    normalizedPath = path,
                    displayName = display,
                )
            }
        return LocalArchiveSplitResult.SplitChapters(folders)
    }

    fun matchesFolderDirectChild(
        entryName: String,
        folderPrefix: String,
    ): Boolean {
        val normalizedEntry = normalizeEntryPath(entryName) ?: return false
        val normalizedFolder = normalizeEntryPath(folderPrefix) ?: return false
        val prefix = "$normalizedFolder/"
        if (!normalizedEntry.startsWith(prefix)) return false
        val remainder = normalizedEntry.substring(prefix.length)
        return remainder.isNotEmpty() && '/' !in remainder
    }

    private fun isIgnoredSystemPath(normalizedPath: String): Boolean {
        val firstSegment = normalizedPath.substringBefore('/').lowercase(Locale.ROOT)
        return firstSegment == "__macosx"
    }

    private fun findCommonDirectoryPrefix(paths: List<String>): List<String> {
        if (paths.isEmpty()) return emptyList()
        val splitPaths = paths.map { it.split('/') }
        val minLen = splitPaths.minOf { it.size }
        val prefix = mutableListOf<String>()
        for (idx in 0 until minLen - 1) {
            val candidate = splitPaths[0][idx]
            if (splitPaths.all { it[idx] == candidate }) {
                prefix.add(candidate)
            } else {
                break
            }
        }
        return prefix
    }
}
