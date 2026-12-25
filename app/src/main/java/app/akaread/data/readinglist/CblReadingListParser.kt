package app.akaread.data.readinglist

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.UUID
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory

@Serializable
enum class CblIssueType {
    CORE,
    TIE_IN,
    PRELUDE,
    EPILOGUE,
    ANNUAL,
    ONE_SHOT,
    UNKNOWN,
    ;

    val isCore: Boolean
        get() = this == CORE

    fun toWireValue(): String =
        when (this) {
            CORE -> "core"
            TIE_IN -> "tie-in"
            PRELUDE -> "prelude"
            EPILOGUE -> "epilogue"
            ANNUAL -> "annual"
            ONE_SHOT -> "one-shot"
            UNKNOWN -> "unknown"
        }

    companion object {
        fun parse(raw: String?): CblIssueType {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return when (normalized) {
                "", "core", "main", "essential", "required" -> CORE
                "tie-in", "tiein", "tie_in", "crossover", "side", "side-story", "optional" -> TIE_IN
                "prelude", "prologue" -> PRELUDE
                "epilogue" -> EPILOGUE
                "annual" -> ANNUAL
                "one-shot", "oneshot", "one_shot", "special" -> ONE_SHOT
                else -> UNKNOWN
            }
        }
    }
}

@Serializable
data class CblEntry(
    val series: String,
    val number: String,
    val volume: String? = null,
    val year: Int? = null,
    val issueType: CblIssueType = CblIssueType.CORE,
    val databaseIds: Map<String, String> = emptyMap(),
    val notes: String? = null,
    val linkedMangaId: Long? = null,
    val linkedChapterId: Long? = null,
) {
    val isGhost: Boolean
        get() = linkedMangaId == null || linkedChapterId == null

    val parsedNumber: Float?
        get() = number.trim().removePrefix("#").toFloatOrNull()
}

@Serializable
data class CblReadingList(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val summary: String? = null,
    val publisher: String? = null,
    val startYear: Int? = null,
    val endYear: Int? = null,
    val sourceUrl: String? = null,
    val entries: List<CblEntry> = emptyList(),
) {
    fun filteredEntries(coreOnly: Boolean): List<CblEntry> =
        if (coreOnly) entries.filter { it.issueType.isCore } else entries

    val ghostCount: Int
        get() = entries.count { it.isGhost }
}

enum class CblExportFormat {
    CBL_XML,
    JSON_CBL_V1,
}

