package app.akaread.data.export

import java.io.BufferedOutputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class EreaderExportPreset(
    val id: String,
    val displayName: String,
    val targetWidth: Int,
    val targetHeight: Int,
    val isKindleTarget: Boolean,
    val grayscaleDefault: Boolean,
) {
    ORIGINAL("ORIGINAL", "Original (No Resize)", 0, 0, false, false),
    KINDLE_SCRIBE("KINDLE_SCRIBE", "Kindle Scribe (1860×2480)", 1860, 2480, true, true),
    KINDLE_PAPERWHITE("KINDLE_PAPERWHITE", "Kindle Paperwhite (1264×1680)", 1264, 1680, true, true),
    KOBO_SAGE("KOBO_SAGE", "Kobo Sage (1440×1920)", 1440, 1920, false, true),
    KOBO_LIBRA("KOBO_LIBRA", "Kobo Libra (1264×1680)", 1264, 1680, false, false),
    KOBO_ELIPSA("KOBO_ELIPSA", "Kobo Elipsa 2E (1404×1872)", 1404, 1872, false, true),
    ;

    companion object {
        fun fromId(id: String?): EreaderExportPreset = entries.firstOrNull { it.id == id } ?: ORIGINAL
    }
}

data class EpubExportMetadata(
    val title: String,
    val author: String? = null,
    val description: String? = null,
    val language: String = "en",
    val identifier: String = "urn:uuid:${UUID.randomUUID()}",
    val rightToLeft: Boolean = true,
    val spreadMode: String = "landscape",
    val preset: EreaderExportPreset = EreaderExportPreset.ORIGINAL,
    val modifiedInstant: Instant = Instant.now(),
)

data class ExportedPageImage(
    val bytes: ByteArray,
    val extension: String,
    val width: Int,
    val height: Int,
) {
    val mimeType: String
        get() =
            when (extension.lowercase(Locale.ROOT)) {
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                else -> "image/jpeg"
            }
}

data class EpubChapterInput(
    val title: String,
    val pageCount: Int,
    val openPage: (index: Int) -> ExportedPageImage,
)

data class EpubFxlWriteResult(
    val chapterCount: Int,
    val pageCount: Int,
)

