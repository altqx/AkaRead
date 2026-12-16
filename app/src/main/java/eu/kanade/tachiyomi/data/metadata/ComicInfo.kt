package eu.kanade.tachiyomi.data.metadata

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.InputStream
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import javax.xml.parsers.DocumentBuilderFactory

const val COMIC_INFO_FILE = "ComicInfo.xml"

/**
 * The ComicInfo.xml metadata written next to downloaded pages
 * (https://anansi-project.github.io/docs/comicinfo/schemas/v2.0).
 *
 * Element names, including the Tachiyomi/Mihon extensions in the `ty`/`mh` namespaces, match what
 * Mihon writes so files move freely between the two apps and other ComicInfo readers.
 */
data class ComicInfo(
    val title: String? = null,
    val series: String? = null,
    val number: String? = null,
    val summary: String? = null,
    val year: Int? = null,
    val month: Int? = null,
    val day: Int? = null,
    val writer: String? = null,
    val penciller: String? = null,
    val translator: String? = null,
    val genre: String? = null,
    val web: String? = null,
    val publishingStatus: String? = null,
    val categories: String? = null,
    val source: String? = null,
) {
    /** Serializes this to a UTF-8 XML document. Elements whose value is null are left out. */
    fun toXml(): String =
        buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<ComicInfo xmlns:xsd=\"")
                .append(XSD_NS)
                .append("\" xmlns:xsi=\"")
                .append(XSI_NS)
                .append("\">\n")
            // Standard elements in schema sequence order
            element("Title", title)
            element("Series", series)
            element("Number", number)
            element("Summary", summary)
            element("Year", year?.toString())
            element("Month", month?.toString())
            element("Day", day?.toString())
            element("Writer", writer)
            element("Penciller", penciller)
            element("Translator", translator)
            element("Genre", genre)
            element("Web", web)
            // The spec has no fields for these, so they go in Tachiyomi's/Mihon's own namespaces
            element("PublishingStatusTachiyomi", publishingStatus, prefix = "ty")
            element("Categories", categories, prefix = "ty")
            element("SourceMihon", source, prefix = "mh")
            append("</ComicInfo>\n")
        }

    private fun StringBuilder.element(
        name: String,
        value: String?,
        prefix: String? = null,
    ) {
        value ?: return
        val tag = if (prefix != null) "$prefix:$name" else name
        append("  <").append(tag)
        // Mihon binds both prefixes to the XSD namespace; kept for compatibility with its reader
        if (prefix != null) {
            append(" xmlns:")
                .append(prefix)
                .append("=\"")
                .append(XSD_NS)
                .append('"')
        }
        append('>')
        appendEscaped(value)
        append("</").append(tag).append(">\n")
    }

    companion object {
        private const val XSD_NS = "http://www.w3.org/2001/XMLSchema"
        private const val XSI_NS = "http://www.w3.org/2001/XMLSchema-instance"

        /**
         * Reads a ComicInfo.xml document, or returns null if it isn't one. Unknown elements are
         * ignored and empty ones are treated as missing.
         */
        fun parse(input: InputStream): ComicInfo? {
            val root =
                try {
                    val factory =
                        DocumentBuilderFactory.newInstance().apply {
                            isNamespaceAware = true
                            isExpandEntityReferences = false
                            // Not every platform parser knows this feature; Android's never fetches
                            // external entities anyway
                            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                        }
                    factory.newDocumentBuilder().parse(input).documentElement
                } catch (e: Exception) {
                    return null
                } ?: return null
            if ((root.localName ?: root.tagName) != "ComicInfo") return null

            val values = mutableMapOf<String, String>()
            val children = root.childNodes
            for (i in 0 until children.length) {
                val node = children.item(i)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                node as Element
                val name = node.localName ?: node.tagName.substringAfter(':')
                val text = node.textContent?.trim()
                if (!text.isNullOrEmpty()) values.putIfAbsent(name, text)
            }
            return ComicInfo(
                title = values["Title"],
                series = values["Series"],
                number = values["Number"],
                summary = values["Summary"],
                year = values["Year"]?.toIntOrNull(),
                month = values["Month"]?.toIntOrNull(),
                day = values["Day"]?.toIntOrNull(),
                writer = values["Writer"],
                penciller = values["Penciller"],
                translator = values["Translator"],
                genre = values["Genre"],
                web = values["Web"],
                publishingStatus = values["PublishingStatusTachiyomi"],
                categories = values["Categories"],
                source = values["SourceMihon"],
            )
        }
    }
}