object CblReadingListParser {
    private val defaultJson =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
            prettyPrint = true
        }

    fun parse(
        raw: String,
        formatHint: String? = null,
        json: Json = defaultJson,
    ): CblReadingList {
        val trimmed = raw.trim()
        val lowerHint = formatHint?.lowercase(Locale.ROOT).orEmpty()
        return when {
            lowerHint.endsWith(".json") || lowerHint.contains("json") || trimmed.startsWith("{") ->
                parseJsonCbl(trimmed, json)
            else ->
                parseXml(trimmed)
        }
    }

    private val documentBuilderFactory: DocumentBuilderFactory by lazy {
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
    }

    private val threadLocalBuilder: ThreadLocal<DocumentBuilder> =
        ThreadLocal.withInitial { documentBuilderFactory.newDocumentBuilder() }

    fun parseXml(xml: String): CblReadingList {
        val doc = threadLocalBuilder.get().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        val root = doc.documentElement
        require(root.tagName.equals("ReadingList", ignoreCase = true)) {
            "Expected <ReadingList> root element, found <${root.tagName}>"
        }

        val name = root.firstChildText("Name").orEmpty().ifBlank { "Untitled Reading List" }
        val summary = root.firstChildText("Summary") ?: root.firstChildText("Description")
        val publisher = root.firstChildText("Publisher")
        val startYear = root.firstChildText("StartYear")?.toIntOrNull()
        val endYear = root.firstChildText("EndYear")?.toIntOrNull()
        val sourceUrl = root.firstChildText("SourceUrl") ?: root.firstChildText("Url")

        val entries = mutableListOf<CblEntry>()
        val booksContainer = root.firstChildElement("Books")
        val bookElements = booksContainer?.childElements("Book") ?: root.childElements("Book")
        for (book in bookElements) {
            val series = book.getAttribute("Series").trim()
            val number = book.getAttribute("Number").trim()
            if (series.isEmpty() && number.isEmpty()) continue

            val volume = book.getAttribute("Volume").trim().ifEmpty { null }
            val year = book.getAttribute("Year").trim().toIntOrNull()
            val issueTypeRaw =
                book.getAttribute("IssueType").ifBlank {
                    book.firstChildText("IssueType").orEmpty()
                }
            val notes = book.firstChildText("Notes")

            val dbIds = linkedMapOf<String, String>()
            for (dbElem in book.childElements("Database")) {
                val dbName = dbElem.getAttribute("Name").trim().lowercase(Locale.ROOT)
                val seriesId = dbElem.getAttribute("Series").trim()
                val issueId = dbElem.getAttribute("Issue").trim()
                if (dbName.isNotEmpty()) {
                    if (seriesId.isNotEmpty()) dbIds["$dbName:series"] = seriesId
                    if (issueId.isNotEmpty()) dbIds["$dbName:issue"] = issueId
                    if (seriesId.isEmpty() && issueId.isEmpty()) {
                        val textId = dbElem.textContent?.trim().orEmpty()
                        if (textId.isNotEmpty()) dbIds[dbName] = textId
                    }
                }
            }

            entries +=
                CblEntry(
                    series = series,
                    number = number,
                    volume = volume,
                    year = year,
                    issueType = CblIssueType.parse(issueTypeRaw),
                    databaseIds = dbIds,
                    notes = notes,
                )
        }

        return CblReadingList(
            name = name,
            summary = summary,
            publisher = publisher,
            startYear = startYear,
            endYear = endYear,
            sourceUrl = sourceUrl,
            entries = entries,
        )
    }

    fun exportXml(list: CblReadingList): String =
        buildString {
            append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
            append("<ReadingList xmlns:xsd=\"http://www.w3.org/2001/XMLSchema\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">\n")
            append("  <Name>").append(escapeXml(list.name)).append("</Name>\n")
            list.summary?.takeIf { it.isNotBlank() }?.let {
                append("  <Summary>").append(escapeXml(it)).append("</Summary>\n")
            }
            list.publisher?.takeIf { it.isNotBlank() }?.let {
                append("  <Publisher>").append(escapeXml(it)).append("</Publisher>\n")
            }
            list.startYear?.let {
                append("  <StartYear>").append(it).append("</StartYear>\n")
            }
            list.endYear?.let {
                append("  <EndYear>").append(it).append("</EndYear>\n")
            }
            list.sourceUrl?.takeIf { it.isNotBlank() }?.let {
                append("  <SourceUrl>").append(escapeXml(it)).append("</SourceUrl>\n")
            }
            append("  <Books>\n")
            for (entry in list.entries) {
                append("    <Book Series=\"").append(escapeXml(entry.series)).append('"')
                append(" Number=\"").append(escapeXml(entry.number)).append('"')
                entry.volume?.let { append(" Volume=\"").append(escapeXml(it)).append('"') }
                entry.year?.let { append(" Year=\"").append(it).append('"') }
                if (entry.issueType != CblIssueType.CORE) {
                    append(" IssueType=\"").append(escapeXml(entry.issueType.toWireValue())).append('"')
                }
                val hasChildren = entry.databaseIds.isNotEmpty() || !entry.notes.isNullOrBlank()
                if (!hasChildren) {
                    append(" />\n")
                } else {
                    append(">\n")
                    val groupedDbIds = linkedMapOf<String, Pair<String?, String?>>()
                    val plainDbIds = linkedMapOf<String, String>()
                    for ((key, value) in entry.databaseIds) {
                        when {
                            key.endsWith(":series") -> {
                                val db = key.removeSuffix(":series")
                                val existing = groupedDbIds[db]
                                groupedDbIds[db] = value to existing?.second
                            }
                            key.endsWith(":issue") -> {
                                val db = key.removeSuffix(":issue")
                                val existing = groupedDbIds[db]
                                groupedDbIds[db] = existing?.first to value
                            }
                            else -> plainDbIds[key] = value
                        }
                    }
                    for ((db, pair) in groupedDbIds) {
                        append("      <Database Name=\"").append(escapeXml(db)).append('"')
                        pair.first?.let { append(" Series=\"").append(escapeXml(it)).append('"') }
                        pair.second?.let { append(" Issue=\"").append(escapeXml(it)).append('"') }
                        append(" />\n")
                    }
                    for ((db, value) in plainDbIds) {
                        append("      <Database Name=\"").append(escapeXml(db)).append("\">")
                        append(escapeXml(value)).append("</Database>\n")
                    }
                    entry.notes?.takeIf { it.isNotBlank() }?.let {
                        append("      <Notes>").append(escapeXml(it)).append("</Notes>\n")
                    }
                    append("    </Book>\n")
                }
            }
            append("  </Books>\n")
            append("</ReadingList>\n")
        }

    fun parseJsonCbl(
        raw: String,
        json: Json = defaultJson,
    ): CblReadingList {
        val doc = json.decodeFromString<JsonCblDocument>(raw)
        val details = doc.listDetails
        val name = details?.name ?: doc.name ?: "Untitled Reading List"
        val summary = details?.description ?: details?.summary ?: doc.summary
        val publisher = details?.publisher ?: doc.publisher
        val startYear = details?.startYear ?: doc.startYear
        val endYear = details?.endYear ?: doc.endYear
        val sourceUrl = details?.sourceUrl ?: doc.fileDetails?.source

        val entries =
            doc.issueList.map { issue ->
                val dbIds = linkedMapOf<String, String>()
                issue.id?.forEach { (k, v) -> if (v.isNotBlank()) dbIds[k.lowercase(Locale.ROOT)] = v }
                issue.ids?.forEach { (k, v) -> if (v.isNotBlank()) dbIds[k.lowercase(Locale.ROOT)] = v }
                CblEntry(
                    series = issue.series,
                    number = issue.number,
                    volume = issue.volume,
                    year = issue.year,
                    issueType = CblIssueType.parse(issue.issueType),
                    databaseIds = dbIds,
                    notes = issue.notes,
                )
            }

        return CblReadingList(
            id = details?.uuid?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
            name = name,
            summary = summary,
            publisher = publisher,
            startYear = startYear,
            endYear = endYear,
            sourceUrl = sourceUrl,
            entries = entries,
        )
    }

    fun exportJsonCbl(
        list: CblReadingList,
        json: Json = defaultJson,
    ): String {
        val doc =
            JsonCblDocument(
                fileDetails =
                    JsonCblFileDetails(
                        version = "1.0",
                        source = list.sourceUrl,
                    ),
                listDetails =
                    JsonCblListDetails(
                        uuid = list.id,
                        name = list.name,
                        description = list.summary,
                        publisher = list.publisher,
                        startYear = list.startYear,
                        endYear = list.endYear,
                        sourceUrl = list.sourceUrl,
                    ),
                issueList =
                    list.entries.map { entry ->
                        JsonCblIssue(
                            series = entry.series,
                            number = entry.number,
                            volume = entry.volume,
                            year = entry.year,
                            issueType = entry.issueType.toWireValue(),
                            ids = entry.databaseIds.takeIf { it.isNotEmpty() },
                            notes = entry.notes,
                        )
                    },
            )
        return json.encodeToString(doc)
    }

    private fun Element.firstChildElement(tagName: String): Element? {
        val children = childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE && (node as Element).tagName.equals(tagName, ignoreCase = true)) {
                return node
            }
        }
        return null
    }

    private fun Element.childElements(tagName: String): List<Element> {
        val result = mutableListOf<Element>()
        val children = childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE && (node as Element).tagName.equals(tagName, ignoreCase = true)) {
                result += node
            }
        }
        return result
    }

    private fun Element.firstChildText(tagName: String): String? =
        firstChildElement(tagName)?.textContent?.trim()?.takeIf { it.isNotEmpty() }

    private fun escapeXml(value: String): String =
        buildString(value.length) {
            for (ch in value) {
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

    @Serializable
    private data class JsonCblDocument(
        val fileDetails: JsonCblFileDetails? = null,
        val listDetails: JsonCblListDetails? = null,
        val name: String? = null,
        val summary: String? = null,
        val publisher: String? = null,
        val startYear: Int? = null,
        val endYear: Int? = null,
        @SerialName("issueList")
        val issueList: List<JsonCblIssue> = emptyList(),
    )

    @Serializable
    private data class JsonCblFileDetails(
        val version: String = "1.0",
        val source: String? = null,
    )

    @Serializable
    private data class JsonCblListDetails(
        val uuid: String? = null,
        val name: String? = null,
        val description: String? = null,
        val summary: String? = null,
        val publisher: String? = null,
        val startYear: Int? = null,
        val endYear: Int? = null,
        val sourceUrl: String? = null,
    )

    @Serializable
    private data class JsonCblIssue(
        val series: String,
        val number: String,
        val volume: String? = null,
        val year: Int? = null,
        val issueType: String? = null,
        val id: Map<String, String>? = null,
        val ids: Map<String, String>? = null,
        val notes: String? = null,
    )
}