class EpubFxlWriter {
    fun write(
        output: OutputStream,
        metadata: EpubExportMetadata,
        chapters: List<EpubChapterInput>,
        coverImage: ExportedPageImage? = null,
    ): EpubFxlWriteResult {
        val manifestItems = mutableListOf<ManifestItem>()
        val spineItems = mutableListOf<SpineItem>()
        val tocEntries = mutableListOf<TocEntry>()

        val defaultWidth = metadata.preset.targetWidth.takeIf { it > 0 } ?: DEFAULT_VIEWPORT_WIDTH
        val defaultHeight = metadata.preset.targetHeight.takeIf { it > 0 } ?: DEFAULT_VIEWPORT_HEIGHT
        val direction = if (metadata.rightToLeft) "rtl" else "ltr"

        var totalPages = 0
        var writtenChapters = 0

        ZipOutputStream(BufferedOutputStream(output)).use { zipOut ->
            // EPUB 3.3 OCF requires mimetype as the first entry, STORED uncompressed with no extra field.
            writeStoredEntry(zipOut, "mimetype", EPUB_MIMETYPE_BYTES)
            writeDeflatedEntry(zipOut, "META-INF/container.xml", CONTAINER_XML.toByteArray(Charsets.UTF_8))
            writeDeflatedEntry(zipOut, "OEBPS/style.css", PAGE_STYLE_CSS.toByteArray(Charsets.UTF_8))

            manifestItems += ManifestItem("css", "style.css", "text/css")
            manifestItems += ManifestItem("nav", "nav.xhtml", "application/xhtml+xml", properties = "nav")

            if (coverImage != null) {
                val coverExt = normalizeExtension(coverImage.extension)
                val coverImgHref = "images/cover.$coverExt"
                val coverXhtmlHref = "xhtml/cover.xhtml"
                val cw = coverImage.width.takeIf { it > 0 } ?: defaultWidth
                val ch = coverImage.height.takeIf { it > 0 } ?: defaultHeight
                writeStoredEntry(zipOut, "OEBPS/$coverImgHref", coverImage.bytes)
                writeDeflatedEntry(
                    zipOut,
                    "OEBPS/$coverXhtmlHref",
                    buildPageXhtml(
                        title = metadata.title,
                        imageRelativePath = "../$coverImgHref",
                        width = cw,
                        height = ch,
                    ).toByteArray(Charsets.UTF_8),
                )
                manifestItems += ManifestItem("cover-image", coverImgHref, coverImage.mimeType, properties = "cover-image")
                manifestItems += ManifestItem("cover-page", coverXhtmlHref, "application/xhtml+xml")
                spineItems += SpineItem("cover-page", properties = "page-spread-center")
            }

            var spreadSlot = 0
            chapters.forEachIndexed { chIdx, chapter ->
                if (chapter.pageCount <= 0) return@forEachIndexed
                writtenChapters++
                val chapterCode = String.format(Locale.US, "%04d", chIdx + 1)
                var chapterFirstXhtml: String? = null

                for (pageIdx in 0 until chapter.pageCount) {
                    val page = chapter.openPage(pageIdx)
                    totalPages++
                    val pageCode = String.format(Locale.US, "%04d", pageIdx + 1)
                    val ext = normalizeExtension(page.extension)
                    val imgId = "img_${chapterCode}_$pageCode"
                    val xhtmlId = "p_${chapterCode}_$pageCode"
                    val imgHref = "images/c${chapterCode}_p$pageCode.$ext"
                    val xhtmlHref = "xhtml/c${chapterCode}_p$pageCode.xhtml"
                    if (chapterFirstXhtml == null) {
                        chapterFirstXhtml = xhtmlHref
                    }

                    val pw = page.width.takeIf { it > 0 } ?: defaultWidth
                    val ph = page.height.takeIf { it > 0 } ?: defaultHeight
                    writeStoredEntry(zipOut, "OEBPS/$imgHref", page.bytes)
                    writeDeflatedEntry(
                        zipOut,
                        "OEBPS/$xhtmlHref",
                        buildPageXhtml(
                            title = chapter.title,
                            imageRelativePath = "../$imgHref",
                            width = pw,
                            height = ph,
                        ).toByteArray(Charsets.UTF_8),
                    )
                    manifestItems += ManifestItem(imgId, imgHref, page.mimeType)
                    manifestItems += ManifestItem(xhtmlId, xhtmlHref, "application/xhtml+xml")

                    val spreadProp =
                        if (pw > ph) {
                            spreadSlot = 0
                            "page-spread-center"
                        } else {
                            val prop =
                                if (metadata.rightToLeft) {
                                    if (spreadSlot % 2 == 0) "page-spread-right" else "page-spread-left"
                                } else {
                                    if (spreadSlot % 2 == 0) "page-spread-left" else "page-spread-right"
                                }
                            spreadSlot++
                            prop
                        }
                    spineItems += SpineItem(xhtmlId, properties = spreadProp)
                }

                chapterFirstXhtml?.let { href ->
                    tocEntries += TocEntry(title = chapter.title, href = href)
                }
            }

            val navXml = buildNavXhtml(metadata.title, tocEntries)
            writeDeflatedEntry(zipOut, "OEBPS/nav.xhtml", navXml.toByteArray(Charsets.UTF_8))

            val opfXml =
                buildContentOpf(
                    metadata = metadata,
                    direction = direction,
                    viewportWidth = defaultWidth,
                    viewportHeight = defaultHeight,
                    manifestItems = manifestItems,
                    spineItems = spineItems,
                )
            writeDeflatedEntry(zipOut, "OEBPS/content.opf", opfXml.toByteArray(Charsets.UTF_8))
        }

        return EpubFxlWriteResult(chapterCount = writtenChapters, pageCount = totalPages)
    }

    private data class ManifestItem(
        val id: String,
        val href: String,
        val mediaType: String,
        val properties: String? = null,
    )

    private data class SpineItem(
        val idref: String,
        val properties: String? = null,
    )

    private data class TocEntry(
        val title: String,
        val href: String,
    )

    private fun writeStoredEntry(
        zipOut: ZipOutputStream,
        name: String,
        bytes: ByteArray,
    ) {
        val crc = CRC32().apply { update(bytes) }.value
        val entry =
            ZipEntry(name).apply {
                method = ZipEntry.STORED
                size = bytes.size.toLong()
                compressedSize = bytes.size.toLong()
                this.crc = crc
            }
        zipOut.putNextEntry(entry)
        zipOut.write(bytes)
        zipOut.closeEntry()
    }

    private fun writeDeflatedEntry(
        zipOut: ZipOutputStream,
        name: String,
        bytes: ByteArray,
    ) {
        val entry = ZipEntry(name).apply { method = ZipEntry.DEFLATED }
        zipOut.putNextEntry(entry)
        zipOut.write(bytes)
        zipOut.closeEntry()
    }

