package app.akaread.data.community

import app.akaread.BuildConfig
import app.akaread.data.track.myanimelist.MyAnimeListApi
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.jsonMime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.io.IOException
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
    private val mangaDexUserAgent: String = DEFAULT_MANGADEX_USER_AGENT,
    private val providerTimeoutMillis: Long = DEFAULT_PROVIDER_TIMEOUT_MS,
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

        val cleanTitle = request.seriesTitle.trim()
        val chapterToken = formatChapterToken(request.chapterNumber, request.chapterLabel)
        val parsedChapterNumber = request.chapterNumber?.takeIf { it.isFinite() && it >= 0f } ?: chapterToken?.toFloatOrNull()

        val (mangaDexResult, aniListLinks, malLinks) =
            coroutineScope {
                val mangaDexDeferred =
                    async {
                        withTimeoutOrNull(providerTimeoutMillis) {
                            fetchMangaDexChapterProvider(request, cleanTitle, chapterToken, parsedChapterNumber)
                        } ?: MangaDexProviderResult(emptyList(), null)
                    }
                val aniListDeferred =
                    async {
                        withTimeoutOrNull(providerTimeoutMillis) {
                            fetchAniListChapterProvider(request, cleanTitle, chapterToken, parsedChapterNumber)
                        }.orEmpty()
                    }
                val malDeferred =
                    async {
                        withTimeoutOrNull(providerTimeoutMillis) {
                            fetchMalChapterProvider(cleanTitle, chapterToken, parsedChapterNumber)
                        }.orEmpty()
                    }
                Triple(mangaDexDeferred.await(), aniListDeferred.await(), malDeferred.await())
            }

        val results = mutableListOf<ChapterDiscussionLink>()
        results += mangaDexResult.links
        results += aniListLinks
        results += malLinks

        if (mangaDexResult.links.isEmpty() && cleanTitle.isNotEmpty()) {
            val searchTitle = mangaDexResult.canonicalTitle ?: simplifySearchTitle(cleanTitle)
            val label =
                if (chapterToken != null) {
                    "$searchTitle Ch. $chapterToken"
                } else {
                    searchTitle
                }
            results +=
                ChapterDiscussionLink(
                    provider = DiscussionProvider.MANGADEX,
                    title = label,
                    url = buildMangaDexForumSearchUrl(searchTitle, parsedChapterNumber, chapterToken),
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
                    url = buildRedditSearchUrl(cleanTitle, parsedChapterNumber, chapterToken),
                    isExternalSearch = true,
                )
        }

        return results.distinctBy { canonicalDedupeKey(it) }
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

        val cleanTitle = request.seriesTitle.trim()

        val (mangaDexResult, aniListResult, malResult) =
            coroutineScope {
                val mangaDexDeferred =
                    async {
                        withTimeoutOrNull(providerTimeoutMillis) {
                            fetchMangaDexSeriesProvider(request, cleanTitle)
                        } ?: MangaDexProviderResult(emptyList(), null)
                    }
                val aniListDeferred =
                    async {
                        withTimeoutOrNull(providerTimeoutMillis) {
                            fetchAniListSeriesProvider(request, cleanTitle)
                        } ?: AniListSeriesProviderResult(emptyList(), null)
                    }
                val malDeferred =
                    async {
                        withTimeoutOrNull(providerTimeoutMillis) {
                            fetchMalSeriesProvider(cleanTitle)
                        } ?: MalSeriesProviderResult(emptyList(), null)
                    }
                Triple(mangaDexDeferred.await(), aniListDeferred.await(), malDeferred.await())
            }

        val results = mutableListOf<ChapterDiscussionLink>()
        results += mangaDexResult.links
        results += aniListResult.links

        val resolvedMalId =
            request.malMediaId?.takeIf { it > 0L }
                ?: aniListResult.match?.malId?.takeIf { it > 0L }
                ?: malResult.match?.id?.takeIf { it > 0L }

        if (resolvedMalId != null) {
            results +=
                ChapterDiscussionLink(
                    provider = DiscussionProvider.MYANIMELIST,
                    title = cleanTitle.ifEmpty { "MyAnimeList Forum" },
                    url = "$MAL_MANGA_FORUM_BASE_URL$resolvedMalId",
                )
        }
        results += malResult.links

        if (mangaDexResult.links.isEmpty() && cleanTitle.isNotEmpty()) {
            val searchTitle = mangaDexResult.canonicalTitle ?: simplifySearchTitle(cleanTitle)
            results +=
                ChapterDiscussionLink(
                    provider = DiscussionProvider.MANGADEX,
                    title = searchTitle,
                    url = buildMangaDexForumSearchUrl(searchTitle, chapterNumber = null, chapterLabel = null),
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

        return results.distinctBy { canonicalDedupeKey(it) }
    }

    private data class MangaDexProviderResult(
        val links: List<ChapterDiscussionLink>,
        val canonicalTitle: String?,
    )

    private data class AniListSeriesProviderResult(
        val links: List<ChapterDiscussionLink>,
        val match: AniListMediaMatch?,
    )

    private data class MalSeriesProviderResult(
        val links: List<ChapterDiscussionLink>,
        val match: MalMangaMatch?,
    )

    private suspend fun fetchMangaDexChapterProvider(
        request: ChapterDiscussionRequest,
        cleanTitle: String,
        chapterToken: String?,
        parsedChapterNumber: Float?,
    ): MangaDexProviderResult {
        val mangaDexLinks = mutableListOf<ChapterDiscussionLink>()
        val directChapterUuid = extractMangaDexChapterUuid(request.mangaDexChapterUuid)
        if (directChapterUuid != null) {
            runNetworkCatching {
                val payload =
                    client
                        .newCall(buildMangaDexStatisticsRequest(directChapterUuid, mangaDexUserAgent))
                        .awaitSuccess()
                        .use { it.body.string() }
                parseMangaDexChapterStatistics(
                    payload = payload,
                    chapterUuid = directChapterUuid,
                    seriesTitle = cleanTitle,
                    chapterLabel = chapterToken,
                    json = json,
                )
            }.getOrNull()?.let { mangaDexLinks += it }
        }

        val mangaDexMatch =
            extractMangaDexMangaUuid(request.mangaDexMangaUuid)?.let { MangaDexMangaMatch(it, null) }
                ?: resolveMangaDexMangaByTitle(cleanTitle)
        val canonicalMangaDexTitle = mangaDexMatch?.canonicalTitle?.takeIf { it.isNotBlank() }

        if (mangaDexLinks.isEmpty() && chapterToken != null && mangaDexMatch != null) {
            mangaDexLinks +=
                fetchMangaDexChapterThreadsByNumber(
                    mangaUuid = mangaDexMatch.uuid,
                    chapterToken = chapterToken,
                    seriesTitle = canonicalMangaDexTitle ?: cleanTitle,
                )
        }

        // Licensed/DMCA'd series often lack English uploads on /chapter while keeping the English forum thread intact.
        val hasActiveEnglishThread =
            mangaDexLinks.any { link ->
                (link.replyCount ?: 0) > 0 && link.title.contains("[EN]", ignoreCase = true)
            }
        if (!hasActiveEnglishThread && cleanTitle.isNotEmpty()) {
            mangaDexLinks +=
                fetchMangaDexForumSearchThreads(
                    primaryTitle = canonicalMangaDexTitle ?: cleanTitle,
                    fallbackTitle = cleanTitle.takeIf { it != canonicalMangaDexTitle },
                    chapterNumber = parsedChapterNumber,
                    chapterLabel = chapterToken,
                    forSeries = false,
                )
        }

        return MangaDexProviderResult(mergeMangaDexLinks(mangaDexLinks), canonicalMangaDexTitle)
    }

    private suspend fun fetchMangaDexSeriesProvider(
        request: SeriesDiscussionRequest,
        cleanTitle: String,
    ): MangaDexProviderResult {
        val mangaDexLinks = mutableListOf<ChapterDiscussionLink>()
        val mangaDexMatch =
            extractMangaDexMangaUuid(request.mangaDexMangaUuid)?.let { MangaDexMangaMatch(it, null) }
                ?: resolveMangaDexMangaByTitle(cleanTitle)
        val canonicalMangaDexTitle = mangaDexMatch?.canonicalTitle?.takeIf { it.isNotBlank() }

        if (mangaDexMatch != null) {
            runNetworkCatching {
                val payload =
                    client
                        .newCall(buildMangaDexMangaStatisticsRequest(mangaDexMatch.uuid, mangaDexUserAgent))
                        .awaitSuccess()
                        .use { it.body.string() }
                parseMangaDexMangaStatistics(
                    payload = payload,
                    mangaUuid = mangaDexMatch.uuid,
                    seriesTitle = canonicalMangaDexTitle ?: cleanTitle,
                    json = json,
                )
            }.getOrNull()?.let { mangaDexLinks += it }
        }

        if (mangaDexLinks.isEmpty() && cleanTitle.isNotEmpty()) {
            mangaDexLinks +=
                fetchMangaDexForumSearchThreads(
                    primaryTitle = canonicalMangaDexTitle ?: cleanTitle,
                    fallbackTitle = cleanTitle.takeIf { it != canonicalMangaDexTitle },
                    chapterNumber = null,
                    chapterLabel = null,
                    forSeries = true,
                )
        }

        return MangaDexProviderResult(mergeMangaDexLinks(mangaDexLinks), canonicalMangaDexTitle)
    }

    private suspend fun fetchAniListChapterProvider(
        request: ChapterDiscussionRequest,
        cleanTitle: String,
        chapterToken: String?,
        parsedChapterNumber: Float?,
    ): List<ChapterDiscussionLink> {
        val resolvedAniList =
            if (request.anilistMediaId != null && request.anilistMediaId > 0L) {
                AniListMediaMatch(id = request.anilistMediaId, malId = request.malMediaId)
            } else {
                resolveAniListMediaByTitle(cleanTitle)
            }
        val mediaId = resolvedAniList?.id?.takeIf { it > 0L } ?: return emptyList()
        return runNetworkCatching {
            val searchQuery = chapterToken?.let { "Chapter $it" }
            val payload =
                client
                    .newCall(buildAniListThreadRequest(mediaId, search = searchQuery))
                    .awaitSuccess()
                    .use { it.body.string() }
            parseAniListThreads(
                payload = payload,
                chapterNumber = parsedChapterNumber,
                strictChapterMatch = chapterToken != null,
                json = json,
            )
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchAniListSeriesProvider(
        request: SeriesDiscussionRequest,
        cleanTitle: String,
    ): AniListSeriesProviderResult {
        val resolvedAniList =
            if (request.anilistMediaId != null && request.anilistMediaId > 0L) {
                AniListMediaMatch(id = request.anilistMediaId, malId = request.malMediaId)
            } else {
                resolveAniListMediaByTitle(cleanTitle)
            }
        val mediaId = resolvedAniList?.id?.takeIf { it > 0L } ?: return AniListSeriesProviderResult(emptyList(), resolvedAniList)
        val links =
            runNetworkCatching {
                val payload =
                    client
                        .newCall(buildAniListThreadRequest(mediaId))
                        .awaitSuccess()
                        .use { it.body.string() }
                parseAniListThreads(payload, chapterNumber = null, json = json)
            }.getOrDefault(emptyList())
        return AniListSeriesProviderResult(links, resolvedAniList)
    }

    private suspend fun fetchMalChapterProvider(
        cleanTitle: String,
        chapterToken: String?,
        parsedChapterNumber: Float?,
    ): List<ChapterDiscussionLink> {
        if (cleanTitle.isEmpty() || malClientId.isBlank()) return emptyList()
        val matchResult = resolveMalMangaByTitleResult(cleanTitle)
        if (matchResult.exceptionOrNull()?.hasTransportFailure() == true) {
            return emptyList()
        }
        val malTitle = matchResult.getOrNull()?.title ?: cleanTitle
        return runNetworkCatching {
            val payload =
                client
                    .newCall(buildMalForumTopicsRequest(malTitle, parsedChapterNumber, malClientId))
                    .awaitSuccess()
                    .use { it.body.string() }
            parseMalForumTopics(
                payload = payload,
                chapterNumber = parsedChapterNumber,
                strictChapterMatch = chapterToken != null,
                json = json,
            )
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchMalSeriesProvider(cleanTitle: String): MalSeriesProviderResult {
        if (cleanTitle.isEmpty() || malClientId.isBlank()) return MalSeriesProviderResult(emptyList(), null)
        val matchResult = resolveMalMangaByTitleResult(cleanTitle)
        if (matchResult.exceptionOrNull()?.hasTransportFailure() == true) {
            return MalSeriesProviderResult(emptyList(), null)
        }
        val match = matchResult.getOrNull()
        val malTitle = match?.title ?: cleanTitle
        val links =
            runNetworkCatching {
                val payload =
                    client
                        .newCall(buildMalForumTopicsRequest(malTitle, chapterNumber = null, clientId = malClientId))
                        .awaitSuccess()
                        .use { it.body.string() }
                parseMalForumTopics(payload, chapterNumber = null, json = json)
            }.getOrDefault(emptyList())
        return MalSeriesProviderResult(links, match)
    }

    private suspend fun resolveMangaDexMangaByTitle(seriesTitle: String): MangaDexMangaMatch? {
        if (seriesTitle.isBlank()) return null
        return runNetworkCatching {
            val payload =
                client
                    .newCall(buildMangaDexMangaSearchRequest(seriesTitle, userAgent = mangaDexUserAgent))
                    .awaitSuccess()
                    .use { it.body.string() }
            parseMangaDexMangaSearchMatchDetails(payload, seriesTitle, json)
        }.getOrNull()
    }

    private suspend fun fetchMangaDexChapterThreadsByNumber(
        mangaUuid: String,
        chapterToken: String,
        seriesTitle: String,
    ): List<ChapterDiscussionLink> {
        val chapters =
            runNetworkCatching {
                val feedPayload =
                    client
                        .newCall(buildMangaDexChapterFeedRequest(mangaUuid, chapterToken, userAgent = mangaDexUserAgent))
                        .awaitSuccess()
                        .use { it.body.string() }
                parseMangaDexFeedChapters(feedPayload, json)
            }.getOrDefault(emptyList())
        if (chapters.isEmpty()) return emptyList()
        val chapterIds = chapters.map { it.uuid }
        val metaById = chapters.associateBy { it.uuid }
        return runNetworkCatching {
            val statsPayload =
                client
                    .newCall(buildMangaDexBatchChapterStatisticsRequest(chapterIds, userAgent = mangaDexUserAgent))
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
        primaryTitle: String,
        fallbackTitle: String?,
        chapterNumber: Float?,
        chapterLabel: String?,
        forSeries: Boolean,
    ): List<ChapterDiscussionLink> {
        val queries =
            buildList {
                if (primaryTitle.isNotBlank()) add(primaryTitle)
                val simplifiedPrimary = simplifySearchTitle(primaryTitle)
                if (simplifiedPrimary.isNotBlank() && simplifiedPrimary != primaryTitle) add(simplifiedPrimary)
                if (!fallbackTitle.isNullOrBlank() && fallbackTitle != primaryTitle) {
                    add(fallbackTitle)
                    val simplifiedFallback = simplifySearchTitle(fallbackTitle)
                    if (simplifiedFallback.isNotBlank() && simplifiedFallback != fallbackTitle) add(simplifiedFallback)
                }
            }.distinct()

        for (title in queries) {
            val found =
                try {
                    val req =
                        buildMangaDexForumSearchRequest(
                            seriesTitle = title,
                            chapterNumber = chapterNumber,
                            chapterLabel = chapterLabel,
                            userAgent = mangaDexUserAgent,
                        )
                    val html =
                        client
                            .newCall(req)
                            .awaitSuccess()
                            .use { it.body.string() }
                    parseMangaDexForumSearchHtml(
                        html = html,
                        chapterNumber = chapterNumber,
                        forSeries = forSeries,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    return emptyList()
                } catch (_: Exception) {
                    emptyList()
                }
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }

    private suspend fun resolveAniListMediaByTitle(seriesTitle: String): AniListMediaMatch? {
        if (seriesTitle.isBlank()) return null
        return runNetworkCatching {
            val payload =
                client
                    .newCall(buildAniListMediaSearchRequest(seriesTitle))
                    .awaitSuccess()
                    .use { it.body.string() }
            parseAniListMediaSearchMatch(payload, seriesTitle, json)
        }.getOrNull()
    }

    private suspend fun resolveMalMangaByTitleResult(seriesTitle: String): Result<MalMangaMatch?> {
        if (seriesTitle.isBlank() || malClientId.isBlank()) return Result.success(null)
        return runNetworkCatching {
            val payload =
                client
                    .newCall(buildMalMangaSearchRequest(seriesTitle, malClientId))
                    .awaitSuccess()
                    .use { it.body.string() }
            parseMalMangaSearchMatch(payload, seriesTitle, json)
        }
    }

    private suspend inline fun <T> runNetworkCatching(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    private fun Throwable.hasTransportFailure(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is IOException) return true
            current = current.cause
        }
        return false
    }

    companion object {
        const val REDDIT_SEARCH_BASE_URL = "https://www.reddit.com/r/manga/search/"
        const val ANILIST_GRAPHQL_URL = "https://graphql.anilist.co/"
        const val MAL_FORUM_TOPICS_URL = "https://api.myanimelist.net/v2/forum/topics"
        const val MAL_MANGA_SEARCH_URL = "https://api.myanimelist.net/v2/manga"
        const val MAL_MANGA_FORUM_BASE_URL = "https://myanimelist.net/forum/?mangaid="
        const val MAL_MANGA_SERIES_SUBBOARD_ID = 4
        const val MANGADEX_API_BASE_URL = "https://api.mangadex.org"
        const val MANGADEX_CHAPTER_STATS_URL = "https://api.mangadex.org/statistics/chapter"
        const val MANGADEX_MANGA_STATS_URL = "https://api.mangadex.org/statistics/manga"
        const val MANGADEX_FORUM_ORIGIN = "https://forums.mangadex.org"
        const val MANGADEX_FORUM_THREAD_BASE_URL = "https://forums.mangadex.org/threads/"
        const val MANGADEX_FORUM_SEARCH_BASE_URL = "https://forums.mangadex.org/search/search"
        const val MAL_CLIENT_ID_HEADER = "X-MAL-CLIENT-ID"
        const val DEFAULT_PROVIDER_TIMEOUT_MS = 10_000L

        // MangaDex POWBlock challenges browser UAs on API/forum endpoints ("if this isn't a browser, don't send a browser UA").
        val DEFAULT_MANGADEX_USER_AGENT: String = "AkaRead/${BuildConfig.VERSION_NAME} (Android)"

        private val REPLIES_COUNT_REGEX = Regex("""(?i)Replies:\s*([\d,]+)""")
        private val MANGADEX_THREAD_ID_REGEX = Regex("""/threads/(?:[^/]+\.)?(\d+)/?""")
        private val BARE_NUMBER_REGEX = Regex("""^\d+(?:\.\d+)?$""")
        private val CHAPTER_LABEL_NUMBER_REGEX = Regex("""(?i)(?:\b(?:ch(?:apter)?\.?|ep(?:isode)?\.?)|#)\s*(\d+(?:\.\d+)?)\b""")
        private val TRAILING_PARENS_REGEX = Regex("""\s*\([^)]*\)\s*$""")
        private val SURROUNDING_BRACKETS_REGEX = Regex("""^[\[\u3010]\s*(.+?)\s*[\]\u3011]$""")

        private const val MANGADEX_ALL_RATINGS_QUERY =
            "contentRating%5B%5D=safe&contentRating%5B%5D=suggestive&contentRating%5B%5D=erotica&contentRating%5B%5D=pornographic"

        private val DEFAULT_JSON = Json { ignoreUnknownKeys = true }

        private val UUID_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")

        private val MANGADEX_CHAPTER_URL_REGEX =
            Regex("""/chapter/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})""")

        private val MANGADEX_MANGA_URL_REGEX =
            Regex("""/(?:title|manga)/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})""")

        private const val ANILIST_MEDIA_SEARCH_QUERY =
            """
            query (${"$"}search: String) {
              Page(page: 1, perPage: 5) {
                media(search: ${"$"}search, type: MANGA, sort: [SEARCH_MATCH, POPULARITY_DESC]) {
                  id
                  idMal
                  popularity
                  title {
                    romaji
                    english
                  }
                }
              }
            }
            """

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

        private const val ANILIST_THREAD_SEARCH_QUERY =
            """
            query (${"$"}mediaId: Int, ${"$"}search: String, ${"$"}perPage: Int) {
              Page(page: 1, perPage: ${"$"}perPage) {
                threads(mediaCategoryId: ${"$"}mediaId, search: ${"$"}search, sort: SEARCH_MATCH) {
                  id
                  title
                  siteUrl
                  replyCount
                  createdAt
                }
              }
            }
            """

        data class MangaDexMangaMatch(
            val uuid: String,
            val canonicalTitle: String? = null,
        )

        data class MangaDexChapterMeta(
            val uuid: String,
            val translatedLanguage: String? = null,
            val title: String? = null,
        )

        data class AniListMediaMatch(
            val id: Long,
            val malId: Long? = null,
            val romajiTitle: String? = null,
        )

        data class MalMangaMatch(
            val id: Long,
            val title: String,
        )

        private fun mangaDexHeaders(userAgent: String): Headers =
            Headers.headersOf("User-Agent", userAgent.ifBlank { DEFAULT_MANGADEX_USER_AGENT })

        fun buildMangaDexForumSearchUrl(
            seriesTitle: String,
            chapterNumber: Float? = null,
            chapterLabel: String? = null,
        ): String {
            val sanitizedTitle = sanitizeSearchTerm(seriesTitle)
            val chapterToken = formatChapterToken(chapterNumber, chapterLabel)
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
            return "$MANGADEX_FORUM_SEARCH_BASE_URL?keywords=$encoded&c%5Btitle_only%5D=1"
        }

        fun buildMangaDexForumSearchRequest(
            seriesTitle: String,
            chapterNumber: Float? = null,
            chapterLabel: String? = null,
            userAgent: String = DEFAULT_MANGADEX_USER_AGENT,
        ): Request =
            GET(
                url = buildMangaDexForumSearchUrl(seriesTitle, chapterNumber, chapterLabel),
                headers = mangaDexHeaders(userAgent),
            )

        // Reddit blocks unauthenticated .json (403) and .rss (429); open search in browser using unquoted DISC terms.
        fun buildRedditSearchUrl(
            seriesTitle: String,
            chapterNumber: Float? = null,
            chapterLabel: String? = null,
        ): String {
            val simplifiedTitle = simplifySearchTitle(seriesTitle)
            val chapterToken = formatChapterToken(chapterNumber, chapterLabel)
            val rawQuery =
                buildString {
                    append("DISC")
                    if (simplifiedTitle.isNotEmpty()) {
                        append(' ')
                        append(simplifiedTitle)
                    }
                    if (!chapterToken.isNullOrEmpty()) {
                        append(' ')
                        append(chapterToken)
                    }
                }
            val encodedQuery = URLEncoder.encode(rawQuery, StandardCharsets.UTF_8.name())
            val sort = if (!chapterToken.isNullOrEmpty()) "relevance" else "new"
            return "$REDDIT_SEARCH_BASE_URL?q=$encodedQuery&restrict_sr=1&sort=$sort"
        }

        fun simplifySearchTitle(seriesTitle: String): String {
            var current = sanitizeSearchTerm(seriesTitle)
            if (current.isEmpty()) return ""
            SURROUNDING_BRACKETS_REGEX.matchEntire(current)?.let { match ->
                current = match.groupValues[1].trim()
            }
            val withoutParens = TRAILING_PARENS_REGEX.replace(current, "").trim()
            if (withoutParens.length >= 4) {
                current = withoutParens
            }
            val splitIndex =
                listOf(":", " — ", " – ", " - ")
                    .mapNotNull { sep -> current.indexOf(sep).takeIf { it >= 4 } }
                    .minOrNull()
            if (splitIndex != null) {
                current = current.substring(0, splitIndex).trim()
            }
            return current
        }

        fun buildAniListMediaSearchRequest(seriesTitle: String): Request {
            val payload =
                buildJsonObject {
                    put("query", ANILIST_MEDIA_SEARCH_QUERY.trimIndent())
                    putJsonObject("variables") {
                        put("search", seriesTitle.trim())
                    }
                }
            return POST(
                url = ANILIST_GRAPHQL_URL,
                body = payload.toString().toRequestBody(jsonMime),
            )
        }

        fun parseAniListMediaSearchMatch(
            payload: String,
            seriesTitle: String,
            json: Json = DEFAULT_JSON,
        ): AniListMediaMatch? {
            val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
            val mediaList =
                (root["data"] as? JsonObject)
                    ?.get("Page")
                    ?.let { it as? JsonObject }
                    ?.get("media")
                    ?.let { it as? JsonArray }
                    ?: return null
            val target = normalizeTitle(seriesTitle)
            val simpleTarget = normalizeTitle(simplifySearchTitle(seriesTitle))
            if (target.isEmpty()) return null

            data class Candidate(
                val match: AniListMediaMatch,
                val popularity: Int,
                val exact: Boolean,
                val related: Boolean,
            )

            val candidates =
                mediaList.mapNotNull { element ->
                    val obj = element as? JsonObject ?: return@mapNotNull null
                    val id = obj["id"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0L } ?: return@mapNotNull null
                    val malId = obj["idMal"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0L }
                    val popularity = obj["popularity"]?.jsonPrimitive?.intOrNull ?: 0
                    val titleObj = obj["title"] as? JsonObject
                    val romaji = titleObj?.get("romaji")?.jsonPrimitive?.contentOrNull?.trim()
                    val english = titleObj?.get("english")?.jsonPrimitive?.contentOrNull?.trim()
                    val titles = listOfNotNull(romaji, english)
                    val exact = titles.any { normalizeTitle(it) == target }
                    val related = exact || titles.any { titlesLooselyMatch(it, target, simpleTarget) }
                    Candidate(
                        match = AniListMediaMatch(id = id, malId = malId, romajiTitle = romaji),
                        popularity = popularity,
                        exact = exact,
                        related = related,
                    )
                }

            return candidates
                .filter { it.related }
                .sortedWith(compareByDescending<Candidate> { it.exact }.thenByDescending { it.popularity })
                .firstOrNull()
                ?.match
        }

        fun buildAniListThreadRequest(
            mediaId: Long,
            perPage: Int = 10,
            search: String? = null,
        ): Request {
            val cleanSearch = search?.trim()?.takeIf { it.isNotEmpty() }
            val payload =
                buildJsonObject {
                    put("query", (if (cleanSearch != null) ANILIST_THREAD_SEARCH_QUERY else ANILIST_THREAD_QUERY).trimIndent())
                    putJsonObject("variables") {
                        put("mediaId", mediaId)
                        put("perPage", perPage.coerceIn(1, 25))
                        if (cleanSearch != null) {
                            put("search", cleanSearch)
                        }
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
            strictChapterMatch: Boolean = false,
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
            val chapterRegex = buildChapterMatchRegex(chapterToken)
            return if (strictChapterMatch) {
                parsed.filter { chapterRegex.containsMatchIn(it.title) }
            } else {
                parsed.sortedByDescending { chapterRegex.containsMatchIn(it.title) }
            }
        }

        fun buildMalMangaSearchRequest(
            seriesTitle: String,
            clientId: String = MyAnimeListApi.CLIENT_ID,
            limit: Int = 5,
        ): Request {
            val encoded = URLEncoder.encode(seriesTitle.trim().take(64), StandardCharsets.UTF_8.name())
            val url = "$MAL_MANGA_SEARCH_URL?q=$encoded&limit=${limit.coerceIn(1, 10)}&fields=id,title,alternative_titles,num_list_users"
            return GET(
                url = url,
                headers = Headers.headersOf(MAL_CLIENT_ID_HEADER, clientId),
            )
        }

        fun parseMalMangaSearchMatch(
            payload: String,
            seriesTitle: String,
            json: Json = DEFAULT_JSON,
        ): MalMangaMatch? {
            val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
            val data = root["data"] as? JsonArray ?: return null
            val target = normalizeTitle(seriesTitle)
            val simpleTarget = normalizeTitle(simplifySearchTitle(seriesTitle))
            if (target.isEmpty()) return null

            data class Candidate(
                val match: MalMangaMatch,
                val users: Int,
                val exact: Boolean,
                val related: Boolean,
            )

            val candidates =
                data.mapNotNull { element ->
                    val node = (element as? JsonObject)?.get("node") as? JsonObject ?: return@mapNotNull null
                    val id = node["id"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0L } ?: return@mapNotNull null
                    val title = node["title"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val users = node["num_list_users"]?.jsonPrimitive?.intOrNull ?: 0
                    val altTitles = mutableListOf(title)
                    (node["alternative_titles"] as? JsonObject)?.let { alt ->
                        alt["en"]?.jsonPrimitive?.contentOrNull?.let(altTitles::add)
                        (alt["synonyms"] as? JsonArray)?.forEach { syn ->
                            syn.jsonPrimitive.contentOrNull?.let(altTitles::add)
                        }
                    }
                    val exact = altTitles.any { normalizeTitle(it) == target }
                    val related = exact || altTitles.any { titlesLooselyMatch(it, target, simpleTarget) }
                    Candidate(
                        match = MalMangaMatch(id = id, title = title),
                        users = users,
                        exact = exact,
                        related = related,
                    )
                }

            return candidates
                .filter { it.related }
                .sortedWith(compareByDescending<Candidate> { it.exact }.thenByDescending { it.users })
                .firstOrNull()
                ?.match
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
                        append(' ')
                        // MAL full-text search indexes 4+ char tokens; omitting "Chapter" ranks 4-digit chapters accurately.
                        if (chapterToken.length < 4) {
                            append("Chapter ")
                        }
                        append(chapterToken)
                    }
                }.trim().take(64)
            val encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
            val url =
                "$MAL_FORUM_TOPICS_URL?q=$encodedQuery&subboard_id=$MAL_MANGA_SERIES_SUBBOARD_ID&limit=${limit.coerceIn(1, 25)}"
            return GET(
                url = url,
                headers = Headers.headersOf(MAL_CLIENT_ID_HEADER, clientId),
            )
        }

        fun parseMalForumTopics(
            payload: String,
            chapterNumber: Float? = null,
            strictChapterMatch: Boolean = false,
            json: Json = DEFAULT_JSON,
        ): List<ChapterDiscussionLink> {
            val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return emptyList()
            val data = root["data"] as? JsonArray ?: return emptyList()
            val parsed =
                data.mapNotNull { element ->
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

            val chapterToken = formatChapterToken(chapterNumber, null) ?: return parsed
            val chapterRegex = buildChapterMatchRegex(chapterToken)
            return if (strictChapterMatch) {
                parsed.filter { chapterRegex.containsMatchIn(it.title) }
            } else {
                parsed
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
            userAgent: String = DEFAULT_MANGADEX_USER_AGENT,
        ): Request {
            val encoded = URLEncoder.encode(seriesTitle.trim(), StandardCharsets.UTF_8.name())
            return GET(
                url =
                    "$MANGADEX_API_BASE_URL/manga?title=$encoded&$MANGADEX_ALL_RATINGS_QUERY" +
                        "&order%5BfollowedCount%5D=desc&limit=${limit.coerceIn(1, 20)}",
                headers = mangaDexHeaders(userAgent),
            )
        }

        fun parseMangaDexMangaSearchMatch(
            payload: String,
            seriesTitle: String,
            json: Json = DEFAULT_JSON,
        ): String? = parseMangaDexMangaSearchMatchDetails(payload, seriesTitle, json)?.uuid

        fun parseMangaDexMangaSearchMatchDetails(
            payload: String,
            seriesTitle: String,
            json: Json = DEFAULT_JSON,
        ): MangaDexMangaMatch? {
            val root = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
            val data = root["data"] as? JsonArray ?: return null
            val target = normalizeTitle(seriesTitle)
            val simpleTarget = normalizeTitle(simplifySearchTitle(seriesTitle))
            if (target.isEmpty()) return null
            var looseMatch: MangaDexMangaMatch? = null
            for (element in data) {
                val obj = element as? JsonObject ?: continue
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { UUID_REGEX.matches(it) } ?: continue
                val attrs = obj["attributes"] as? JsonObject ?: continue
                val titleMap = attrs["title"] as? JsonObject
                val primaryTitle =
                    titleMap?.get("en")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                        ?: titleMap?.values?.firstNotNullOfOrNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
                val titles = mutableListOf<String>()
                titleMap?.values?.forEach { v ->
                    v.jsonPrimitive.contentOrNull?.let(titles::add)
                }
                (attrs["altTitles"] as? JsonArray)?.forEach { alt ->
                    (alt as? JsonObject)?.values?.forEach { v ->
                        v.jsonPrimitive.contentOrNull?.let(titles::add)
                    }
                }
                if (titles.any { normalizeTitle(it) == target }) {
                    return MangaDexMangaMatch(uuid = id, canonicalTitle = primaryTitle)
                }
                if (looseMatch == null && titles.any { titlesLooselyMatch(it, target, simpleTarget) }) {
                    looseMatch = MangaDexMangaMatch(uuid = id, canonicalTitle = primaryTitle)
                }
            }
            return looseMatch
        }

        fun buildMangaDexChapterFeedRequest(
            mangaUuid: String,
            chapterToken: String,
            limit: Int = 50,
            userAgent: String = DEFAULT_MANGADEX_USER_AGENT,
        ): Request {
            val encodedChapter = URLEncoder.encode(chapterToken.trim(), StandardCharsets.UTF_8.name())
            return GET(
                url =
                    "$MANGADEX_API_BASE_URL/chapter" +
                        "?manga=${mangaUuid.trim()}&chapter=$encodedChapter&$MANGADEX_ALL_RATINGS_QUERY" +
                        "&includeUnavailable=1&order%5BreadableAt%5D=desc&limit=${limit.coerceIn(1, 100)}",
                headers = mangaDexHeaders(userAgent),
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
            val chapterRegex = chapterToken?.let(::buildChapterMatchRegex)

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
                        forumHref.contains("series-discussions", ignoreCase = true) ||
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
                .distinctBy { canonicalDedupeKey(it) }
                .take(maxResults.coerceAtLeast(1))
        }

        fun buildMangaDexStatisticsRequest(
            chapterUuid: String,
            userAgent: String = DEFAULT_MANGADEX_USER_AGENT,
        ): Request =
            GET(
                url = "$MANGADEX_CHAPTER_STATS_URL/${chapterUuid.trim()}",
                headers = mangaDexHeaders(userAgent),
            )

        fun buildMangaDexBatchChapterStatisticsRequest(
            chapterUuids: List<String>,
            userAgent: String = DEFAULT_MANGADEX_USER_AGENT,
        ): Request {
            val query =
                chapterUuids
                    .map { it.trim() }
                    .filter { UUID_REGEX.matches(it) }
                    .distinct()
                    .joinToString("&") { "chapter%5B%5D=$it" }
            return GET(
                url = "$MANGADEX_CHAPTER_STATS_URL?$query",
                headers = mangaDexHeaders(userAgent),
            )
        }

        fun buildMangaDexMangaStatisticsRequest(
            mangaUuid: String,
            userAgent: String = DEFAULT_MANGADEX_USER_AGENT,
        ): Request =
            GET(
                url = "$MANGADEX_MANGA_STATS_URL/${mangaUuid.trim()}",
                headers = mangaDexHeaders(userAgent),
            )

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
                }.distinctBy { canonicalDedupeKey(it) }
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
            val trimmed = chapterLabel?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (BARE_NUMBER_REGEX.matches(trimmed)) return trimmed
            return CHAPTER_LABEL_NUMBER_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
        }

        private fun buildChapterMatchRegex(chapterToken: String): Regex =
            Regex("""(?i)\b(?:ch(?:apter)?\.?\s*)${Regex.escape(chapterToken)}\b""")

        private fun mergeMangaDexLinks(links: List<ChapterDiscussionLink>): List<ChapterDiscussionLink> =
            links
                .groupBy { canonicalDedupeKey(it) }
                .values
                .map { group ->
                    group.maxByOrNull { (it.replyCount ?: -1) * 10 + if (it.title.length > 20) 1 else 0 }
                        ?: group.first()
                }.sortedByDescending { it.replyCount ?: -1 }

        private fun canonicalDedupeKey(link: ChapterDiscussionLink): String {
            if (link.provider == DiscussionProvider.MANGADEX) {
                val threadId = MANGADEX_THREAD_ID_REGEX.find(link.url)?.groupValues?.getOrNull(1)
                if (threadId != null) return "mangadex:thread:$threadId"
            }
            return link.url
        }

        private fun titlesLooselyMatch(
            candidateTitle: String,
            targetNormalized: String,
            simpleTargetNormalized: String,
        ): Boolean {
            val cand = normalizeTitle(candidateTitle)
            if (cand.isEmpty()) return false
            if (cand == targetNormalized || cand == simpleTargetNormalized) return true
            if (simpleTargetNormalized.length >= 5 && (cand.contains(simpleTargetNormalized) || simpleTargetNormalized.contains(cand))) {
                return true
            }
            return false
        }

        private fun normalizeTitle(value: String): String =
            value
                .lowercase()
                .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                .trim()

        private fun sanitizeSearchTerm(value: String): String =
            value
                .replace('"', ' ')
                .replace('“', ' ')
                .replace('”', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
    }
}
