package app.akaread.data.track.myanimelist

import android.net.Uri
import androidx.core.net.toUri
import app.akaread.data.database.models.Track
import app.akaread.data.track.TrackManager
import app.akaread.data.track.auth.OAuthStateValidator
import app.akaread.data.track.model.TrackSearch
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import app.akaread.di.AppGraph
import app.akaread.util.PkceUtil
import app.akaread.util.system.withIOContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Locale

class MyAnimeListApi internal constructor(
    private val client: OkHttpClient,
    interceptor: Interceptor?,
    private val baseApiUrl: String,
    private val jsonProvider: () -> Json,
) {
    constructor(
        client: OkHttpClient,
        interceptor: MyAnimeListInterceptor,
    ) : this(
        client = client,
        interceptor = interceptor,
        baseApiUrl = BASE_API_URL,
        jsonProvider = { AppGraph.get().json },
    )

    private val authClient =
        client
            .newBuilder()
            .apply {
                if (interceptor != null) {
                    addInterceptor(interceptor)
                }
            }.build()
    private val json: Json by lazy { jsonProvider() }

    suspend fun getAccessToken(authCode: String): OAuth =
        withIOContext {
            val formBody: RequestBody =
                FormBody
                    .Builder()
                    .add("client_id", clientId)
                    .add("code", authCode)
                    .add("code_verifier", oauthState.consumeCodeVerifier())
                    .add("grant_type", "authorization_code")
                    .build()
            with(json) {
                client
                    .newCall(POST("$baseOAuthUrl/token", body = formBody))
                    .awaitSuccess()
                    .parseAs()
            }
        }

    suspend fun getCurrentUser(): String =
        withIOContext {
            val request =
                Request
                    .Builder()
                    .url("$baseApiUrl/users/@me")
                    .get()
                    .build()
            with(json) {
                authClient
                    .newCall(request)
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let { it["name"]!!.jsonPrimitive.content }
            }
        }

    suspend fun search(query: String): List<TrackSearch> =
        withIOContext {
            val url =
                "$baseApiUrl/manga"
                    .toHttpUrl()
                    .newBuilder()
                    // MAL API throws a 400 when the query is over 64 characters.
                    .addQueryParameter("q", query.take(64))
                    .addQueryParameter("nsfw", "true")
                    .addQueryParameter("fields", MANGA_DETAIL_FIELDS)
                    .build()
            with(json) {
                authClient
                    .newCall(GET(url.toString()))
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let {
                        val nodes = it["data"]!!.jsonArray.map { data -> data.jsonObject["node"]!!.jsonObject }
                        val resolved =
                            nodes.map { node ->
                                if (hasInlineMangaDetails(node)) {
                                    parseMangaDetails(node) to null
                                } else {
                                    val id = node["id"]!!.jsonPrimitive.int
                                    null to async { getMangaDetails(id) }
                                }
                            }
                        resolved
                            .map { (inline, deferred) -> inline ?: deferred!!.await() }
                            .filter { trackSearch -> !trackSearch.publishing_type.contains("novel") }
                    }
            }
        }

    suspend fun getMangaDetails(id: Int): TrackSearch =
        withIOContext {
            val url =
                "$baseApiUrl/manga"
                    .toHttpUrl()
                    .newBuilder()
                    .addPathSegment(id.toString())
                    .addQueryParameter("fields", MANGA_DETAIL_FIELDS)
                    .build()
            with(json) {
                authClient
                    .newCall(GET(url.toString()))
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let(::parseMangaDetails)
            }
        }

    suspend fun updateItem(track: Track): Track =
        withIOContext {
            val formBodyBuilder =
                FormBody
                    .Builder()
                    .add("status", track.toMyAnimeListStatus() ?: "reading")
                    .add("is_rereading", (track.status == MyAnimeList.REREADING).toString())
                    .add("score", track.score.toInt().toString())
                    .add("num_chapters_read", track.last_chapter_read.toInt().toString())
            convertToIsoDate(track.started_reading_date)?.let {
                formBodyBuilder.add("start_date", it)
            }
            convertToIsoDate(track.finished_reading_date)?.let {
                formBodyBuilder.add("finish_date", it)
            }

            val request =
                Request
                    .Builder()
                    .url(mangaStatusUrl(track.media_id))
                    .put(formBodyBuilder.build())
                    .build()
            with(json) {
                authClient
                    .newCall(request)
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let { parseMangaItem(it, track) }
            }
        }

    suspend fun findListItem(track: Track): Track? =
        withIOContext {
            val url =
                "$baseApiUrl/manga"
                    .toHttpUrl()
                    .newBuilder()
                    .addPathSegment(track.media_id.toString())
                    .addQueryParameter("fields", "num_chapters,my_list_status{start_date,finish_date}")
                    .build()
            with(json) {
                authClient
                    .newCall(GET(url.toString()))
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let { obj ->
                        track.total_chapters = obj["num_chapters"]?.jsonPrimitive?.intOrNull ?: 0
                        (obj["my_list_status"] as? JsonObject)?.let {
                            parseMangaItem(it, track)
                        }
                    }
            }
        }

    suspend fun findListItems(
        query: String,
        offset: Int = 0,
    ): List<TrackSearch> =
        withIOContext {
            val json = getListPage(offset)
            val obj = json.jsonObject

            val matchingNodes =
                obj["data"]!!
                    .jsonArray
                    .map { it.jsonObject["node"]!!.jsonObject }
                    .filter {
                        it["title"]!!.jsonPrimitive.content.contains(
                            query,
                            ignoreCase = true,
                        )
                    }
            val matches =
                matchingNodes
                    .map { node ->
                        if (hasInlineMangaDetails(node)) {
                            parseMangaDetails(node) to null
                        } else {
                            val id = node["id"]!!.jsonPrimitive.int
                            null to async { getMangaDetails(id) }
                        }
                    }.map { (inline, deferred) -> inline ?: deferred!!.await() }

            if (!obj["paging"]!!
                    .jsonObject["next"]
                    ?.jsonPrimitive
                    ?.contentOrNull
                    .isNullOrBlank()
            ) {
                matches + findListItems(query, offset + listPaginationAmount)
            } else {
                matches
            }
        }

    private suspend fun getListPage(offset: Int): JsonObject =
        withIOContext {
            val urlBuilder =
                "$baseApiUrl/users/@me/mangalist"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("fields", "list_status{start_date,finish_date},$MANGA_DETAIL_FIELDS")
                    .addQueryParameter("limit", listPaginationAmount.toString())
            if (offset > 0) {
                urlBuilder.addQueryParameter("offset", offset.toString())
            }

            val request =
                Request
                    .Builder()
                    .url(urlBuilder.build())
                    .get()
                    .build()
            with(json) {
                authClient
                    .newCall(request)
                    .awaitSuccess()
                    .parseAs()
            }
        }

    private fun mangaStatusUrl(id: Long) =
        "$baseApiUrl/manga"
            .toHttpUrl()
            .newBuilder()
            .addPathSegment(id.toString())
            .addPathSegment("my_list_status")
            .build()

    private fun parseMangaItem(
        response: JsonObject,
        track: Track,
    ): Track {
        return track.apply {
            val isRereading = response["is_rereading"]?.jsonPrimitive?.booleanOrNull ?: false
            val remoteStatus = response["status"]?.jsonPrimitive?.contentOrNull
            status = if (isRereading) MyAnimeList.REREADING else getStatus(remoteStatus.orEmpty())
            last_chapter_read = response["num_chapters_read"]?.jsonPrimitive?.floatOrNull ?: 0f
            score = (response["score"]?.jsonPrimitive?.intOrNull ?: 0).toFloat()
            val startedDate = parseDate(response["start_date"]?.jsonPrimitive?.contentOrNull.orEmpty())
            if (track.started_reading_date <= 0L || startedDate > 0) {
                track.started_reading_date = startedDate
            }
            val finishedDate = parseDate(response["finish_date"]?.jsonPrimitive?.contentOrNull.orEmpty())
            if (track.finished_reading_date <= 0L || finishedDate > 0) {
                track.finished_reading_date = finishedDate
            }
        }
    }

    private fun parseDate(isoDate: String): Long =
        try {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(isoDate)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }

    private fun convertToIsoDate(epochTime: Long): String? {
        if (epochTime <= 0L) {
            return ""
        }
        return try {
            val outputDf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            outputDf.format(epochTime)
        } catch (e: Exception) {
            null
        }
    }

    suspend fun remove(track: Track): Boolean =
        withIOContext {
            try {
                val request =
                    Request
                        .Builder()
                        .url(mangaStatusUrl(track.media_id))
                        .delete()
                        .build()
                authClient.newCall(request).awaitSuccess().close()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e)
                false
            }
        }

    companion object {
        // Registered under Saud-97's MAL account
        internal const val CLIENT_ID = "96b709ebf441e6daf9887156459ae568"
        private const val clientId = CLIENT_ID

        private const val baseOAuthUrl = "https://myanimelist.net/v1/oauth2"
        private const val BASE_API_URL = "https://api.myanimelist.net/v2"
        private const val MANGA_DETAIL_FIELDS = "id,title,synopsis,num_chapters,main_picture,status,media_type,start_date"

        private const val listPaginationAmount = 250

        private val oauthState = OAuthStateValidator("myanimelist")

        internal fun hasInlineMangaDetails(node: JsonObject): Boolean =
            "id" in node &&
                "title" in node &&
                "media_type" in node &&
                "status" in node

        internal fun parseMangaDetails(obj: JsonObject): TrackSearch =
            TrackSearch.create(TrackManager.MYANIMELIST).apply {
                media_id = obj["id"]!!.jsonPrimitive.long
                title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                summary = obj["synopsis"]?.jsonPrimitive?.contentOrNull.orEmpty()
                total_chapters = obj["num_chapters"]?.jsonPrimitive?.intOrNull ?: 0
                cover_url =
                    (obj["main_picture"] as? JsonObject)
                        ?.get("large")
                        ?.jsonPrimitive
                        ?.contentOrNull
                        .orEmpty()
                tracking_url = "https://myanimelist.net/manga/$media_id"
                publishing_status = obj["status"]?.jsonPrimitive?.contentOrNull?.replace("_", " ").orEmpty()
                publishing_type = obj["media_type"]?.jsonPrimitive?.contentOrNull?.replace("_", " ").orEmpty()
                start_date = obj["start_date"]?.jsonPrimitive?.contentOrNull.orEmpty()
            }

        fun authUrl(): Uri {
            val verifier = PkceUtil.generateCodeVerifier()
            val state = oauthState.createState(codeVerifier = verifier)
            return "$baseOAuthUrl/authorize"
                .toUri()
                .buildUpon()
                .appendQueryParameter("client_id", clientId)
                .appendQueryParameter("code_challenge", verifier)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("state", state)
                .build()
        }

        fun verifyOAuthState(state: String?): Boolean = oauthState.verify(state)

        fun mangaUrl(id: Long): Uri =
            "$BASE_API_URL/manga"
                .toUri()
                .buildUpon()
                .appendPath(id.toString())
                .appendPath("my_list_status")
                .build()

        fun refreshTokenRequest(oauth: OAuth): Request {
            val formBody: RequestBody =
                FormBody
                    .Builder()
                    .add("client_id", clientId)
                    .add("refresh_token", oauth.refresh_token)
                    .add("grant_type", "refresh_token")
                    .build()

            val headers =
                Headers
                    .Builder()
                    .add("Authorization", "Bearer ${oauth.access_token}")
                    .build()

            return POST("$baseOAuthUrl/token", body = formBody, headers = headers)
        }
    }
}