    private fun buildPageXhtml(
        title: String,
        imageRelativePath: String,
        width: Int,
        height: Int,
    ): String =
        buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<!DOCTYPE html>\n")
            append("<html xmlns=\"http://www.w3.org/1999/xhtml\">\n")
            append("<head>\n")
            append("  <title>${escapeXml(title)}</title>\n")
            append("  <meta name=\"viewport\" content=\"width=$width, height=$height\"/>\n")
            append("  <link rel=\"stylesheet\" type=\"text/css\" href=\"../style.css\"/>\n")
            append("</head>\n")
            append("<body>\n")
            append("  <div><img src=\"${escapeXml(imageRelativePath)}\" alt=\"\"/></div>\n")
            append("</body>\n")
            append("</html>\n")
        }

    private fun buildNavXhtml(
        bookTitle: String,
        tocEntries: List<TocEntry>,
    ): String =
        buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<!DOCTYPE html>\n")
            append("<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\">\n")
            append("<head>\n")
            append("  <title>${escapeXml(bookTitle)}</title>\n")
            append("</head>\n")
            append("<body>\n")
            append("  <nav epub:type=\"toc\" id=\"toc\">\n")
            append("    <h1>${escapeXml(bookTitle)}</h1>\n")
            append("    <ol>\n")
            tocEntries.forEach { entry ->
                append("      <li><a href=\"${escapeXml(entry.href)}\">${escapeXml(entry.title)}</a></li>\n")
            }
            append("    </ol>\n")
            append("  </nav>\n")
            append("</body>\n")
            append("</html>\n")
        }

    private fun buildContentOpf(
        metadata: EpubExportMetadata,
        direction: String,
        viewportWidth: Int,
        viewportHeight: Int,
        manifestItems: List<ManifestItem>,
        spineItems: List<SpineItem>,
    ): String {
        val modified = MODIFIED_FORMATTER.format(metadata.modifiedInstant.atOffset(ZoneOffset.UTC))
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append(
                "<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"pub-id\" " +
                    "prefix=\"rendition: http://www.idpf.org/vocab/rendition/#\">\n",
            )
            append("  <metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">\n")
            append("    <dc:identifier id=\"pub-id\">${escapeXml(metadata.identifier)}</dc:identifier>\n")
            append("    <dc:title>${escapeXml(metadata.title)}</dc:title>\n")
            append("    <dc:language>${escapeXml(metadata.language.ifBlank { "en" })}</dc:language>\n")
            metadata.author?.takeIf { it.isNotBlank() }?.let {
                append("    <dc:creator>${escapeXml(it)}</dc:creator>\n")
            }
            metadata.description?.takeIf { it.isNotBlank() }?.let {
                append("    <dc:description>${escapeXml(it)}</dc:description>\n")
            }
            append("    <meta property=\"dcterms:modified\">$modified</meta>\n")
            append("    <meta property=\"rendition:layout\">pre-paginated</meta>\n")
            append("    <meta property=\"rendition:orientation\">auto</meta>\n")
            append("    <meta property=\"rendition:spread\">${escapeXml(metadata.spreadMode)}</meta>\n")
            if (metadata.preset.isKindleTarget) {
                append("    <meta name=\"fixed-layout\" content=\"true\"/>\n")
                append("    <meta name=\"original-resolution\" content=\"${viewportWidth}x$viewportHeight\"/>\n")
                append("    <meta name=\"book-type\" content=\"comic\"/>\n")
                append("    <meta name=\"RegionMagnification\" content=\"false\"/>\n")
                val writingMode = if (metadata.rightToLeft) "horizontal-rl" else "horizontal-lr"
                append("    <meta name=\"primary-writing-mode\" content=\"$writingMode\"/>\n")
            }
            append("  </metadata>\n")
            append("  <manifest>\n")
            manifestItems.forEach { item ->
                val propAttr = item.properties?.let { " properties=\"${escapeXml(it)}\"" }.orEmpty()
                append(
                    "    <item id=\"${escapeXml(item.id)}\" href=\"${escapeXml(item.href)}\" " +
                        "media-type=\"${escapeXml(item.mediaType)}\"$propAttr/>\n",
                )
            }
            append("  </manifest>\n")
            append("  <spine page-progression-direction=\"$direction\">\n")
            spineItems.forEach { item ->
                val propAttr = item.properties?.let { " properties=\"${escapeXml(it)}\"" }.orEmpty()
                append("    <itemref idref=\"${escapeXml(item.idref)}\"$propAttr/>\n")
            }
            append("  </spine>\n")
            append("</package>\n")
        }
    }

    private fun normalizeExtension(ext: String): String =
        when (ext.lowercase(Locale.ROOT).removePrefix(".")) {
            "png" -> "png"
            "webp" -> "webp"
            "gif" -> "gif"
            else -> "jpg"
        }

    companion object {
        private val EPUB_MIMETYPE_BYTES = "application/epub+zip".toByteArray(Charsets.US_ASCII)
        private const val DEFAULT_VIEWPORT_WIDTH = 1200
        private const val DEFAULT_VIEWPORT_HEIGHT = 1800
        private val MODIFIED_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'")

        private const val CONTAINER_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">\n" +
                "  <rootfiles>\n" +
                "    <rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/>\n" +
                "  </rootfiles>\n" +
                "</container>\n"

        private const val PAGE_STYLE_CSS =
            "@page { margin: 0; padding: 0; }\n" +
                "html, body { margin: 0; padding: 0; width: 100%; height: 100%; overflow: hidden; }\n" +
                "div { width: 100%; height: 100%; display: flex; align-items: center; justify-content: center; }\n" +
                "img { max-width: 100%; max-height: 100%; object-fit: contain; display: block; }\n"

        internal fun escapeXml(input: String): String =
            buildString(input.length) {
                for (ch in input) {
                    when (ch) {
                        '&' -> append("&amp;")
                        '<' -> append("&lt;")
                        '>' -> append("&gt;")
                        '"' -> append("&quot;")
                        '\'' -> append("&apos;")
                        else -> append(ch)
                    }
                }
            }
    }
}
