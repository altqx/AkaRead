package app.akaread.data.readinglist

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.Locale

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

    fun parse(xml: String): MetronInfo? =
        parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))

    fun parse(input: InputStream): MetronInfo? {
        val root =
            try {
                parseSecureXmlDocument(input).documentElement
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
}
