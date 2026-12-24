package app.akaread.source.selfhosted

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class OpdsPseStreamSpec(
    val hrefTemplate: String,
    val pageCount: Int,
    val lastRead: Int? = null,
)

class OpdsBuiltInSource(
    config: SelfHostedServerConfig,
    customClient: OkHttpClient? = null,
    json: Json = DEFAULT_JSON,
) : BaseSelfHostedHttpSource(config, customClient, json) {
    override fun popularMangaRequest(page: Int): Request =
        GET(baseUrl, headers)

    override fun popularMangaParse(response: Response): MangasPage =
        parseFeed(response.body.string(), config, json)

    override fun latestUpdatesRequest(page: Int): Request =
        GET(baseUrl, headers)

    override fun latestUpdatesParse(response: Response): MangasPage =
        parseFeed(response.body.string(), config, json)

    override fun searchMangaRequest(
        page: Int,
        query: String,
        filters: FilterList,
    ): Request {
        val url =
            baseUrl
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("search", query)
                .build()
        return GET(url, headers)
    }

    override fun searchMangaParse(response: Response): MangasPage =
        parseFeed(response.body.string(), config, json)

    override fun mangaDetailsRequest(manga: SManga): Request {
        val target = remapUrl(manga.url)
        return GET(target, headersForUrl(target))
    }

    override fun mangaDetailsParse(response: Response): SManga {
        val page = parseFeed(response.body.string(), config, json)
        return page.mangas.firstOrNull() ?: SManga.create()
    }

    override fun chapterListRequest(manga: SManga): Request {
        val target = remapUrl(manga.url)
        return GET(target, headersForUrl(target))
    }

    override fun chapterListParse(response: Response): List<SChapter> =
        parseChaptersFromFeed(response.body.string(), config, json)

    override fun pageListRequest(chapter: SChapter): Request {
        val target = remapUrl(chapter.url)
        return GET(target, headersForUrl(target))
    }

    override fun pageListParse(response: Response): List<Page> {
        val body = response.body.string()
        val pseSpec = parseOpdsPseFromAtom(body)
        if (pseSpec != null) {
            return expandOpdsPsePages(pseSpec, config)
        }
        return parseOpds20ReadingOrderPages(body, config, json)
    }

    override fun imageUrlParse(response: Response): String = ""

    companion object {
        const val REL_OPDS_PSE_STREAM = "http://vaemendis.net/opds-pse/stream"
        private const val REL_THUMBNAIL = "http://opds-spec.org/image/thumbnail"
        private const val REL_IMAGE = "http://opds-spec.org/image"
        private const val REL_ACQUISITION = "http://opds-spec.org/acquisition"
        private const val PSE_NS = "http://vaemendis.net/ns/opds-pse/ns"

        private val DEFAULT_JSON =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        fun parseFeed(
            body: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): MangasPage {
            val trimmed = body.trim()
            return if (trimmed.startsWith("{")) {
                parseOpds20Feed(trimmed, config, json)
            } else {
                parseOpds12AtomFeed(trimmed, config)
            }
        }

        fun parseOpds12AtomFeed(
            xml: String,
            config: SelfHostedServerConfig,
        ): MangasPage {
            val factory =
                DocumentBuilderFactory.newInstance().apply {
                    isNamespaceAware = true
                    isExpandEntityReferences = false
                    runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                }
            val root = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8))).documentElement
            val hasNextPage =
                root.childElements("link").any { it.getAttribute("rel").equals("next", ignoreCase = true) }

            val mangas =
                root.childElements("entry").mapNotNull { entry ->
                    val title = entry.firstChildText("title") ?: return@mapNotNull null
                    val links = entry.childElements("link")
                    val targetHref =
                        links
                            .firstOrNull {
                                val rel = it.getAttribute("rel")
                                rel == REL_OPDS_PSE_STREAM ||
                                    rel.startsWith(REL_ACQUISITION) ||
                                    rel == "subsection" ||
                                    it.getAttribute("type").contains("atom+xml")
                            }?.getAttribute("href")
                            ?: links.firstOrNull()?.getAttribute("href")
                            ?: return@mapNotNull null

                    val thumbHref =
                        links
                            .firstOrNull {
                                val rel = it.getAttribute("rel")
                                rel == REL_THUMBNAIL || rel == REL_IMAGE
                            }?.getAttribute("href")

                    SManga.create().apply {
                        this.title = title
                        this.url = targetHref
                        this.description = entry.firstChildText("summary") ?: entry.firstChildText("content")
                        this.author = entry.firstChildElement("author")?.firstChildText("name")
                        this.thumbnail_url = thumbHref?.let { config.remapUrl(it) }
                    }
                }
            return MangasPage(mangas, hasNextPage = hasNextPage)
        }

        fun parseOpds20Feed(
            rawJson: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): MangasPage {
            val feed = json.decodeFromString<Opds20FeedDto>(rawJson)
            val hasNext = feed.links.any { it.rel.equals("next", ignoreCase = true) }
            val mangas =
                feed.publications.map { pub ->
                    val linkHref =
                        pub.links.firstOrNull { it.rel == REL_OPDS_PSE_STREAM }?.href
                            ?: pub.links.firstOrNull { it.rel?.startsWith(REL_ACQUISITION) == true }?.href
                            ?: pub.links.firstOrNull()?.href
                            ?: pub.metadata.identifier.orEmpty()
                    val thumbHref = pub.images.firstOrNull()?.href
                    SManga.create().apply {
                        title = pub.metadata.title
                        url = linkHref
                        description = pub.metadata.description
                        author = pub.metadata.author?.joinToString(", ") { it.name }
                        thumbnail_url = thumbHref?.let { config.remapUrl(it) }
                    }
                }
            return MangasPage(mangas, hasNextPage = hasNext)
        }

        fun parseChaptersFromFeed(
            body: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): List<SChapter> {
            val trimmed = body.trim()
            if (trimmed.startsWith("{")) {
                val feed = json.decodeFromString<Opds20FeedDto>(trimmed)
                return feed.publications.mapIndexed { idx, pub ->
                    val href =
                        pub.links.firstOrNull { it.rel == REL_OPDS_PSE_STREAM }?.href
                            ?: pub.links.firstOrNull()?.href
                            ?: ""
                    SChapter.create().apply {
                        url = href
                        name = pub.metadata.title
                        chapter_number = (idx + 1).toFloat()
                    }
                }
            }
            val page = parseOpds12AtomFeed(trimmed, config)
            return page.mangas.mapIndexed { idx, manga ->
                SChapter.create().apply {
                    url = manga.url
                    name = manga.title
                    chapter_number = (idx + 1).toFloat()
                }
            }
        }

        fun parseOpdsPseFromAtom(xml: String): OpdsPseStreamSpec? {
            if (!xml.trimStart().startsWith("<")) return null
            val factory =
                DocumentBuilderFactory.newInstance().apply {
                    isNamespaceAware = true
                    isExpandEntityReferences = false
                    runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                }
            val root =
                runCatching {
                    factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8))).documentElement
                }.getOrNull() ?: return null

            val allLinks = mutableListOf<Element>()
            allLinks += root.childElements("link")
            root.childElements("entry").forEach { entry ->
                allLinks += entry.childElements("link")
            }

            val pseLink =
                allLinks.firstOrNull { it.getAttribute("rel") == REL_OPDS_PSE_STREAM }
                    ?: return null
            val href = pseLink.getAttribute("href").trim()
            val countStr =
                pseLink.getAttributeNS(PSE_NS, "count").ifBlank {
                    pseLink.getAttribute("pse:count").ifBlank { pseLink.getAttribute("count") }
                }
            val count = countStr.toIntOrNull() ?: return null
            val lastReadStr =
                pseLink.getAttributeNS(PSE_NS, "lastRead").ifBlank {
                    pseLink.getAttribute("pse:lastRead").ifBlank { pseLink.getAttribute("lastRead") }
                }
            return OpdsPseStreamSpec(
                hrefTemplate = href,
                pageCount = count,
                lastRead = lastReadStr.toIntOrNull(),
            )
        }

        fun expandOpdsPsePages(
            spec: OpdsPseStreamSpec,
            config: SelfHostedServerConfig,
            maxWidth: Int? = null,
        ): List<Page> =
            (0 until spec.pageCount).map { index ->
                val expanded =
                    spec.hrefTemplate
                        .replace("{pageNumber}", index.toString())
                        .replace("{maxWidth}", maxWidth?.toString().orEmpty())
                Page(index, imageUrl = config.remapUrl(expanded))
            }

        fun parseOpds20ReadingOrderPages(
            rawJson: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): List<Page> {
            val manifest = runCatching { json.decodeFromString<Opds20ManifestDto>(rawJson) }.getOrNull() ?: return emptyList()
            return manifest.readingOrder.mapIndexed { idx, link ->
                Page(idx, imageUrl = config.remapUrl(link.href))
            }
        }

        private fun Element.firstChildElement(localTag: String): Element? =
            childElements(localTag).firstOrNull()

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

    @Serializable
    private data class Opds20FeedDto(
        val links: List<Opds20LinkDto> = emptyList(),
        val publications: List<Opds20PublicationDto> = emptyList(),
    )

    @Serializable
    private data class Opds20PublicationDto(
        val metadata: Opds20MetadataDto,
        val links: List<Opds20LinkDto> = emptyList(),
        val images: List<Opds20LinkDto> = emptyList(),
    )

    @Serializable
    private data class Opds20MetadataDto(
        val title: String = "",
        val identifier: String? = null,
        val description: String? = null,
        val author: List<Opds20AuthorDto>? = null,
    )

    @Serializable
    private data class Opds20AuthorDto(
        val name: String = "",
    )

    @Serializable
    private data class Opds20LinkDto(
        val href: String = "",
        val rel: String? = null,
        val type: String? = null,
    )

    @Serializable
    private data class Opds20ManifestDto(
        val readingOrder: List<Opds20LinkDto> = emptyList(),
    )
}
