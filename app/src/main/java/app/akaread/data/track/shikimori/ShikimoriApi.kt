package app.akaread.data.track.shikimori

import androidx.core.net.toUri
import app.akaread.data.database.models.Track
import app.akaread.data.track.TrackManager
import app.akaread.data.track.auth.OAuthStateValidator
import app.akaread.data.track.model.TrackSearch
import eu.kanade.tachiyomi.network.DELETE
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.jsonMime
import eu.kanade.tachiyomi.network.parseAs
import app.akaread.util.system.withIOContext
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber

class ShikimoriApi(
    private val client: OkHttpClient,
    interceptor: ShikimoriInterceptor,
) {
    private val json: Json by fromAppGraph { it.json }

    private val authClient = client.newBuilder().addInterceptor(interceptor).build()

    suspend fun addLibManga(
        track: Track,
        user_id: String,
    ): Track =
        withIOContext {
            val payload =
                buildJsonObject {
                    putJsonObject("user_rate") {
                        put("user_id", user_id)
                        put("target_id", track.media_id)
                        put("target_type", "Manga")
                        put("chapters", track.last_chapter_read.toInt())
                        put("score", track.score.toInt())
                        put("status", track.toShikimoriStatus())
                    }
                }
            authClient
                .newCall(
                    POST(
                        "$apiUrl/v2/user_rates",
                        body = payload.toString().toRequestBody(jsonMime),
                    ),
                ).awaitSuccess()
                .close()
            track
        }

    suspend fun updateLibManga(
        track: Track,
        user_id: String,
    ): Track = addLibManga(track, user_id)

    suspend fun search(search: String): List<TrackSearch> =
        withIOContext {
            val url =
                "$apiUrl/mangas"
                    .toUri()
                    .buildUpon()
                    .appendQueryParameter("order", "popularity")
                    .appendQueryParameter("search", search)
                    .appendQueryParameter("limit", "20")
                    .build()
            with(json) {
                authClient
                    .newCall(GET(url.toString()))
                    .awaitSuccess()
                    .parseAs<JsonArray>()
                    .let { response ->
                        response.map {
                            jsonToSearch(it.jsonObject)
                        }
                    }
            }
        }

    suspend fun getMangaDetails(id: Int): TrackSearch? =
        withIOContext {
            val url =
                "$apiUrl/mangas"
                    .toUri()
                    .buildUpon()
                    .appendPath(id.toString())
                    .build()
            with(json) {
                try {
                    authClient
                        .newCall(GET(url.toString()))
                        .awaitSuccess()
                        .parseAs<JsonObject>()
                        .takeIf {
                            val kind = it["kind"]?.jsonPrimitive?.contentOrNull
                            kind != "light_novel" && kind != "novel"
                        }?.let(::jsonToSearch)
                } catch (e: HttpException) {
                    if (e.code == 404) null else throw e
                }
            }
        }

    suspend fun remove(
        track: Track,
        user_id: String,
    ): Boolean =
        withIOContext {
            try {
                val rates = getUserRates(track, user_id)
                val id =
                    rates
                        .lastOrNull()
                        ?.jsonObject
                        ?.get("id")
                        ?.jsonPrimitive
                        ?.contentOrNull
                        ?: return@withIOContext false
                val url = "$apiUrl/v2/user_rates/$id"
                authClient.newCall(DELETE(url)).awaitSuccess().close()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e)
                false
            }
        }

    private fun jsonToTrack(
        obj: JsonObject,
        mangas: JsonObject,
    ): Track =
        Track.create(TrackManager.SHIKIMORI).apply {
            title = mangas["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            media_id = obj["id"]!!.jsonPrimitive.long
            total_chapters = mangas["chapters"]?.jsonPrimitive?.intOrNull ?: 0
            last_chapter_read = obj["chapters"]?.jsonPrimitive?.floatOrNull ?: 0f
            score = (obj["score"]?.jsonPrimitive?.intOrNull ?: 0).toFloat()
            status = toTrackStatus(obj["status"]?.jsonPrimitive?.contentOrNull.orEmpty())
            tracking_url = baseUrl + mangas["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
        }

    private suspend fun getUserRates(
        track: Track,
        user_id: String,
    ): JsonArray {
        val url =
            "$apiUrl/v2/user_rates"
                .toUri()
                .buildUpon()
                .appendQueryParameter("user_id", user_id)
                .appendQueryParameter("target_id", track.media_id.toString())
                .appendQueryParameter("target_type", "Manga")
                .build()
        return with(json) {
            authClient
                .newCall(GET(url.toString()))
                .awaitSuccess()
                .parseAs()
        }
    }

    suspend fun findLibManga(
        track: Track,
        user_id: String,
    ): Track? =
        withIOContext {
            val urlMangas =
                "$apiUrl/mangas"
                    .toUri()
                    .buildUpon()
                    .appendPath(track.media_id.toString())
                    .build()
            val mangas =
                with(json) {
                    authClient
                        .newCall(GET(urlMangas.toString()))
                        .awaitSuccess()
                        .parseAs<JsonObject>()
                }

            val entry = getUserRates(track, user_id)
            if (entry.size > 1) {
                throw Exception("Too much mangas in response")
            }
            entry
                .map {
                    jsonToTrack(it.jsonObject, mangas)
                }.firstOrNull()
        }

    suspend fun getCurrentUser(): Int =
        withIOContext {
            with(json) {
                authClient
                    .newCall(GET("$apiUrl/users/whoami"))
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let {
                        it["id"]!!.jsonPrimitive.int
                    }
            }
        }

    suspend fun accessToken(code: String): OAuth =
        withIOContext {
            with(json) {
                client
                    .newCall(accessTokenRequest(code))
                    .awaitSuccess()
                    .parseAs()
            }
        }

    private fun accessTokenRequest(code: String) =
        POST(
            oauthUrl,
            body =
                FormBody
                    .Builder()
                    .add("grant_type", "authorization_code")
                    .add("client_id", clientId)
                    .add("client_secret", clientSecret)
                    .add("code", code)
                    .add("redirect_uri", redirectUrl)
                    .build(),
        )

    companion object {
        private const val clientId = "1aaf4cf232372708e98b5abc813d795b539c5a916dbbfe9ac61bf02a360832cc"
        private const val clientSecret = "229942c742dd4cde803125d17d64501d91c0b12e14cb1e5120184d77d67024c0"

        private const val baseUrl = "https://shikimori.one"
        private const val apiUrl = "$baseUrl/api"
        private const val oauthUrl = "$baseUrl/oauth/token"
        private const val loginUrl = "$baseUrl/oauth/authorize"

        private const val redirectUrl = "tachiyomi://shikimori-auth"
        private const val baseMangaUrl = "$apiUrl/mangas"

        fun mangaUrl(remoteId: Int): String = "$baseMangaUrl/$remoteId"

        internal fun jsonToSearch(obj: JsonObject): TrackSearch =
            TrackSearch.create(TrackManager.SHIKIMORI).apply {
                media_id = obj["id"]!!.jsonPrimitive.long
                title = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                total_chapters = obj["chapters"]?.jsonPrimitive?.intOrNull ?: 0
                val previewPath = (obj["image"] as? JsonObject)?.get("preview")?.jsonPrimitive?.contentOrNull
                cover_url = if (!previewPath.isNullOrEmpty()) baseUrl + previewPath else ""
                summary = ""
                tracking_url = baseUrl + obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                publishing_status = obj["status"]?.jsonPrimitive?.contentOrNull.orEmpty()
                publishing_type = obj["kind"]?.jsonPrimitive?.contentOrNull.orEmpty()
                start_date = obj["aired_on"]?.jsonPrimitive?.contentOrNull.orEmpty()
            }

        private val oauthState = OAuthStateValidator("shikimori")

        fun authUrl() =
            loginUrl
                .toUri()
                .buildUpon()
                .appendQueryParameter("client_id", clientId)
                .appendQueryParameter("redirect_uri", redirectUrl)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("state", oauthState.createState())
                .build()

        fun verifyOAuthState(state: String?): Boolean = oauthState.verify(state)

        fun refreshTokenRequest(token: String) =
            POST(
                oauthUrl,
                body =
                    FormBody
                        .Builder()
                        .add("grant_type", "refresh_token")
                        .add("client_id", clientId)
                        .add("client_secret", clientSecret)
                        .add("refresh_token", token)
                        .build(),
            )
    }
}
