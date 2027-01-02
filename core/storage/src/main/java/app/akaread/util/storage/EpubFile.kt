package app.akaread.util.storage

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

enum class EpubRenditionLayout {
    PRE_PAGINATED,
    REFLOWABLE,
}

enum class EpubPageProgression {
    LTR,
    RTL,
    DEFAULT,
}

enum class EpubRenditionSpread {
    NONE,
    LANDSCAPE,
    PORTRAIT,
    BOTH,
    AUTO,
}

data class EpubFixedLayoutMetadata(
    val layout: EpubRenditionLayout = EpubRenditionLayout.REFLOWABLE,
    val pageProgression: EpubPageProgression = EpubPageProgression.DEFAULT,
    val spread: EpubRenditionSpread = EpubRenditionSpread.AUTO,
) {
    val isFixedLayout: Boolean
        get() = layout == EpubRenditionLayout.PRE_PAGINATED
}

/**
 * Wrapper over [ZipFile] to load files in epub format.
 */
class EpubFile(
    file: File,
) : Closeable {
    private val zip = ZipFile(file)
    private val entryIndex: Map<String, ZipEntry> by lazy {
        val map = HashMap<String, ZipEntry>(zip.size().coerceAtLeast(16) * 2)
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            map[entry.name] = entry
        }
        map
    }
    private val pathSeparator = getPathSeparator()

    override fun close() {
        zip.close()
    }

    fun getInputStream(entry: ZipEntry): InputStream = zip.getInputStream(entry)

    fun getEntry(name: String): ZipEntry? = zip.getEntry(name)

    fun fillMangaMetadata(manga: SManga) {
        val ref = getPackageHref()
        val doc = getPackageDocument(ref)

        val creator = doc.getElementsByTag("dc:creator").first()
        val description = doc.getElementsByTag("dc:description").first()

        manga.author = creator?.text()
        manga.description = description?.text()
    }

    fun fillChapterMetadata(chapter: SChapter) {
        val ref = getPackageHref()
        val doc = getPackageDocument(ref)

        val title = doc.getElementsByTag("dc:title").first()
        val publisher = doc.getElementsByTag("dc:publisher").first()
        val creator = doc.getElementsByTag("dc:creator").first()
        var date = doc.getElementsByTag("dc:date").first()
        if (date == null) {
            date = doc.select("meta[property=dcterms:modified]").first()
        }

        if (title != null) {
            chapter.name = title.text()
        }

        if (publisher != null) {
            chapter.scanlator = publisher.text()
        } else if (creator != null) {
            chapter.scanlator = creator.text()
        }

        if (date != null) {
            parseEpubDateMillis(date.text())?.let { chapter.date_upload = it }
        }
    }

    fun getFixedLayoutMetadata(): EpubFixedLayoutMetadata {
        val ref = getPackageHref()
        val doc = getPackageDocument(ref)
        return parseFixedLayoutMetadata(doc)
    }

    fun getImagesFromPages(): List<String> {
        val ref = getPackageHref()
        val doc = getPackageDocument(ref)
        val pages = getPagesFromDocument(doc)
        return getImagesFromPages(pages, ref)
    }

    private fun getPackageHref(): String {
        val meta = zip.getEntry(resolveZipPath("META-INF", "container.xml"))
        if (meta != null) {
            val metaDoc = zip.getInputStream(meta).use { Jsoup.parse(it, null, "") }
            val path = metaDoc.getElementsByTag("rootfile").first()?.attr("full-path")
            if (!path.isNullOrBlank()) {
                val resolved = resolveZipPath("", path)
                if (resolved.isEmpty()) {
                    throw IOException("EPUB package path escapes archive root: $path")
                }
                return resolved
            }
        }
        return resolveZipPath("OEBPS", "content.opf")
    }

    private fun getPackageDocument(ref: String): Document {
        val entry =
            zip.getEntry(ref)
                ?: throw IOException("EPUB package document not found: $ref")
        return zip.getInputStream(entry).use { Jsoup.parse(it, null, "", Parser.xmlParser()) }
    }

    private fun getPagesFromDocument(document: Document): List<String> {
        val manifestChildren = document.getElementsByTag("manifest").first()?.children().orEmpty()
        val pages = HashMap<String, String>(manifestChildren.size)
        for (node in manifestChildren) {
            if (node.tagName() == "item" && node.attr("media-type") == "application/xhtml+xml") {
                pages[node.attr("id")] = node.attr("href")
            }
        }

        val spineChildren = document.getElementsByTag("spine").first()?.children().orEmpty()
        val ordered = ArrayList<String>(spineChildren.size)
        for (node in spineChildren) {
            if (node.tagName() == "itemref") {
                pages[node.attr("idref")]?.let(ordered::add)
            }
        }
        return ordered
    }

    private fun getImagesFromPages(
        pages: List<String>,
        packageHref: String,
    ): List<String> {
        val result = ArrayList<String>(pages.size)
        val basePath = getParentDirectory(packageHref)
        val index = entryIndex
        pages.forEach { page ->
            val entryPath = resolveZipPath(basePath, page)
            if (entryPath.isEmpty()) return@forEach
            val entry = index[entryPath] ?: return@forEach
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            val rawHrefs = extractImageHrefsFast(bytes) ?: extractImageHrefsWithJsoup(bytes)
            val imageBasePath = getParentDirectory(entryPath)

            for (rawHref in rawHrefs) {
                if (rawHref.isEmpty() || isExternalOrDataUri(rawHref)) continue
                val resolved = resolveZipPath(imageBasePath, rawHref)
                if (resolved.isNotEmpty() && resolved in index) {
                    result.add(resolved)
                }
            }
        }

        return result
    }

    private fun getPathSeparator(): String {
        val meta = zip.getEntry("META-INF\\container.xml")
        return if (meta != null) {
            "\\"
        } else {
            "/"
        }
    }

    private fun resolveZipPath(
        basePath: String,
        relativePath: String,
    ): String =
        resolveZipPath(
            basePath = basePath,
            relativePath = relativePath,
            pathSeparator = pathSeparator,
            entryExists = { it in entryIndex },
        )

    private fun getParentDirectory(path: String): String {
        val separatorIndex = path.lastIndexOf(pathSeparator)
        return if (separatorIndex >= 0) {
            path.substring(0, separatorIndex)
        } else {
            ""
        }
    }

    companion object {
        private val COMPACT_OFFSET_DATE_TIME: DateTimeFormatter =
            DateTimeFormatterBuilder()
                .append(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                .appendPattern("Z")
                .toFormatter(Locale.ROOT)
        private val ENCODING_OR_CHARSET_REGEX =
            Regex("""(?:encoding|charset)\s*=\s*["']?([A-Za-z0-9._-]+)""", RegexOption.IGNORE_CASE)
        private val IMAGE_TAG_REGEX =
            Regex(
                """<(img|image)(?=[\s/>])((?:[^>"']|"[^"]*"|'[^']*')*)>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            )
        private val ATTR_REGEX =
            Regex("""(?:^|\s)([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""")
        private val UNSAFE_RAW_TAG_REGEX =
            Regex("""<(?:script|noscript|template|textarea|xmp)(?=[\s/>])""", RegexOption.IGNORE_CASE)
        private val UTF8_ENCODING_NAMES = setOf("utf-8", "utf8", "us-ascii", "ascii")

        internal fun parseEpubDateMillis(raw: String): Long? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            return try {
                OffsetDateTime.parse(trimmed).toInstant().toEpochMilli()
            } catch (_: DateTimeParseException) {
                try {
                    OffsetDateTime.parse(trimmed, COMPACT_OFFSET_DATE_TIME).toInstant().toEpochMilli()
                } catch (_: DateTimeParseException) {
                    null
                }
            }
        }

        internal fun extractImageHrefsFast(bytes: ByteArray): List<String>? {
            if (bytes.isEmpty()) return emptyList()
            if (bytes.size >= 2 &&
                (
                    (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                        (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())
                )
            ) {
                return null
            }
            var hasNonAscii = false
            for (b in bytes) {
                if (b == 0.toByte()) return null
                if ((b.toInt() and 0x80) != 0) hasNonAscii = true
            }

            val offset =
                if (bytes.size >= 3 &&
                    bytes[0] == 0xEF.toByte() &&
                    bytes[1] == 0xBB.toByte() &&
                    bytes[2] == 0xBF.toByte()
                ) {
                    3
                } else {
                    0
                }
            val text =
                if (!hasNonAscii) {
                    String(bytes, offset, bytes.size - offset, Charsets.ISO_8859_1)
                } else {
                    try {
                        Charsets.UTF_8
                            .newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset))
                            .toString()
                    } catch (_: CharacterCodingException) {
                        return null
                    }
                }

            val headerWindow = if (text.length > 512) text.substring(0, 512) else text
            if (headerWindow.contains("encoding", ignoreCase = true) || headerWindow.contains("charset", ignoreCase = true)) {
                for (encMatch in ENCODING_OR_CHARSET_REGEX.findAll(headerWindow)) {
                    if (encMatch.groupValues[1].lowercase(Locale.ROOT) !in UTF8_ENCODING_NAMES) {
                        return null
                    }
                }
            }
            if ('&' in text || text.contains("<!--") || text.contains("<![CDATA[", ignoreCase = true)) {
                return null
            }
            if (UNSAFE_RAW_TAG_REGEX.containsMatchIn(text)) {
                return null
            }
            if (!text.contains("<img", ignoreCase = true) && !text.contains("<image", ignoreCase = true)) {
                return emptyList()
            }

            val hrefs = ArrayList<String>(2)
            for (tagMatch in IMAGE_TAG_REGEX.findAll(text)) {
                val rawAttrs = tagMatch.groupValues[2]
                if ('<' in rawAttrs) return null
                val isImg = tagMatch.groupValues[1].equals("img", ignoreCase = true)
                var src: String? = null
                var xlinkHref: String? = null
                var href: String? = null
                for (attrMatch in ATTR_REGEX.findAll(rawAttrs)) {
                    val attrName = attrMatch.groupValues[1]
                    val attrVal =
                        when {
                            attrMatch.groups[2] != null -> attrMatch.groupValues[2]
                            attrMatch.groups[3] != null -> attrMatch.groupValues[3]
                            else -> attrMatch.groupValues[4]
                        }
                    when {
                        isImg && src == null && attrName.equals("src", ignoreCase = true) -> src = attrVal
                        !isImg && xlinkHref == null && attrName.equals("xlink:href", ignoreCase = true) -> xlinkHref = attrVal
                        !isImg && href == null && attrName.equals("href", ignoreCase = true) -> href = attrVal
                    }
                }
                val chosen =
                    if (isImg) {
                        src
                    } else {
                        xlinkHref?.takeIf { it.isNotBlank() } ?: href
                    }?.trim()
                if (!chosen.isNullOrEmpty()) {
                    hrefs.add(chosen)
                }
            }
            return hrefs
        }

        internal fun extractImageHrefsWithJsoup(bytes: ByteArray): List<String> {
            val document = ByteArrayInputStream(bytes).use { Jsoup.parse(it, null, "") }
            val hrefs = ArrayList<String>(2)
            document.allElements.forEach { element ->
                val rawHref =
                    when (element.tagName()) {
                        "img" -> element.attr("src")
                        "image" -> element.attr("xlink:href").ifBlank { element.attr("href") }
                        else -> null
                    }?.trim()
                if (!rawHref.isNullOrEmpty()) {
                    hrefs.add(rawHref)
                }
            }
            return hrefs
        }

        internal fun parseFixedLayoutMetadata(document: Document): EpubFixedLayoutMetadata {
            val layoutRaw =
                document
                    .select("meta[property=rendition:layout]")
                    .firstOrNull()
                    ?.text()
                    ?.trim()
                    ?.lowercase(Locale.ROOT)
            val legacyFixedLayout =
                document
                    .select("meta[name=fixed-layout]")
                    .firstOrNull()
                    ?.attr("content")
                    ?.trim()
                    ?.equals("true", ignoreCase = true) == true

            val layout =
                when {
                    layoutRaw == "pre-paginated" -> EpubRenditionLayout.PRE_PAGINATED
                    layoutRaw == "reflowable" -> EpubRenditionLayout.REFLOWABLE
                    legacyFixedLayout -> EpubRenditionLayout.PRE_PAGINATED
                    else -> EpubRenditionLayout.REFLOWABLE
                }

            val progressionRaw =
                document
                    .select("spine")
                    .firstOrNull()
                    ?.attr("page-progression-direction")
                    ?.trim()
                    ?.lowercase(Locale.ROOT)
            val pageProgression =
                when (progressionRaw) {
                    "rtl" -> EpubPageProgression.RTL
                    "ltr" -> EpubPageProgression.LTR
                    else -> EpubPageProgression.DEFAULT
                }

            val spreadRaw =
                document
                    .select("meta[property=rendition:spread]")
                    .firstOrNull()
                    ?.text()
                    ?.trim()
                    ?.lowercase(Locale.ROOT)
            val spread =
                when (spreadRaw) {
                    "none" -> EpubRenditionSpread.NONE
                    "landscape" -> EpubRenditionSpread.LANDSCAPE
                    "portrait" -> EpubRenditionSpread.PORTRAIT
                    "both" -> EpubRenditionSpread.BOTH
                    else -> EpubRenditionSpread.AUTO
                }

            return EpubFixedLayoutMetadata(
                layout = layout,
                pageProgression = pageProgression,
                spread = spread,
            )
        }

        internal fun isExternalOrDataUri(href: String): Boolean {
            val lower = href.trim().lowercase(Locale.ROOT)
            return lower.startsWith("http://") ||
                lower.startsWith("https://") ||
                lower.startsWith("data:")
        }

        internal fun resolveZipPath(
            basePath: String,
            relativePath: String,
            pathSeparator: String = "/",
            entryExists: ((String) -> Boolean)? = null,
        ): String {
            val cleanedRelative = relativePath.substringBefore('#').substringBefore('?')
            if ('\u0000' in cleanedRelative || '\u0000' in basePath) return ""

            val normalized = normalizeConfinedZipPath(basePath, cleanedRelative, pathSeparator)
            if (normalized != null && (entryExists == null || entryExists(normalized))) {
                val decodedCheck = decodePercentEncoded(cleanedRelative)
                if (decodedCheck == cleanedRelative || normalizeConfinedZipPath(basePath, decodedCheck, pathSeparator) != null) {
                    return normalized
                }
                return ""
            }

            val decodedRelative = decodePercentEncoded(cleanedRelative)
            if ('\u0000' in decodedRelative) return ""
            if (decodedRelative != cleanedRelative) {
                val decodedNormalized = normalizeConfinedZipPath(basePath, decodedRelative, pathSeparator)
                    ?: return ""
                if (entryExists == null || entryExists(decodedNormalized)) {
                    return decodedNormalized
                }
                return normalized ?: decodedNormalized
            }

            if (normalized == null) return ""
            val decodedFull = decodePercentEncoded(normalized)
            if (decodedFull != normalized && '\u0000' !in decodedFull && entryExists != null && entryExists(decodedFull)) {
                return normalizeConfinedZipPath("", decodedFull, pathSeparator).orEmpty()
            }
            return normalized
        }

        internal fun normalizeConfinedZipPath(
            basePath: String,
            relativePath: String,
            pathSeparator: String = "/",
        ): String? {
            if ('\u0000' in basePath || '\u0000' in relativePath) return null
            val relUnified = relativePath.replace('\\', '/')
            val baseUnified = basePath.replace('\\', '/')
            if (relUnified.length >= 2 && relUnified[0].isLetter() && relUnified[1] == ':') {
                return null
            }
            val combined =
                if (relUnified.startsWith('/')) {
                    relUnified
                } else if (baseUnified.isEmpty()) {
                    relUnified
                } else {
                    "$baseUnified/$relUnified"
                }

            val segments = ArrayList<String>()
            for (segment in combined.split('/')) {
                when (segment) {
                    "", "." -> continue
                    ".." -> {
                        if (segments.isEmpty()) return null
                        segments.removeAt(segments.lastIndex)
                    }
                    else -> segments.add(segment)
                }
            }
            return segments.joinToString(pathSeparator)
        }

        internal fun decodePercentEncoded(input: String): String {
            if ('%' !in input) return input
            val bytes = ByteArrayOutputStream(input.length)
            var i = 0
            while (i < input.length) {
                val ch = input[i]
                if (ch == '%' && i + 2 < input.length) {
                    val hi = Character.digit(input[i + 1], 16)
                    val lo = Character.digit(input[i + 2], 16)
                    if (hi >= 0 && lo >= 0) {
                        bytes.write((hi shl 4) or lo)
                        i += 3
                        continue
                    }
                }
                if (Character.isHighSurrogate(ch) && i + 1 < input.length && Character.isLowSurrogate(input[i + 1])) {
                    bytes.write(String(charArrayOf(ch, input[i + 1])).toByteArray(Charsets.UTF_8))
                    i += 2
                } else {
                    bytes.write(ch.toString().toByteArray(Charsets.UTF_8))
                    i++
                }
            }
            return bytes.toString(Charsets.UTF_8.name())
        }
    }
}
