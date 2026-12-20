package app.akaread.data.track.kitsu

import androidx.core.net.toUri
import app.akaread.data.database.models.Track
import app.akaread.data.track.TrackManager
import app.akaread.data.track.model.TrackSearch
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.jsonMime
import eu.kanade.tachiyomi.network.parseAs
import app.akaread.util.system.withIOContext
import app.akaread.di.fromAppGraph
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.FormBody
import okhttp3.Headers.Companion.headersOf
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder

class KitsuApi(
    private val client: OkHttpClient,
    interceptor: KitsuInterceptor,
) {
    private val json: Json by fromAppGraph { it.json }

    private val authClient = client.newBuilder().addInterceptor(interceptor).build()

    suspend fun addLibManga(
        track: Track,
        userId: String,
    ): Track =
        withIOContext {
            val data =
                buildJsonObject {
                    putJsonObject("data") {
                        put("type", "libraryEntries")
                        putJsonObject("attributes") {
                            put("status", track.toKitsuStatus())
                            put("progress", track.last_chapter_read.toInt())
                            put("private", track.private)
                        }
                        putJsonObject("relationships") {
                            putJsonObject("user") {
                                putJsonObject("data") {
                                    put("id", userId)
                                    put("type", "users")
                                }
                            }
                            putJsonObject("media") {
                                putJsonObject("data") {
                                    put("id", track.media_id)
                                    put("type", "manga")
                                }
                            }
                        }
                    }
                }

            with(json) {
                authClient
                    .newCall(
                        POST(
                            "${baseUrl}library-entries",
                            headers =
                                headersOf(
                                    "Content-Type",
                                    "application/vnd.api+json",
                                ),
                            body =
                                data
                                    .toString()
                                    .toRequestBody("application/vnd.api+json".toMediaType()),
                        ),
                    ).awaitSuccess()
                    .parseAs<JsonObject>()
                    .let {
                        track.media_id = it["data"]!!.jsonObject["id"]!!.jsonPrimitive.long
                        track
                    }
            }
        }

    suspend fun updateLibManga(track: Track): Track =
        withIOContext {
            val data =
                buildJsonObject {
                    putJsonObject("data") {
                        put("type", "libraryEntries")
                        put("id", track.media_id)
                        putJsonObject("attributes") {
                            put("status", track.toKitsuStatus())
                            val chapterCount =
                                listOfNotNull(
                                    track.total_chapters.takeIf { it > 0 },
                                    track.last_chapter_read.toInt(),
                                )
                            put("progress", chapterCount.minOrNull())
                            put("ratingTwenty", track.toKitsuScore())
                            put("startedAt", KitsuDateHelper.convert(track.started_reading_date))
                            put("finishedAt", KitsuDateHelper.convert(track.finished_reading_date))
                            put("private", track.private)
                        }
                    }
                }

            with(json) {
                authClient
                    .newCall(
                        Request
                            .Builder()
                            .url("${baseUrl}library-entries/${track.media_id}")
                            .headers(
                                headersOf(
                                    "Content-Type",
                                    "application/vnd.api+json",
                                ),
                            ).patch(
                                data.toString().toRequestBody("application/vnd.api+json".toMediaType()),
                            ).build(),
                    ).awaitSuccess()
                    .parseAs<JsonObject>()
                    .let {
                        val manga = it["data"] as? JsonObject
                        val attrs = manga?.get("attributes") as? JsonObject
                        if (attrs != null) {
                            val startedAt = attrs["startedAt"]?.jsonPrimitive?.contentOrNull
                            val finishedAt = attrs["finishedAt"]?.jsonPrimitive?.contentOrNull
                            val startedDate = KitsuDateHelper.parse(startedAt)
                            if (track.started_reading_date <= 0L || startedDate > 0) {
                                track.started_reading_date = startedDate
                            }
                            val finishedDate = KitsuDateHelper.parse(finishedAt)
                            if (track.finished_reading_date <= 0L || finishedDate > 0) {
                                track.finished_reading_date = finishedDate
                            }
                        }
                        track
                    }
            }
        }

    suspend fun remove(track: Track): Boolean =
        withIOContext {
            val data =
                buildJsonObject {
                    putJsonObject("data") {
                        put("type", "libraryEntries")
                        put("id", track.media_id)
                    }
                }

            authClient
                .newCall(
                    Request
                        .Builder()
                        .url("${baseUrl}library-entries/${track.media_id}")
                        .headers(
                            headersOf(
                                "Content-Type",
                                "application/vnd.api+json",
                            ),
                        ).delete(data.toString().toRequestBody("application/vnd.api+json".toMediaType()))
                        .build(),
                ).awaitSuccess()
                .let {
                    true
                }
        }

    suspend fun search(query: String): List<TrackSearch> =
        withIOContext {
            with(json) {
                authClient
                    .newCall(GET(algoliaKeyUrl))
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let {
                        val key = it["media"]!!.jsonObject["key"]!!.jsonPrimitive.content
                        algoliaSearch(key, query)
                    }
            }
        }

    suspend fun getMangaDetails(search: String): TrackSearch? {
        if (search.isEmpty()) return null
        return if (search.all { it in '0'..'9' }) {
            val id = search.toLongOrNull()?.takeIf { it > 0L } ?: return null
            getMangaDetailsById(id)
        } else {
            getMangaDetailsBySlug(search)
        }
    }

    private suspend fun getMangaDetailsById(id: Long): TrackSearch? =
        withIOContext {
            with(json) {
                try {
                    authClient
                        .newCall(GET("${baseUrl}manga/$id"))
                        .awaitSuccess()
                        .parseAs<JsonObject>()
                        .let { response ->
                            (response["data"] as? JsonObject)?.let(::parseMangaDetails)
                        }
                } catch (e: HttpException) {
                    if (e.code == 404) null else throw e
                }
            }
        }

    private suspend fun getMangaDetailsBySlug(slug: String): TrackSearch? =
        withIOContext {
            val url =
                "${baseUrl}manga"
                    .toUri()
                    .buildUpon()
                    .appendQueryParameter("filter[slug]", slug)
                    .build()
            with(json) {
                try {
                    authClient
                        .newCall(GET(url.toString()))
                        .awaitSuccess()
                        .parseAs<JsonObject>()
                        .let { response ->
                            (response["data"] as? JsonArray)
                                ?.firstOrNull()
                                ?.let { it as? JsonObject }
                                ?.let(::parseMangaDetails)
                        }
                } catch (e: HttpException) {
                    if (e.code == 404) null else throw e
                }
            }
        }

    private suspend fun algoliaSearch(
        key: String,
        query: String,
    ): List<TrackSearch> =
        withIOContext {
            val jsonObject =
                buildJsonObject {
                    put("params", buildAlgoliaSearchParams(query))
                }
            with(json) {
                client
                    .newCall(
                        POST(
                            algoliaUrl,
                            headers =
                                headersOf(
                                    "X-Algolia-Application-Id",
                                    algoliaAppId,
                                    "X-Algolia-API-Key",
                                    key,
                                ),
                            body = jsonObject.toString().toRequestBody(jsonMime),
                        ),
                    ).awaitSuccess()
                    .parseAs<JsonObject>()
                    .let {
                        it["hits"]!!
                            .jsonArray
                            .map { KitsuSearchManga(it.jsonObject) }
                            .filter { it.subType != "novel" }
                            .map { it.toTrack() }
                    }
            }
        }

    suspend fun findLibManga(
        track: Track,
        userId: String,
    ): Track? =
        withIOContext {
            val url =
                "${baseUrl}library-entries"
                    .toUri()
                    .buildUpon()
                    .encodedQuery("filter[manga_id]=${track.media_id}&filter[user_id]=$userId")
                    .appendQueryParameter("include", "manga")
                    .build()
            with(json) {
                authClient
                    .newCall(GET(url.toString()))
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let {
                        val data = it["data"] as? JsonArray ?: return@let null
                        val entry = data.firstOrNull() as? JsonObject ?: return@let null
                        val manga = (it["included"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@let null
                        KitsuLibManga(entry, manga).toTrack()
                    }
            }
        }

    suspend fun getLibManga(track: Track): Track =
        withIOContext {
            val url =
                "${baseUrl}library-entries"
                    .toUri()
                    .buildUpon()
                    .encodedQuery("filter[id]=${track.media_id}")
                    .appendQueryParameter("include", "manga")
                    .build()
            with(json) {
                authClient
                    .newCall(GET(url.toString()))
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let {
                        val data = it["data"] as? JsonArray
                        val entry = data?.firstOrNull() as? JsonObject
                        val manga = (it["included"] as? JsonArray)?.firstOrNull() as? JsonObject
                        if (entry != null && manga != null) {
                            KitsuLibManga(entry, manga).toTrack()
                        } else {
                            throw Exception("Could not find manga")
                        }
                    }
            }
        }

    suspend fun login(
        username: String,
        password: String,
    ): OAuth =
        withIOContext {
            val formBody: RequestBody =
                FormBody
                    .Builder()
                    .add("username", username)
                    .add("password", password)
                    .add("grant_type", "password")
                    .add("client_id", clientId)
                    .add("client_secret", clientSecret)
                    .build()
            with(json) {
                client
                    .newCall(POST(loginUrl, body = formBody))
                    .awaitSuccess()
                    .parseAs()
            }
        }

    suspend fun getCurrentUser(): Pair<String, String?> = getCurrentUserProfile().let { (id, ratingSystem, _) -> id to ratingSystem }

    suspend fun getCurrentUserProfile(): Triple<String, String?, String> =
        withIOContext {
            val url =
                "${baseUrl}users"
                    .toUri()
                    .buildUpon()
                    .encodedQuery("filter[self]=true")
                    .build()
            with(json) {
                authClient
                    .newCall(GET(url.toString()))
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let {
                        val user = it["data"]!!.jsonArray[0].jsonObject
                        val id = user["id"]!!.jsonPrimitive.content
                        val attributes = user["attributes"] as? JsonObject
                        val ratingSystem =
                            attributes
                                ?.get("ratingSystem")
                                ?.jsonPrimitive
                                ?.contentOrNull
                        val displayName =
                            attributes
                                ?.get("name")
                                ?.jsonPrimitive
                                ?.contentOrNull
                                .orEmpty()
                        Triple(id, ratingSystem, displayName)
                    }
            }
        }

    companion object {
        private const val clientId =
            "dd031b32d2f56c990b1425efe6c42ad847e7fe3ab46bf1299f05ecd856bdb7dd"
        private const val clientSecret =
            "54d7307928f63414defd96399fc31ba847961ceaecef3a5fd93144e960c0e151"

        private const val baseUrl = "https://kitsu.io/api/edge/"
        private const val loginUrl = "https://kitsu.io/api/oauth/token"
        private const val baseMangaUrl = "https://kitsu.io/manga/"
        private const val algoliaKeyUrl = "https://kitsu.io/api/edge/algolia-keys/media/"

        private const val algoliaUrl =
            "https://AWQO5J657S-dsn.algolia.net/1/indexes/production_media/query/"
        private const val algoliaAppId = "AWQO5J657S"
        private const val algoliaFilter =
            "&facetFilters=%5B%22kind%3Amanga%22%5D&attributesToRetrieve=%5B%22synopsis%22%2C%22canonicalTitle%22%2C%22chapterCount%22%2C%22posterImage%22%2C%22startDate%22%2C%22subtype%22%2C%22endDate%22%2C%20%22id%22%5D"

        fun mangaUrl(remoteId: Long): String = baseMangaUrl + remoteId

        internal fun buildAlgoliaSearchParams(query: String): String =
            "query=${URLEncoder.encode(query, Charsets.UTF_8.name())}$algoliaFilter"

        internal fun parseMangaDetails(data: JsonObject): TrackSearch {
            val attributes = data["attributes"] as? JsonObject ?: JsonObject(emptyMap())
            val id = data["id"]!!.jsonPrimitive.long
            val endDate = attributes["endDate"]?.jsonPrimitive?.contentOrNull
            val posterOriginal =
                (attributes["posterImage"] as? JsonObject)
                    ?.get("original")
                    ?.jsonPrimitive
                    ?.contentOrNull
            return TrackSearch.create(TrackManager.KITSU).apply {
                media_id = id
                title = attributes["canonicalTitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
                total_chapters = attributes["chapterCount"]?.jsonPrimitive?.intOrNull ?: 0
                cover_url = posterOriginal.orEmpty()
                summary = attributes["synopsis"]?.jsonPrimitive?.contentOrNull.orEmpty()
                tracking_url = mangaUrl(id)
                publishing_status = if (endDate == null) "Publishing" else "Finished"
                publishing_type =
                    attributes["subtype"]?.jsonPrimitive?.contentOrNull
                        ?: attributes["mangaType"]?.jsonPrimitive?.contentOrNull
                        ?: ""
                start_date = attributes["startDate"]?.jsonPrimitive?.contentOrNull.orEmpty()
            }
        }

        fun refreshTokenRequest(token: String) =
            POST(
                loginUrl,
                body =
                    FormBody
                        .Builder()
                        .add("grant_type", "refresh_token")
                        .add("refresh_token", token)
                        .add("client_id", clientId)
                        .add("client_secret", clientSecret)
                        .build(),
            )
    }
}
