package app.akaread.util.storage.archive

import java.util.Locale

private const val COMIC_INFO_FILE = "ComicInfo.xml"

object ArchiveFormat {
    val SUPPORTED_ARCHIVE_EXTENSIONS = setOf("zip", "cbz", "rar", "cbr", "7z", "cb7", "tar", "cbt")
    const val EPUB_EXTENSION = "epub"
    const val PDF_EXTENSION = "pdf"

    fun extensionOf(fileName: String): String {
        val baseName = fileName.substringAfterLast('/').substringAfterLast('\\')
        val lastDot = baseName.lastIndexOf('.')
        if (lastDot <= 0 || lastDot == baseName.lastIndex) return ""
        return baseName.substring(lastDot + 1).lowercase(Locale.ROOT)
    }

    fun isSupportedArchiveExtension(extension: String?): Boolean = extension?.lowercase(Locale.ROOT) in SUPPORTED_ARCHIVE_EXTENSIONS

    fun isSupportedArchiveFile(fileName: String): Boolean = isSupportedArchiveExtension(extensionOf(fileName))

    fun isEpubExtension(extension: String?): Boolean = extension?.equals(EPUB_EXTENSION, ignoreCase = true) == true

    fun isPdfExtension(extension: String?): Boolean = extension?.equals(PDF_EXTENSION, ignoreCase = true) == true

    fun isSupportedLocalChapterExtension(extension: String?): Boolean =
        isSupportedArchiveExtension(extension) || isEpubExtension(extension) || isPdfExtension(extension)

    fun isHiddenEntry(path: String): Boolean = path.split('/', '\\').any { it.startsWith('.') }

    fun isComicInfoEntry(entry: ArchiveEntry): Boolean {
        if (!entry.isFile || isHiddenEntry(entry.name)) return false
        val baseName = entry.name.substringAfterLast('/').substringAfterLast('\\')
        return baseName.equals(COMIC_INFO_FILE, ignoreCase = true)
    }

    fun findComicInfoEntry(entries: Sequence<ArchiveEntry>): ArchiveEntry? = entries.firstOrNull(::isComicInfoEntry)
}
