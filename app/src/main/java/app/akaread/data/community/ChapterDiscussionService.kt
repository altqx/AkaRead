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
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlin.math.abs

enum class DiscussionProvider {
    REDDIT,
    ANILIST,
    MYANIMELIST,
    MANGADEX,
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
    val mangaDexChapterUuid: String? = null,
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
        if (cleanTitle.isNotEmpty()) {
            val chapterToken = formatChapterToken(request.chapterNumber, request.chapterLabel)
            val label =
                if (chapterToken != null) {
                    "r/manga [DISC] $cleanTitle Ch. $chapterToken"
                } else {
                    "r/manga [DISC] $cleanTitle"
                }
            results +=
                ChapterDiscussionLink(
                    provider = DiscussionProvider.REDDIT,
                    title = label,
                    url = buildRedditSearchUrl(cleanTitle, request.chapterNumber, request.chapterLabel),
                    isExternalSearch = true,
                )
        }

        request.mangaDexChapterUuid?.trim()?.takeIf { UUID_REGEX.matches(it) }?.let { uuid ->
            runCatching {
                val payload =
                    client
                        .newCall(buildMangaDexStatisticsRequest(uuid))
                        .awaitSuccess()
                        .use { it.body.string() }
                parseMangaDexChapterStatistics(
                    payload = payload,
                    chapterUuid = uuid,
                    seriesTitle = cleanTitle,
                    chapterLabel = formatChapterToken(request.chapterNumber, request.chapterLabel),
                    json = json,
                )
            }.getOrNull()?.let { results += it }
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

        return results
    }

    companion object {
        const val REDDIT_SEARCH_BASE_URL = "https://www.reddit.com/r/manga/search/"
        const val ANILIST_GRAPHQL_URL = "https://graphql.anilist.co/"
        const val MAL_FORUM_TOPICS_URL = "https://api.myanimelist.net/v2/forum/topics"
        const val MANGADEX_CHAPTER_STATS_URL = "https://api.mangadex.org/statistics/chapter"
        const val MANGADEX_FORUM_THREAD_BASE_URL = "https://forums.mangadex.org/threads/"
        const val MAL_CLIENT_ID_HEADER = "X-MAL-CLIENT-ID"

        private val DEFAULT_JSON = Json { ignoreUnknownKeys = true }

        private val UUID_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

        private val MANGADEX_CHAPTER_URL_REGEX =
            Regex("""/chapter/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})""")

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

        fun buildMangaDexStatisticsRequest(chapterUuid: String): Request =
            GET("$MANGADEX_CHAPTER_STATS_URL/${chapterUuid.trim()}")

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
            val comments = entry["comments"] as? JsonObject ?: return null
            val threadId = comments["threadId"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0L } ?: return null
            val repliesCount = comments["repliesCount"]?.jsonPrimitive?.intOrNull
            val label =
                buildString {
                    append("MangaDex Forum")
                    val cleanSeries = seriesTitle.trim()
                    if (cleanSeries.isNotEmpty()) {
                        append(" — ")
                        append(cleanSeries)
                    }
                    if (!chapterLabel.isNullOrBlank()) {
                        append(" Ch. ")
                        append(chapterLabel.trim())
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

        private fun sanitizeQuotedTerm(value: String): String =
            value.replace('"', ' ').replace(Regex("\\s+"), " ").trim()
    }
}
