package app.akaread.data.community

import app.akaread.data.track.myanimelist.MyAnimeListApi
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.jsonMime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlin.math.abs

enum class DiscussionProvider {
    MANGADEX,
    ANILIST,
    MYANIMELIST,
    REDDIT,
}

data class ChapterDiscussionLink(
    val provider: DiscussionProvider,
    val title: String,
    val url: String,
    val replyCount: Int? = null,
    val createdAtEpochSec: Long? = null,
    val isExternalSearch: Boolean = false,
)

data class ChapterDiscussionRequest(
    val seriesTitle: String,
    val chapterNumber: Float? = null,
    val chapterLabel: String? = null,
    val anilistMediaId: Long? = null,
    val malMediaId: Long? = null,
    val mangaDexChapterUuid: String? = null,
    val mangaDexMangaUuid: String? = null,
)

data class SeriesDiscussionRequest(
    val seriesTitle: String,
    val anilistMediaId: Long? = null,
    val malMediaId: Long? = null,
    val mangaDexMangaUuid: String? = null,
)

class ChapterDiscussionService(
    private val client: OkHttpClient,
    private val json: Json = DEFAULT_JSON,
    private val malClientId: String = MyAnimeListApi.CLIENT_ID,
) {
    /**
     * Fetches chapter discussion links strictly on explicit user action.
     * Returns an empty list with zero network traffic when [enabled] is false.
     */
    suspend fun fetchDiscussions(
        request: ChapterDiscussionRequest,
        enabled: Boolean,
    ): List<ChapterDiscussionLink> {
        if (!enabled) return emptyList()

        val results = mutableListOf<ChapterDiscussionLink>()
        val cleanTitle = request.seriesTitle.trim()
        val chapterToken = formatChapterToken(request.chapterNumber, request.chapterLabel)

        val directChapterUuid = extractMangaDexChapterUuid(request.mangaDexChapterUuid)
        var foundDirectMangaDexThread = false
        if (directChapterUuid != null) {
            runCatching {
                val payload =
                    client
                        .newCall(buildMangaDexStatisticsRequest(directChapterUuid))
                        .awaitSuccess()
                        .use { it.body.string() }
                parseMangaDexChapterStatistics(
                    payload = payload,
                    chapterUuid = directChapterUuid,
                    seriesTitle = cleanTitle,
                    chapterLabel = chapterToken,
                    json = json,
                )
            }.getOrNull()?.let {
                results += it
                foundDirectMangaDexThread = true
            }
        }
        if (!foundDirectMangaDexThread && chapterToken != null) {
            val resolvedMangaUuid =
                extractMangaDexMangaUuid(request.mangaDexMangaUuid)
                    ?: resolveMangaDexMangaUuidByTitle(cleanTitle)
            if (resolvedMangaUuid != null) {
                val threads = fetchMangaDexChapterThreadsByNumber(resolvedMangaUuid, chapterToken, cleanTitle)
                if (threads.isNotEmpty()) {
                    results += threads
                    foundDirectMangaDexThread = true
                }
            }
        }

        if (!foundDirectMangaDexThread && cleanTitle.isNotEmpty()) {
            val scrapedThreads =
                fetchMangaDexForumSearchThreads(
                    seriesTitle = cleanTitle,
                    chapterNumber = request.chapterNumber,
                    chapterLabel = request.chapterLabel,
                    forSeries = false,
                )
            if (scrapedThreads.isNotEmpty()) {
                results += scrapedThreads
                foundDirectMangaDexThread = true
            }
        }

        request.anilistMediaId?.takeIf { it > 0L }?.let { mediaId ->
            runCatching {
                val payload =
                    client
                        .newCall(buildAniListThreadRequest(mediaId))
                        .awaitSuccess()
                        .use { it.body.string() }
                parseAniListThreads(payload, request.chapterNumber, json)
            }.getOrDefault(emptyList()).let { results += it }
        }

        if (cleanTitle.isNotEmpty() && malClientId.isNotBlank()) {
            runCatching {
                val payload =
                    client
                        .newCall(buildMalForumTopicsRequest(cleanTitle, request.chapterNumber, malClientId))
                        .awaitSuccess()
                        .use { it.body.string() }
                parseMalForumTopics(payload, json)
            }.getOrDefault(emptyList()).let { results += it }
        }

        if (!foundDirectMangaDexThread && cleanTitle.isNotEmpty()) {
            val label =
                if (chapterToken != null) {
                    "$cleanTitle Ch. $chapterToken"
                } else {
                    cleanTitle
                }
            results +=
                ChapterDiscussionLink(
                    provider = DiscussionProvider.MANGADEX,
                    title = label,
                    url = buildMangaDexForumSearchUrl(cleanTitle, request.chapterNumber, request.chapterLabel),
                    isExternalSearch = true,
                )
        }

        if (cleanTitle.isNotEmpty()) {
            val label =
                if (chapterToken != null) {
                    "[DISC] $cleanTitle Ch. $chapterToken"
                } else {
                    "[DISC] $cleanTitle"
                }
            results +=
                ChapterDiscussionLink(
                    provider = DiscussionProvider.REDDIT,
                    title = label,
                    url = buildRedditSearchUrl(cleanTitle, request.chapterNumber, request.chapterLabel),
                    isExternalSearch = true,
                )
        }

        return results.distinctBy { it.url }
    }

    /**
     * Fetches Series-level discussion threads strictly on explicit user action.
     * Returns an empty list with zero network traffic when [enabled] is false.
     */
    suspend fun fetchSeriesDiscussions(
        request: SeriesDiscussionRequest,
        enabled: Boolean,
    ): List<ChapterDiscussionLink> {
        if (!enabled) return emptyList()

        val results = mutableListOf<ChapterDiscussionLink>()
        val cleanTitle = request.seriesTitle.trim()

        val resolvedMangaUuid =
            extractMangaDexMangaUuid(request.mangaDexMangaUuid)
                ?: resolveMangaDexMangaUuidByTitle(cleanTitle)
        var foundDirectMangaDexThread = false
        if (resolvedMangaUuid != null) {
            val mangaDexThread =
                runCatching {
                    val payload =
                        client
                            .newCall(buildMangaDexMangaStatisticsRequest(resolvedMangaUuid))
                            .awaitSuccess()
                            .use { it.body.string() }
                    parseMangaDexMangaStatistics(
                        payload = payload,
                        mangaUuid = resolvedMangaUuid,
                        seriesTitle = cleanTitle,
                        json = json,
                    )
                }.getOrNull()
            if (mangaDexThread != null) {
                results += mangaDexThread
                foundDirectMangaDexThread = true
            }
        }

        if (!foundDirectMangaDexThread && cleanTitle.isNotEmpty()) {
            val scrapedSeriesThreads =
                fetchMangaDexForumSearchThreads(
                    seriesTitle = cleanTitle,
                    chapterNumber = null,
                    chapterLabel = null,
                    forSeries = true,
                )
            if (scrapedSeriesThreads.isNotEmpty()) {
                results += scrapedSeriesThreads
                foundDirectMangaDexThread = true
            }
        }

        request.anilistMediaId?.takeIf { it > 0L }?.let { mediaId ->
            runCatching {
                val payload =
                    client
                        .newCall(buildAniListThreadRequest(mediaId))
                        .awaitSuccess()
                        .use { it.body.string() }
                parseAniListThreads(payload, chapterNumber = null, json = json)
            }.getOrDefault(emptyList()).let { results += it }
        }

        request.malMediaId?.takeIf { it > 0L }?.let { malId ->
            results +=
                ChapterDiscussionLink(
                    provider = DiscussionProvider.MYANIMELIST,
                    title = cleanTitle.ifEmpty { "MyAnimeList Forum" },
                    url = "$MAL_MANGA_FORUM_BASE_URL$malId",
                )
        }

        if (cleanTitle.isNotEmpty() && malClientId.isNotBlank()) {
            runCatching {
                val payload =
                    client
                        .newCall(buildMalForumTopicsRequest(cleanTitle, chapterNumber = null, clientId = malClientId))
                        .awaitSuccess()
                        .use { it.body.string() }
                parseMalForumTopics(payload, json)
            }.getOrDefault(emptyList()).let { results += it }
        }

        if (!foundDirectMangaDexThread && cleanTitle.isNotEmpty()) {
            results +=
                ChapterDiscussionLink(
                    provider = DiscussionProvider.MANGADEX,
                    title = cleanTitle,
                    url = buildMangaDexForumSearchUrl(cleanTitle, chapterNumber = null, chapterLabel = null),
                    isExternalSearch = true,
                )
        }

        if (cleanTitle.isNotEmpty()) {
            results +=
                ChapterDiscussionLink(
                    provider = DiscussionProvider.REDDIT,
                    title = "[DISC] $cleanTitle",
                    url = buildRedditSearchUrl(cleanTitle, chapterNumber = null, chapterLabel = null),
                    isExternalSearch = true,
                )
        }

        return results.distinctBy { it.url }
    }

    private suspend fun resolveMangaDexMangaUuidByTitle(seriesTitle: String): String? {
        if (seriesTitle.isBlank()) return null
        return runCatching {
            val payload =
                client
                    .newCall(buildMangaDexMangaSearchRequest(seriesTitle))
                    .awaitSuccess()
                    .use { it.body.string() }
            parseMangaDexMangaSearchMatch(payload, seriesTitle, json)
        }.getOrNull()
    }

    private suspend fun fetchMangaDexChapterThreadsByNumber(
        mangaUuid: String,
        chapterToken: String,
        seriesTitle: String,
    ): List<ChapterDiscussionLink> {
        val chapters =
            runCatching {
                val feedPayload =
                    client
                        .newCall(buildMangaDexChapterFeedRequest(mangaUuid, chapterToken))
                        .awaitSuccess()
                        .use { it.body.string() }
                parseMangaDexFeedChapters(feedPayload, json)
            }.getOrDefault(emptyList())
        if (chapters.isEmpty()) return emptyList()
        val chapterIds = chapters.map { it.uuid }
        val metaById = chapters.associateBy { it.uuid }
        return runCatching {
            val statsPayload =
                client
                    .newCall(buildMangaDexBatchChapterStatisticsRequest(chapterIds))
                    .awaitSuccess()
                    .use { it.body.string() }
            parseMangaDexBatchChapterStatistics(
                payload = statsPayload,
                chapterUuids = chapterIds,
                seriesTitle = seriesTitle,
                chapterLabel = chapterToken,
                chapterMetaByUuid = metaById,
                json = json,
            )
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchMangaDexForumSearchThreads(
        seriesTitle: String,
        chapterNumber: Float?,
        chapterLabel: String?,
        forSeries: Boolean,
    ): List<ChapterDiscussionLink> {
        if (seriesTitle.isBlank()) return emptyList()
        return runCatching {
            val searchUrl =
                buildMangaDexForumSearchUrl(
                    seriesTitle = seriesTitle,
                    chapterNumber = chapterNumber,
                    chapterLabel = chapterLabel,
                )
            val html =
                client
                    .newCall(GET(searchUrl))
                    .awaitSuccess()
                    .use { it.body.string() }
            parseMangaDexForumSearchHtml(
                html = html,
                chapterNumber = chapterNumber,
                forSeries = forSeries,
            )
        }.getOrDefault(emptyList())
    }

    companion object {
        const val REDDIT_SEARCH_BASE_URL = "https://www.reddit.com/r/manga/search/"
        const val ANILIST_GRAPHQL_URL = "https://graphql.anilist.co/"
        const val MAL_FORUM_TOPICS_URL = "https://api.myanimelist.net/v2/forum/topics"
        const val MAL_MANGA_FORUM_BASE_URL = "https://myanimelist.net/forum/?mangaid="
        const val MANGADEX_API_BASE_URL = "https://api.mangadex.org"
        const val MANGADEX_CHAPTER_STATS_URL = "https://api.mangadex.org/statistics/chapter"
        const val MANGADEX_MANGA_STATS_URL = "https://api.mangadex.org/statistics/manga"
        const val MANGADEX_FORUM_ORIGIN = "https://forums.mangadex.org"
        const val MANGADEX_FORUM_THREAD_BASE_URL = "https://forums.mangadex.org/threads/"
        const val MANGADEX_FORUM_SEARCH_BASE_URL = "https://forums.mangadex.org/search/search"
        const val MAL_CLIENT_ID_HEADER = "X-MAL-CLIENT-ID"

        private val REPLIES_COUNT_REGEX = Regex("""(?i)Replies:\s*([\d,]+)""")

        private const val MANGADEX_ALL_RATINGS_QUERY =
            "contentRating%5B%5D=safe&contentRating%5B%5D=suggestive&contentRating%5B%5D=erotica&contentRating%5B%5D=pornographic"

        private val DEFAULT_JSON = Json { ignoreUnknownKeys = true }

        private val UUID_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

        private val MANGADEX_CHAPTER_URL_REGEX =
            Regex("""/chapter/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})""")

        private val MANGADEX_MANGA_URL_REGEX =
            Regex("""/(?:title|manga)/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})""")

        private const val ANILIST_THREAD_QUERY =
            """
            query (${"$"}mediaId: Int, ${"$"}perPage: Int) {
              Page(page: 1, perPage: ${"$"}perPage) {
                threads(mediaCategoryId: ${"$"}mediaId, sort: REPLIED_AT_DESC) {
                  id
                  title
                  siteUrl
                  replyCount
                  createdAt
                }
              }
            }
            """

        fun buildMangaDexForumSearchUrl(
            seriesTitle: String,
            chapterNumber: Float? = null,
            chapterLabel: String? = null,
        ): String {
            val sanitizedTitle = sanitizeQuotedTerm(seriesTitle)
            val chapterToken = formatChapterToken(chapterNumber, chapterLabel)?.let(::sanitizeQuotedTerm)
            val keywords =
                buildString {
                    if (sanitizedTitle.isNotEmpty()) {
                        append(sanitizedTitle)
                    }
                    if (!chapterToken.isNullOrEmpty()) {
                        if (isNotEmpty()) append(' ')
                        append("Ch. ")
                        append(chapterToken)
                    }
                }.trim()
            val encoded = URLEncoder.encode(keywords, StandardCharsets.UTF_8.name())
            return "$MANGADEX_FORUM_SEARCH_BASE_URL?keywords=$encoded&t=post&c%5Btitle_only%5D=1"
        }

        // Reddit blocks unauthenticated .json scraping with HTTP 403; open Custom Tab search instead.
        fun buildRedditSearchUrl(
            seriesTitle: String,
            chapterNumber: Float? = null,
            chapterLabel: String? = null,
        ): String {
            val sanitizedTitle = sanitizeQuotedTerm(seriesTitle)
            val chapterToken = formatChapterToken(chapterNumber, chapterLabel)?.let(::sanitizeQuotedTerm)
            val rawQuery =
                buildString {
                    append("flair:DISC")
                    if (sanitizedTitle.isNotEmpty()) {
                        append(" \"")
                        append(sanitizedTitle)
                        append('"')
                    }
                    if (!chapterToken.isNullOrEmpty()) {
                        append(" \"")
                        append(chapterToken)
                        append('"')
                    }
                }
            val encodedQuery = URLEncoder.encode(rawQuery, StandardCharsets.UTF_8.name())
            return "$REDDIT_SEARCH_BASE_URL?q=$encodedQuery&restrict_sr=1&sort=new"
        }

        fun buildAniListThreadRequest(
            mediaId: Long,
            perPage: Int = 10,
        ): Request {
            val payload =
                buildJsonObject {
                    put("query", ANILIST_THREAD_QUERY.trimIndent())
                    putJsonObject("variables") {
                        put("mediaId", mediaId)
                        put("perPage", perPage.coerceIn(1, 25))
                    }
                }
            return POST(
                url = ANILIST_GRAPHQL_URL,
                body = payload.toString().toRequestBody(jsonMime),
            )
        }

        fun parseAniListThreads(
            payload: String,
            chapterNumber: Float? = null,
            json: Json = DEFAULT_JSON,
        ): List<ChapterDiscussionLink> {
            val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return emptyList()
            val threads =
                (root["data"] as? JsonObject)
                    ?.get("Page")
                    ?.let { it as? JsonObject }
                    ?.get("threads")
                    ?.let { it as? JsonArray }
                    ?: return emptyList()

            val parsed =
                threads.mapNotNull { element ->
                    val obj = element as? JsonObject ?: return@mapNotNull null
                    val id = obj["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                    val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val url =
                        obj["siteUrl"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                            ?: "https://anilist.co/forum/thread/$id"
                    ChapterDiscussionLink(
                        provider = DiscussionProvider.ANILIST,
                        title = title,
                        url = url,
                        replyCount = obj["replyCount"]?.jsonPrimitive?.intOrNull,
                        createdAtEpochSec = obj["createdAt"]?.jsonPrimitive?.longOrNull,
                    )
                }

            val chapterToken = formatChapterToken(chapterNumber, null) ?: return parsed
            val chapterRegex = Regex("""(?i)\b(?:ch(?:apter)?\.?\s*)?${Regex.escape(chapterToken)}\b""")
            return parsed.sortedByDescending { chapterRegex.containsMatchIn(it.title) }
        }

        fun buildMalForumTopicsRequest(
            seriesTitle: String,
            chapterNumber: Float? = null,
            clientId: String = MyAnimeListApi.CLIENT_ID,
            limit: Int = 10,
        ): Request {
            val chapterToken = formatChapterToken(chapterNumber, null)
            val query =
                buildString {
                    append(seriesTitle.trim())
                    if (chapterToken != null) {
                        append(" Chapter ")
                        append(chapterToken)
                    }
                }.trim().take(64)
            val encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
            val url = "$MAL_FORUM_TOPICS_URL?q=$encodedQuery&limit=${limit.coerceIn(1, 25)}"
            return GET(
                url = url,
                headers = Headers.headersOf(MAL_CLIENT_ID_HEADER, clientId),
            )
        }

        fun parseMalForumTopics(
            payload: String,
            json: Json = DEFAULT_JSON,
        ): List<ChapterDiscussionLink> {
            val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return emptyList()
            val data = root["data"] as? JsonArray ?: return emptyList()
            return data.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val createdAt =
                    obj["created_at"]?.jsonPrimitive?.contentOrNull?.let { iso ->
                        try {
                            OffsetDateTime.parse(iso).toEpochSecond()
                        } catch (_: DateTimeParseException) {
                            null
                        }
                    }
                ChapterDiscussionLink(
                    provider = DiscussionProvider.MYANIMELIST,
                    title = title,
                    url = "https://myanimelist.net/forum/?topicid=$id",
                    replyCount = obj["number_of_posts"]?.jsonPrimitive?.intOrNull,
                    createdAtEpochSec = createdAt,
                )
            }
        }

        fun extractMangaDexChapterUuid(chapterUrl: String?): String? {
            if (chapterUrl.isNullOrBlank()) return null
            val trimmed = chapterUrl.trim()
            if (UUID_REGEX.matches(trimmed)) return trimmed
            return MANGADEX_CHAPTER_URL_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
        }

        fun extractMangaDexMangaUuid(
            mangaUrl: String?,
            externalLinks: List<Pair<String, String>> = emptyList(),
        ): String? {
            if (!mangaUrl.isNullOrBlank()) {
                val trimmed = mangaUrl.trim()
                if (UUID_REGEX.matches(trimmed)) return trimmed
                MANGADEX_MANGA_URL_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
            }
            for ((_, linkUrl) in externalLinks) {
                val trimmed = linkUrl.trim()
                if (!trimmed.contains("mangadex.org", ignoreCase = true)) continue
                MANGADEX_MANGA_URL_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
            }
            return null
        }

        fun buildMangaDexMangaSearchRequest(
            seriesTitle: String,
            limit: Int = 10,
        ): Request {
            val encoded = URLEncoder.encode(seriesTitle.trim(), StandardCharsets.UTF_8.name())
            return GET(
                "$MANGADEX_API_BASE_URL/manga?title=$encoded&$MANGADEX_ALL_RATINGS_QUERY&order%5BfollowedCount%5D=desc&limit=${limit.coerceIn(1, 20)}",
            )
        }

        fun parseMangaDexMangaSearchMatch(
            payload: String,
            seriesTitle: String,
            json: Json = DEFAULT_JSON,
        ): String? {
            val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
            val data = root["data"] as? JsonArray ?: return null
            val target = normalizeTitle(seriesTitle)
            if (target.isEmpty()) return null
            var fallbackId: String? = null
            for (element in data) {
                val obj = element as? JsonObject ?: continue
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { UUID_REGEX.matches(it) } ?: continue
                val attrs = obj["attributes"] as? JsonObject ?: continue
                val titles = mutableListOf<String>()
                (attrs["title"] as? JsonObject)?.values?.forEach { v ->
                    v.jsonPrimitive.contentOrNull?.let(titles::add)
                }
                (attrs["altTitles"] as? JsonArray)?.forEach { alt ->
                    (alt as? JsonObject)?.values?.forEach { v ->
                        v.jsonPrimitive.contentOrNull?.let(titles::add)
                    }
                }
                if (titles.any { normalizeTitle(it) == target }) {
                    return id
                }
                if (fallbackId == null) {
                    fallbackId = id
                }
            }
            return fallbackId
        }

        data class MangaDexChapterMeta(
            val uuid: String,
            val translatedLanguage: String? = null,
            val title: String? = null,
        )

        fun buildMangaDexChapterFeedRequest(
            mangaUuid: String,
            chapterToken: String,
            limit: Int = 50,
        ): Request {
            val encodedChapter = URLEncoder.encode(chapterToken.trim(), StandardCharsets.UTF_8.name())
            return GET(
                "$MANGADEX_API_BASE_URL/chapter" +
                    "?manga=${mangaUuid.trim()}&chapter=$encodedChapter&$MANGADEX_ALL_RATINGS_QUERY" +
                    "&includeUnavailable=1&order%5BreadableAt%5D=desc&limit=${limit.coerceIn(1, 100)}",
            )
        }

        fun parseMangaDexFeedChapters(
            payload: String,
            json: Json = DEFAULT_JSON,
        ): List<MangaDexChapterMeta> {
            val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return emptyList()
            val data = root["data"] as? JsonArray ?: return emptyList()
            return data
                .mapNotNull { element ->
                    val obj = element as? JsonObject ?: return@mapNotNull null
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { UUID_REGEX.matches(it) } ?: return@mapNotNull null
                    val attrs = obj["attributes"] as? JsonObject
                    val lang = attrs?.get("translatedLanguage")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    val title = attrs?.get("title")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    MangaDexChapterMeta(uuid = id, translatedLanguage = lang, title = title)
                }.distinctBy { it.uuid }
        }

        fun parseMangaDexFeedChapterUuids(
            payload: String,
            json: Json = DEFAULT_JSON,
        ): List<String> = parseMangaDexFeedChapters(payload, json).map { it.uuid }

        fun parseMangaDexForumSearchHtml(
            html: String,
            chapterNumber: Float? = null,
            forSeries: Boolean = false,
            maxResults: Int = 5,
        ): List<ChapterDiscussionLink> {
            if (html.isBlank()) return emptyList()
            val doc = Jsoup.parse(html, MANGADEX_FORUM_ORIGIN)
            val chapterToken = formatChapterToken(chapterNumber, null)
            val chapterRegex =
                chapterToken?.let { Regex("""(?i)\b(?:ch(?:apter)?\.?\s*)${Regex.escape(it)}\b""") }

            data class Candidate(
                val link: ChapterDiscussionLink,
                val isChapterForum: Boolean,
                val isMangaForum: Boolean,
                val matchesChapter: Boolean,
            )

            val candidates =
                doc.select("li.block-row").mapNotNull { row ->
                    val anchor = row.selectFirst("h3.contentRow-title a[href]") ?: return@mapNotNull null
                    val rawHref = anchor.attr("href").trim()
                    if (!rawHref.contains("/threads/")) return@mapNotNull null
                    val fullUrl =
                        when {
                            rawHref.startsWith("https://forums.mangadex.org/threads/") -> rawHref
                            rawHref.startsWith("/threads/") -> "$MANGADEX_FORUM_ORIGIN$rawHref"
                            else -> return@mapNotNull null
                        }
                    val title = anchor.text().trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val minorItems = row.select("div.contentRow-minor li")
                    val replies =
                        minorItems.firstNotNullOfOrNull { li ->
                            REPLIES_COUNT_REGEX
                                .find(li.text())
                                ?.groupValues
                                ?.getOrNull(1)
                                ?.replace(",", "")
                                ?.toIntOrNull()
                        }
                    val createdAt =
                        row.selectFirst("time[data-time]")?.attr("data-time")?.toLongOrNull()
                    val forumHref =
                        row.selectFirst("div.contentRow-minor a[href*=/forums/]")?.attr("href").orEmpty()
                    val isChapterForum = forumHref.contains("chapter-discussions", ignoreCase = true)
                    val isMangaForum =
                        forumHref.contains("manga-discussions", ignoreCase = true) ||
                            forumHref.contains("/forums/manga", ignoreCase = true)
                    val matchesChapter = chapterRegex?.containsMatchIn(title) == true
                    Candidate(
                        link =
                            ChapterDiscussionLink(
                                provider = DiscussionProvider.MANGADEX,
                                title = title,
                                url = fullUrl,
                                replyCount = replies,
                                createdAtEpochSec = createdAt,
                            ),
                        isChapterForum = isChapterForum,
                        isMangaForum = isMangaForum,
                        matchesChapter = matchesChapter,
                    )
                }

            val filtered =
                if (forSeries) {
                    val nonChapter = candidates.filter { !it.isChapterForum }
                    nonChapter.ifEmpty { candidates }
                } else {
                    val chapterMatches =
                        candidates.filter { it.isChapterForum && (chapterRegex == null || it.matchesChapter) }
                    chapterMatches
                        .ifEmpty { candidates.filter { chapterRegex == null || it.matchesChapter } }
                }

            return filtered
                .sortedWith(
                    compareByDescending<Candidate> { if (forSeries) it.isMangaForum else it.isChapterForum }
                        .thenByDescending { it.matchesChapter }
                        .thenByDescending { it.link.replyCount ?: -1 },
                ).map { it.link }
                .distinctBy { it.url }
                .take(maxResults.coerceAtLeast(1))
        }

        fun buildMangaDexStatisticsRequest(chapterUuid: String): Request =
            GET("$MANGADEX_CHAPTER_STATS_URL/${chapterUuid.trim()}")

        fun buildMangaDexBatchChapterStatisticsRequest(chapterUuids: List<String>): Request {
            val query =
                chapterUuids
                    .map { it.trim() }
                    .filter { UUID_REGEX.matches(it) }
                    .distinct()
                    .joinToString("&") { "chapter%5B%5D=$it" }
            return GET("$MANGADEX_CHAPTER_STATS_URL?$query")
        }

        fun buildMangaDexMangaStatisticsRequest(mangaUuid: String): Request =
            GET("$MANGADEX_MANGA_STATS_URL/${mangaUuid.trim()}")

        fun parseMangaDexChapterStatistics(
            payload: String,
            chapterUuid: String,
            seriesTitle: String = "",
            chapterLabel: String? = null,
            json: Json = DEFAULT_JSON,
        ): ChapterDiscussionLink? {
            val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
            val statistics = root["statistics"] as? JsonObject ?: return null
            val entry = statistics[chapterUuid.trim()] as? JsonObject ?: return null
            return parseMangaDexCommentEntry(
                entry = entry,
                seriesTitle = seriesTitle,
                chapterLabel = chapterLabel,
            )
        }

        fun parseMangaDexBatchChapterStatistics(
            payload: String,
            chapterUuids: List<String>,
            seriesTitle: String = "",
            chapterLabel: String? = null,
            chapterMetaByUuid: Map<String, MangaDexChapterMeta> = emptyMap(),
            json: Json = DEFAULT_JSON,
        ): List<ChapterDiscussionLink> {
            val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return emptyList()
            val statistics = root["statistics"] as? JsonObject ?: return emptyList()
            return chapterUuids
                .mapNotNull { uuid ->
                    val entry = statistics[uuid.trim()] as? JsonObject ?: return@mapNotNull null
                    val meta = chapterMetaByUuid[uuid.trim()]
                    parseMangaDexCommentEntry(
                        entry = entry,
                        seriesTitle = seriesTitle,
                        chapterLabel = chapterLabel,
                        chapterTitle = meta?.title,
                        translatedLanguage = meta?.translatedLanguage,
                    )
                }.distinctBy { it.url }
                .sortedByDescending { it.replyCount ?: -1 }
        }

        fun parseMangaDexMangaStatistics(
            payload: String,
            mangaUuid: String,
            seriesTitle: String = "",
            json: Json = DEFAULT_JSON,
        ): ChapterDiscussionLink? {
            val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
            val statistics = root["statistics"] as? JsonObject ?: return null
            val entry = statistics[mangaUuid.trim()] as? JsonObject ?: return null
            return parseMangaDexCommentEntry(
                entry = entry,
                seriesTitle = seriesTitle,
                chapterLabel = null,
            )
        }

        private fun parseMangaDexCommentEntry(
            entry: JsonObject,
            seriesTitle: String,
            chapterLabel: String?,
            chapterTitle: String? = null,
            translatedLanguage: String? = null,
        ): ChapterDiscussionLink? {
            val comments = entry["comments"] as? JsonObject ?: return null
            val threadId = comments["threadId"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0L } ?: return null
            val repliesCount = comments["repliesCount"]?.jsonPrimitive?.intOrNull
            val label =
                buildString {
                    val cleanSeries = seriesTitle.trim()
                    if (cleanSeries.isNotEmpty()) {
                        append(cleanSeries)
                    } else {
                        append("MangaDex Forum")
                    }
                    if (!chapterLabel.isNullOrBlank()) {
                        append(" Ch. ")
                        append(chapterLabel.trim())
                    }
                    if (!chapterTitle.isNullOrBlank()) {
                        append(" — ")
                        append(chapterTitle.trim())
                    }
                    if (!translatedLanguage.isNullOrBlank()) {
                        append(" [")
                        append(translatedLanguage.trim().uppercase())
                        append(']')
                    }
                }
            return ChapterDiscussionLink(
                provider = DiscussionProvider.MANGADEX,
                title = label,
                url = "$MANGADEX_FORUM_THREAD_BASE_URL$threadId",
                replyCount = repliesCount,
            )
        }

        fun formatChapterToken(
            chapterNumber: Float?,
            chapterLabel: String? = null,
        ): String? {
            if (chapterNumber != null && chapterNumber.isFinite() && chapterNumber >= 0f) {
                val whole = chapterNumber.toLong()
                return if (abs(chapterNumber - whole.toFloat()) < 0.0001f) {
                    whole.toString()
                } else {
                    chapterNumber.toBigDecimal().stripTrailingZeros().toPlainString()
                }
            }
            return chapterLabel?.trim()?.takeIf { it.isNotEmpty() }
        }

        private fun normalizeTitle(value: String): String =
            value
                .lowercase()
                .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                .trim()

        private fun sanitizeQuotedTerm(value: String): String =
            value.replace('"', ' ').replace(Regex("\\s+"), " ").trim()
    }
}