/**
 * Builds the ComicInfo for a downloaded [chapter] of [manga].
 *
 * @param urls web links for the chapter (trackers, the chapter page); blanks and repeats are dropped.
 * @param categories the library categories the manga is in, if any.
 */
fun getComicInfo(
    manga: SManga,
    chapter: SChapter,
    urls: List<String>,
    categories: List<String>?,
    sourceName: String?,
    zone: ZoneId = ZoneId.systemDefault(),
): ComicInfo {
    val date = chapter.date_upload.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
    return ComicInfo(
        title = chapter.name.trim().ifEmpty { null },
        series = manga.title,
        number = chapter.chapter_number.takeIf { it >= 0f }?.let(::formatChapterNumber),
        summary = manga.description.nullIfBlank(),
        year = date?.year,
        month = date?.monthValue,
        day = date?.dayOfMonth,
        writer = manga.author.nullIfBlank(),
        penciller = manga.artist.nullIfBlank(),
        // J2K joins multiple scanlators with " & "; ComicInfo lists are comma separated
        translator =
            chapter.scanlator
                ?.split(SCANLATOR_SEPARATOR)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.distinct()
                ?.joinToString(", ")
                .nullIfBlank(),
        genre =
            manga.genre
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.joinToString(", ")
                .nullIfBlank(),
        web =
            urls
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(" ")
                .nullIfBlank(),
        publishingStatus = ComicInfoPublishingStatus.toComicInfoValue(manga.status),
        categories =
            categories
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.joinToString(", ")
                .nullIfBlank(),
        source = sourceName.nullIfBlank(),
    )
}

/** Copies the series metadata of [comicInfo] onto this manga, keeping current values it lacks. */
fun SManga.copyFromComicInfo(comicInfo: ComicInfo) {
    comicInfo.series?.let { title = it }
    comicInfo.writer?.let { author = it }
    comicInfo.penciller?.let { artist = it }
    comicInfo.summary?.let { description = it }
    listOfNotNull(comicInfo.genre, comicInfo.categories)
        .flatMap { it.split(',') }
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .takeIf { it.isNotEmpty() }
        ?.let { genre = it.joinToString(", ") }
    comicInfo.publishingStatus?.let { status = ComicInfoPublishingStatus.toSMangaValue(it) }
}

enum class ComicInfoPublishingStatus(
    val comicInfoValue: String,
    val sMangaModelValue: Int,
) {
    ONGOING("Ongoing", SManga.ONGOING),
    COMPLETED("Completed", SManga.COMPLETED),
    LICENSED("Licensed", SManga.LICENSED),
    PUBLISHING_FINISHED("Publishing finished", SManga.PUBLISHING_FINISHED),
    CANCELLED("Cancelled", SManga.CANCELLED),
    ON_HIATUS("On hiatus", SManga.ON_HIATUS),
    UNKNOWN("Unknown", SManga.UNKNOWN),
    ;

    companion object {
        fun toComicInfoValue(value: Int): String =
            entries.firstOrNull { it.sMangaModelValue == value }?.comicInfoValue ?: UNKNOWN.comicInfoValue

        fun toSMangaValue(value: String?): Int =
            entries.firstOrNull { it.comicInfoValue.equals(value?.trim(), ignoreCase = true) }?.sMangaModelValue
                ?: UNKNOWN.sMangaModelValue
    }
}

private const val SCANLATOR_SEPARATOR = " & "

private fun String?.nullIfBlank(): String? = this?.takeIf { it.isNotBlank() }

/** 12.0 -> "12", 12.5 -> "12.5", never scientific notation. */
private fun formatChapterNumber(number: Float): String = BigDecimal(number.toString()).stripTrailingZeros().toPlainString()

/**
 * Appends [text] as XML character data: markup characters are escaped, and characters XML 1.0
 * can't represent at all (most control characters, lone surrogates, U+FFFE/U+FFFF) are dropped so
 * one bad description can't make the whole file unreadable.
 */
internal fun StringBuilder.appendEscaped(text: String) {
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c == '&' -> append("&amp;")
            c == '<' -> append("&lt;")
            c == '>' -> append("&gt;")
            c == '"' -> append("&quot;")
            c == '\'' -> append("&apos;")
            // Kept as a reference so parsers don't normalize it away
            c == '\r' -> append("&#13;")
            c == '\t' || c == '\n' -> append(c)
            c < ' ' || c == '\uFFFE' || c == '\uFFFF' -> Unit
            c.isHighSurrogate() -> {
                if (i + 1 < text.length && text[i + 1].isLowSurrogate()) {
                    append(c).append(text[i + 1])
                    i++
                }
            }
            c.isLowSurrogate() -> Unit
            else -> append(c)
        }
        i++
    }
}
