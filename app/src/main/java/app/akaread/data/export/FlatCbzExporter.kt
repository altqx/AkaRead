package app.akaread.data.export

import app.akaread.data.metadata.COMIC_INFO_FILE
import java.io.BufferedOutputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class FlatCbzPageInput(
    val extension: String,
    val readBytes: () -> ByteArray,
)

data class FlatCbzChapterInput(
    val name: String,
    val pages: List<FlatCbzPageInput>,
)

data class FlatCbzExportResult(
    val chapterCount: Int,
    val pageCount: Int,
    val totalBytes: Long,
)

class FlatCbzExporter {
    fun export(
        output: OutputStream,
        chapters: List<FlatCbzChapterInput>,
        coverImage: FlatCbzPageInput? = null,
        comicInfoXml: String? = null,
    ): FlatCbzExportResult {
        val chapterDigits = chapters.size.toString().length.coerceAtLeast(4)
        var writtenChapters = 0
        var writtenPages = 0
        var totalBytes = 0L

        ZipOutputStream(BufferedOutputStream(output)).use { zipOut ->
            zipOut.setMethod(ZipEntry.STORED)

            if (coverImage != null) {
                val coverBytes = coverImage.readBytes()
                if (coverBytes.isNotEmpty()) {
                    val coverExt = sanitizeExtension(coverImage.extension)
                    val coverName = "${"0".repeat(chapterDigits)}_0000_cover.$coverExt"
                    writeStoredEntry(zipOut, coverName, coverBytes)
                    totalBytes += coverBytes.size
                }
            }

            chapters.forEachIndexed { chIdx, chapter ->
                if (chapter.pages.isEmpty()) return@forEachIndexed
                writtenChapters++
                val pageDigits = chapter.pages.size.toString().length.coerceAtLeast(4)
                val chapterCode = String.format(Locale.US, "%0${chapterDigits}d", chIdx + 1)

                chapter.pages.forEachIndexed { pageIdx, page ->
                    val bytes = page.readBytes()
                    if (bytes.isEmpty()) return@forEachIndexed
                    val pageCode = String.format(Locale.US, "%0${pageDigits}d", pageIdx + 1)
                    val ext = sanitizeExtension(page.extension)
                    val entryName = "${chapterCode}_$pageCode.$ext"
                    writeStoredEntry(zipOut, entryName, bytes)
                    writtenPages++
                    totalBytes += bytes.size
                }
            }

            if (!comicInfoXml.isNullOrBlank()) {
                val xmlBytes = comicInfoXml.toByteArray(Charsets.UTF_8)
                writeStoredEntry(zipOut, COMIC_INFO_FILE, xmlBytes)
                totalBytes += xmlBytes.size
            }
        }

        return FlatCbzExportResult(
            chapterCount = writtenChapters,
            pageCount = writtenPages,
            totalBytes = totalBytes,
        )
    }

    private fun writeStoredEntry(
        zipOut: ZipOutputStream,
        entryName: String,
        bytes: ByteArray,
    ) {
        require(!entryName.contains('/') && !entryName.contains('\\') && !entryName.contains("..")) {
            "Flat CBZ entries must remain at archive root: $entryName"
        }
        val crc = CRC32().apply { update(bytes) }.value
        val entry =
            ZipEntry(entryName).apply {
                method = ZipEntry.STORED
                size = bytes.size.toLong()
                compressedSize = bytes.size.toLong()
                this.crc = crc
            }
        zipOut.putNextEntry(entry)
        zipOut.write(bytes)
        zipOut.closeEntry()
    }

    private fun sanitizeExtension(raw: String): String {
        val clean = raw.lowercase(Locale.ROOT).removePrefix(".").filter { it.isLetterOrDigit() }
        return if (clean in ALLOWED_IMAGE_EXTENSIONS) clean else "jpg"
    }

    private companion object {
        val ALLOWED_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "avif", "heif", "heic", "jxl")
    }
}
