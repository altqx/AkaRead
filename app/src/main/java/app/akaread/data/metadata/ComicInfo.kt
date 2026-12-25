package app.akaread.data.metadata

import app.akaread.data.database.models.Manga
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.ui.reader.settings.ReadingModeType
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.XMLReader
import org.xml.sax.ext.DefaultHandler2
import java.io.InputStream
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.xml.parsers.SAXParserFactory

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
    val volume: String? = null,
    val summary: String? = null,
    val year: Int? = null,
    val month: Int? = null,
    val day: Int? = null,
    val writer: String? = null,
    val penciller: String? = null,
    val translator: String? = null,
    val genre: String? = null,
    val web: String? = null,
    val language: String? = null,
    val manga: String? = null,
    val ageRating: String? = null,
    val publishingStatus: String? = null,
    val categories: String? = null,
    val source: String? = null,
) {
    /** Returns the distinct translator/scanlator names represented by [translator]. */
    fun toScanlators(): List<String> = splitComicInfoTranslators(translator)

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
            element("Volume", volume)
            element("Summary", summary)
            element("Year", year?.toString())
            element("Month", month?.toString())
            element("Day", day?.toString())
            element("Writer", writer)
            element("Penciller", penciller)
            element("Translator", translator)
            element("Genre", genre)
            element("Web", web)
            element("LanguageISO", language)
            element("Manga", manga)
            element("AgeRating", ageRating)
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
        private const val LEXICAL_HANDLER_PROPERTY = "http://xml.org/sax/properties/lexical-handler"

        private val saxParserFactory: SAXParserFactory by lazy {
            SAXParserFactory.newInstance().apply {
                isNamespaceAware = true
                // Not every platform parser knows these features; Android's Expat never fetches external entities.
                setFeatureQuietly("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeatureQuietly("http://xml.org/sax/features/external-general-entities", false)
                setFeatureQuietly("http://xml.org/sax/features/external-parameter-entities", false)
                setFeatureQuietly("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            }
        }

        private fun SAXParserFactory.setFeatureQuietly(
            name: String,
            value: Boolean,
        ) {
            try {
                setFeature(name, value)
            } catch (_: Exception) {
            }
        }

        private class ParserHolder(
            val xmlReader: XMLReader,
            val handler: ComicInfoSaxHandler,
        )

        private val threadLocalParser: ThreadLocal<ParserHolder> =
            ThreadLocal.withInitial {
                val reader = saxParserFactory.newSAXParser().xmlReader
                val handler = ComicInfoSaxHandler()
                reader.contentHandler = handler
                reader.errorHandler = handler
                reader.entityResolver = handler
                try {
                    reader.setProperty(LEXICAL_HANDLER_PROPERTY, handler)
                } catch (_: Exception) {
                }
                ParserHolder(reader, handler)
            }

        /**
         * Reads a ComicInfo.xml document, or returns null if it isn't one. Unknown elements are
         * ignored and empty ones are treated as missing.
         */
        fun parse(input: InputStream): ComicInfo? {
            val holder =
                try {
                    threadLocalParser.get()
                } catch (_: Exception) {
                    return null
                }
            val handler = holder.handler
            handler.reset()
            return try {
                holder.xmlReader.parse(InputSource(input))
                if (!handler.rootMatched) null else handler.build()
            } catch (_: Exception) {
                null
            } finally {
                handler.reset()
            }
        }

        private object AbortParseException : SAXException("Aborted ComicInfo parse") {
            override fun fillInStackTrace(): Throwable = this
        }

        private class ComicInfoSaxHandler : DefaultHandler2() {
            var rootMatched = false
            private var depth = 0
            private var currentField: String? = null
            private val textBuffer = StringBuilder(128)

            private var title: String? = null
            private var series: String? = null
            private var number: String? = null
            private var volume: String? = null
            private var summary: String? = null
            private var year: String? = null
            private var month: String? = null
            private var day: String? = null
            private var writer: String? = null
            private var penciller: String? = null
            private var firstTranslator: String? = null
            private var extraTranslators: MutableList<String>? = null
            private var genre: String? = null
            private var web: String? = null
            private var language: String? = null
            private var manga: String? = null
            private var ageRating: String? = null
            private var publishingStatus: String? = null
            private var categories: String? = null
            private var source: String? = null

            fun reset() {
                rootMatched = false
                depth = 0
                currentField = null
                textBuffer.setLength(0)
                title = null
                series = null
                number = null
                volume = null
                summary = null
                year = null
                month = null
                day = null
                writer = null
                penciller = null
                firstTranslator = null
                extraTranslators = null
                genre = null
                web = null
                language = null
                manga = null
                ageRating = null
                publishingStatus = null
                categories = null
                source = null
            }

            override fun startDTD(
                name: String?,
                publicId: String?,
                systemId: String?,
            ) {
                throw AbortParseException
            }

            override fun resolveEntity(
                publicId: String?,
                systemId: String?,
            ): InputSource = throw AbortParseException

            override fun resolveEntity(
                name: String?,
                publicId: String?,
                baseURI: String?,
                systemId: String?,
            ): InputSource = throw AbortParseException

            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String?,
                attributes: Attributes?,
            ) {
                val name =
                    if (!localName.isNullOrEmpty()) {
                        localName
                    } else {
                        qName.orEmpty().substringAfter(':')
                    }
                if (depth == 0) {
                    if (name != "ComicInfo") throw AbortParseException
                    rootMatched = true
                } else if (depth == 1) {
                    if (isTrackedField(name)) {
                        currentField = name
                        textBuffer.setLength(0)
                    } else {
                        currentField = null
                    }
                }
                depth++
            }

            override fun characters(
                ch: CharArray,
                start: Int,
                length: Int,
            ) {
                if (currentField != null) {
                    textBuffer.append(ch, start, length)
                }
            }

            override fun endElement(
                uri: String?,
                localName: String?,
                qName: String?,
            ) {
                depth--
                if (depth == 1) {
                    val field = currentField
                    currentField = null
                    if (field != null && textBuffer.isNotEmpty()) {
                        var startIdx = 0
                        var endIdx = textBuffer.length
                        while (startIdx < endIdx && textBuffer[startIdx].isWhitespace()) startIdx++
                        while (endIdx > startIdx && textBuffer[endIdx - 1].isWhitespace()) endIdx--
                        if (endIdx > startIdx) {
                            assignField(field, textBuffer.substring(startIdx, endIdx))
                        }
                    }
                }
            }

            private fun isTrackedField(name: String): Boolean =
                when (name) {
                    "Title",
                    "Series",
                    "Number",
                    "Volume",
                    "Summary",
                    "Year",
                    "Month",
                    "Day",
                    "Writer",
                    "Penciller",
                    "Translator",
                    "Genre",
                    "Web",
                    "LanguageISO",
                    "Manga",
                    "AgeRating",
                    "PublishingStatusTachiyomi",
                    "Categories",
                    "SourceMihon",
                    -> true
                    else -> false
                }

            private fun assignField(
                field: String,
                value: String,
            ) {
                when (field) {
                    "Title" -> if (title == null) title = value
                    "Series" -> if (series == null) series = value
                    "Number" -> if (number == null) number = value
                    "Volume" -> if (volume == null) volume = value
                    "Summary" -> if (summary == null) summary = value
                    "Year" -> if (year == null) year = value
                    "Month" -> if (month == null) month = value
                    "Day" -> if (day == null) day = value
                    "Writer" -> if (writer == null) writer = value
                    "Penciller" -> if (penciller == null) penciller = value
                    "Translator" -> {
                        if (firstTranslator == null) {
                            firstTranslator = value
                        } else {
                            val list =
                                extraTranslators ?: mutableListOf(firstTranslator!!).also {
                                    extraTranslators = it
                                }
                            list.add(value)
                        }
                    }
                    "Genre" -> if (genre == null) genre = value
                    "Web" -> if (web == null) web = value
                    "LanguageISO" -> if (language == null) language = value
                    "Manga" -> if (manga == null) manga = value
                    "AgeRating" -> if (ageRating == null) ageRating = value
                    "PublishingStatusTachiyomi" -> if (publishingStatus == null) publishingStatus = value
                    "Categories" -> if (categories == null) categories = value
                    "SourceMihon" -> if (source == null) source = value
                }
            }

            fun build(): ComicInfo {
                val translator =
                    if (extraTranslators != null) {
                        extraTranslators!!
                            .flatMap { it.split(',') }
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .distinct()
                            .joinToString(", ")
                            .nullIfBlank()
                    } else {
                        firstTranslator
                    }
                return ComicInfo(
                    title = title,
                    series = series,
                    number = number,
                    volume = volume,
                    summary = summary,
                    year = year?.toIntOrNull(),
                    month = month?.toIntOrNull(),
                    day = day?.toIntOrNull(),
                    writer = writer,
                    penciller = penciller,
                    translator = translator,
                    genre = genre,
                    web = web,
                    language = language,
                    manga = manga,
                    ageRating = ageRating,
                    publishingStatus = publishingStatus,
                    categories = categories,
                    source = source,
                )
            }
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
    language: String? = null,
    volume: String? = null,
    readingModeType: Int? = (manga as? Manga)?.readingModeType,
    seriesType: Int? = null,
    ageRating: String? = null,
): ComicInfo {
    val date = chapter.date_upload.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
    val resolvedVolume = volume.nullIfBlank()?.trim() ?: parseVolumeNumber(chapter.name)
    return ComicInfo(
        title = chapter.name.trim().ifEmpty { null },
        series = manga.title,
        number = chapter.chapter_number.takeIf { it >= 0f }?.let(::formatChapterNumber),
        volume = resolvedVolume,
        summary = manga.description.nullIfBlank(),
        year = date?.year,
        month = date?.monthValue,
        day = date?.dayOfMonth,
        writer = manga.author.nullIfBlank(),
        penciller = manga.artist.nullIfBlank(),
        // J2K joins multiple scanlators with " & "; ComicInfo lists are comma separated
        translator = formatTranslator(chapter.scanlator),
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
        language = normalizeLanguage(language),
        manga =
            readingModeType?.let {
                ComicInfoManga.fromReadingModeAndSeriesType(it, seriesType)
            } ?: ComicInfoManga.fromReadingModeAndSeriesType(ReadingModeType.DEFAULT.flagValue, seriesType),
        ageRating = ageRating.nullIfBlank()?.trim(),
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
    if (this is Manga && viewer_flags == -1) {
        ComicInfoManga.toReadingModeType(comicInfo.manga)?.let { readingMode ->
            viewer_flags = 0
            readingModeType = readingMode
        }
    }
}

/** Copies the chapter metadata of [comicInfo] onto this chapter, keeping current values it lacks. */
fun SChapter.copyFromComicInfo(
    comicInfo: ComicInfo,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    comicInfo.title
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { name = it }
    comicInfo.number
        ?.trim()
        ?.toFloatOrNull()
        ?.takeIf { it >= 0f }
        ?.let { chapter_number = it }
    comicInfo.toScanlators().takeIf { it.isNotEmpty() }?.let {
        scanlator = it.joinToString(SCANLATOR_SEPARATOR)
    }
    val year = comicInfo.year?.takeIf { it > 0 } ?: return
    val month = comicInfo.month ?: 1
    val day = comicInfo.day ?: 1
    runCatching {
        LocalDate
            .of(year, month, day)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
    }.getOrNull()
        ?.let { date_upload = it }
}

enum class ComicInfoManga(
    val comicInfoValue: String,
) {
    UNKNOWN("Unknown"),
    NO("No"),
    YES("Yes"),
    YES_AND_RIGHT_TO_LEFT("YesAndRightToLeft"),
    ;

    companion object {
        fun fromReadingModeAndSeriesType(
            readingModeType: Int,
            seriesType: Int? = null,
        ): String? =
            when (ReadingModeType.fromPreference(readingModeType)) {
                ReadingModeType.RIGHT_TO_LEFT -> YES_AND_RIGHT_TO_LEFT.comicInfoValue
                ReadingModeType.WEBTOON,
                ReadingModeType.CONTINUOUS_VERTICAL,
                ReadingModeType.VERTICAL,
                -> YES.comicInfoValue
                ReadingModeType.LEFT_TO_RIGHT ->
                    if (seriesType == Manga.TYPE_COMIC) NO.comicInfoValue else YES.comicInfoValue
                ReadingModeType.DEFAULT ->
                    when (seriesType) {
                        Manga.TYPE_MANGA -> YES_AND_RIGHT_TO_LEFT.comicInfoValue
                        Manga.TYPE_MANHWA, Manga.TYPE_MANHUA, Manga.TYPE_WEBTOON -> YES.comicInfoValue
                        Manga.TYPE_COMIC -> NO.comicInfoValue
                        else -> null
                    }
            }

        fun toReadingModeType(value: String?): Int? {
            val trimmed = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return when (entries.firstOrNull { it.comicInfoValue.equals(trimmed, ignoreCase = true) }) {
                YES_AND_RIGHT_TO_LEFT -> ReadingModeType.RIGHT_TO_LEFT.flagValue
                NO -> ReadingModeType.LEFT_TO_RIGHT.flagValue
                else -> null
            }
        }
    }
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
    DROPPED("Dropped", SManga.DROPPED),
    UPCOMING("Upcoming", SManga.UPCOMING),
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
private val VOLUME_REGEX = Regex("""(?<![a-zA-Z0-9])(?:vol|volume)\.?\s*(\d+(?:\.\d+)?)(?![0-9.])""", RegexOption.IGNORE_CASE)

private fun String?.nullIfBlank(): String? = this?.takeIf { it.isNotBlank() }

private fun normalizeLanguage(language: String?): String? =
    language
        ?.trim()
        ?.takeIf {
            it.isNotEmpty() &&
                !it.equals("other", ignoreCase = true) &&
                !it.equals("all", ignoreCase = true) &&
                !it.equals("und", ignoreCase = true)
        }

internal fun parseVolumeNumber(chapterName: String): String? =
    VOLUME_REGEX
        .find(chapterName)
        ?.groupValues
        ?.getOrNull(1)
        ?.let { BigDecimal(it).stripTrailingZeros().toPlainString() }

private fun formatTranslator(scanlator: String?): String? =
    scanlator
        ?.split(SCANLATOR_SEPARATOR)
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.distinct()
        ?.joinToString(", ")
        .nullIfBlank()

internal fun splitComicInfoTranslators(raw: String?): List<String> {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
    val delimiter = if (value.contains(',')) "," else SCANLATOR_SEPARATOR
    return value
        .split(delimiter)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
}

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
