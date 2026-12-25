package app.akaread.data.readinglist

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.Locale
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory

data class MetronStoryArc(
    val name: String,
    val number: Int? = null,
    val id: String? = null,
)

data class MetronExternalId(
    val source: String,
    val value: String,
    val primary: Boolean = false,
)

data class MetronInfo(
    val seriesName: String? = null,
    val number: String? = null,
    val volume: Int? = null,
    val publisher: String? = null,
    val arcs: List<MetronStoryArc> = emptyList(),
    val ids: List<MetronExternalId> = emptyList(),
) {
    fun idFor(vararg sourceAliases: String): String? {
        val normalizedAliases = sourceAliases.map { it.lowercase(Locale.ROOT) }.toSet()
        return ids
            .firstOrNull { it.source.lowercase(Locale.ROOT) in normalizedAliases }
            ?.value
    }

    val mangaDexId: String?
        get() = idFor("mangadex", "md")

    val aniListId: String?
        get() = idFor("anilist", "al")

    val myAnimeListId: String?
        get() = idFor("myanimelist", "mal")

    val comicVineId: String?
        get() = idFor("comicvine", "comic vine", "cv")

    val metronId: String?
        get() = idFor("metron")

    fun toIdMap(): Map<String, String> =
        ids.associate { it.source.lowercase(Locale.ROOT) to it.value }
}

object MetronInfoParser {
    const val METRON_INFO_FILE = "MetronInfo.xml"

    private val documentBuilderFactory: DocumentBuilderFactory by lazy {
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
    }

    private val threadLocalBuilder: ThreadLocal<DocumentBuilder> =
        ThreadLocal.withInitial { documentBuilderFactory.newDocumentBuilder() }

    fun parse(xml: String): MetronInfo? =
        parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))

    fun parse(input: InputStream): MetronInfo? {
        val root =
            try {
                threadLocalBuilder.get().parse(input).documentElement
            } catch (_: Exception) {
                return null
            } ?: return null

        val rootName = root.localName ?: root.tagName
        if (!rootName.equals("MetronInfo", ignoreCase = true)) return null

        val seriesElement = root.firstChildElement("Series")
        val seriesName = seriesElement?.firstChildText("Name") ?: root.firstChildText("Series")
        val volume = seriesElement?.firstChildText("Volume")?.toIntOrNull()
        val number = root.firstChildText("Number")
        val publisher =
            root.firstChildElement("Publisher")?.firstChildText("Name")
                ?: root.firstChildText("Publisher")

        val ids = mutableListOf<MetronExternalId>()
        val idsContainer = root.firstChildElement("IDS")
        idsContainer?.childElements("ID")?.forEach { idElem ->
            val source = idElem.getAttribute("source").trim()
            val value = idElem.textContent?.trim().orEmpty()
            val primary = idElem.getAttribute("primary").equals("true", ignoreCase = true)
            if (source.isNotEmpty() && value.isNotEmpty()) {
                ids += MetronExternalId(source = source, value = value, primary = primary)
            }
        }

        val arcs = mutableListOf<MetronStoryArc>()
        val arcsContainer = root.firstChildElement("Arcs")
        arcsContainer?.childElements("Arc")?.forEach { arcElem ->
            val arcName = arcElem.firstChildText("Name") ?: arcElem.textContent?.trim()
            if (!arcName.isNullOrBlank()) {
                val arcNumber = arcElem.firstChildText("Number")?.toIntOrNull()
                val arcId = arcElem.getAttribute("id").trim().ifEmpty { null }
                arcs += MetronStoryArc(name = arcName, number = arcNumber, id = arcId)
            }
        }

        return MetronInfo(
            seriesName = seriesName,
            number = number,
            volume = volume,
            publisher = publisher,
            arcs = arcs,
            ids = ids,
        )
    }

    private fun Element.firstChildElement(localTag: String): Element? {
        val children = childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            val name = elem.localName ?: elem.tagName.substringAfter(':')
            if (name.equals(localTag, ignoreCase = true)) return elem
        }
        return null
    }

    private fun Element.childElements(localTag: String): List<Element> {
        val result = mutableListOf<Element>()
        val children = childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            val name = elem.localName ?: elem.tagName.substringAfter(':')
            if (name.equals(localTag, ignoreCase = true)) result += elem
        }
        return result
    }

    private fun Element.firstChildText(localTag: String): String? =
        firstChildElement(localTag)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
}
