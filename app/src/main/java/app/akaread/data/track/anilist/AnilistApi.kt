package app.akaread.data.track.anilist

import androidx.core.net.toUri
import app.akaread.data.database.models.Track
import app.akaread.data.track.auth.OAuthStateValidator
import app.akaread.data.track.model.TrackSearch
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.interceptor.rateLimit
import eu.kanade.tachiyomi.network.jsonMime
import eu.kanade.tachiyomi.network.parseAs
import app.akaread.util.system.withIOContext
import app.akaread.di.fromAppGraph
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes

class AnilistApi(
    val client: OkHttpClient,
    interceptor: AnilistInterceptor,
) {
    private val json: Json by fromAppGraph { it.json }

    private val authClient =
        client
            .newBuilder()
            .addInterceptor(interceptor)
            .rateLimit(permits = 85, period = 1.minutes)
            .build()

    suspend fun addLibManga(track: Track): Track =
        withIOContext {
            val payload =
                buildJsonObject {
                    put("query", addToLibraryQuery())
                    putJsonObject("variables") {
                        put("mangaId", track.media_id)
                        put("progress", track.last_chapter_read.toInt())
                        put("status", track.toAnilistStatus())
                        put("private", track.private)
                        createDate(track.started_reading_date)?.let { date ->
                            put("startedAt", Json.encodeToJsonElement(date))
                        }
                        createDate(track.finished_reading_date)?.let { date ->
                            put("completedAt", Json.encodeToJsonElement(date))
                        }
                    }
                }
            with(json) {
                authClient
                    .newCall(POST(apiUrl, body = payload.toString().toRequestBody(jsonMime)))
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let {
                        track.library_id =
                            it["data"]!!
                                .jsonObject["SaveMediaListEntry"]!!
                                .jsonObject["id"]!!
                                .jsonPrimitive.long
                        track
                    }
            }
        }

    suspend fun updateLibraryManga(track: Track): Track =
        withIOContext {
            val payload =
                buildJsonObject {
                    put("query", updateInLibraryQuery())
                    putJsonObject("variables") {
                        put("listId", track.library_id)
                        put("progress", track.last_chapter_read.toInt())
                        put("status", track.toAnilistStatus())
                        put("score", track.score.toInt())
                        put("private", track.private)
                        createDate(track.started_reading_date)?.let { date ->
                            put("startedAt", Json.encodeToJsonElement(date))
                        }
                        createDate(track.finished_reading_date)?.let { date ->
                            put("completedAt", Json.encodeToJsonElement(date))
                        }
                    }
                }
            with(json) {
                authClient
                    .newCall(POST(apiUrl, body = payload.toString().toRequestBody(jsonMime)))
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let { response ->
                        val media = response["data"]!!.jsonObject["SaveMediaListEntry"]!!.jsonObject
                        val startedDate = parseDate(media, "startedAt")
                        if (track.started_reading_date <= 0L || startedDate > 0) {
                            track.started_reading_date = startedDate
                        }
                        val finishedDate = parseDate(media, "completedAt")
                        if (track.finished_reading_date <= 0L || finishedDate > 0) {
                            track.finished_reading_date = finishedDate
                        }
                        track
                    }
            }
        }

    suspend fun search(search: String): List<TrackSearch> =
        withIOContext {
            val payload =
                buildJsonObject {
                    put("query", searchQuery())
                    putJsonObject("variables") {
                        put("query", search)
                    }
                }
            with(json) {
                authClient
                    .newCall(POST(apiUrl, body = payload.toString().toRequestBody(jsonMime)))
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let(::parseSearchResponse)
            }
        }

    suspend fun getMangaDetails(id: Int): TrackSearch? =
        withIOContext {
            val payload =
                buildJsonObject {
                    put("query", mangaDetailsQuery())
                    putJsonObject("variables") {
                        put("id", id)
                    }
                }
            with(json) {
                try {
                    authClient
                        .newCall(POST(apiUrl, body = payload.toString().toRequestBody(jsonMime)))
                        .awaitSuccess()
                        .parseAs<JsonObject>()
                        .let { parseSearchResponse(it).firstOrNull() }
                } catch (e: HttpException) {
                    if (e.code == 404) null else throw e
                }
            }
        }

    suspend fun findLibManga(
        track: Track,
        userid: Int,
    ): Track? =
        withIOContext {
            val payload =
                buildJsonObject {
                    put("query", findLibraryMangaQuery())
                    putJsonObject("variables") {
                        put("id", userid)
                        put("manga_id", track.media_id)
                    }
                }
            with(json) {
                authClient
                    .newCall(POST(apiUrl, body = payload.toString().toRequestBody(jsonMime)))
                    .awaitSuccess()
                    .parseAs<JsonObject>()
                    .let { response ->
                        val data = response["data"]!!.jsonObject
                        val page = data["Page"]!!.jsonObject
                        val media = page["mediaList"]!!.jsonArray
                        val entries = media.map { jsonToALUserManga(it.jsonObject) }
                        entries.firstOrNull()?.toTrack()
                    }
            }
        }

    suspend fun getLibManga(
        track: Track,
        userid: Int,
    ): Track = findLibManga(track, userid) ?: throw Exception("Could not find manga")

    suspend fun remove(track: Track): Boolean =
        withIOContext {
            val payload =
                buildJsonObject {
                    put("query", deleteFromLibraryQuery())
                    putJsonObject("variables") {
                        put("listId", track.library_id)
                    }
                }
            authClient
                .newCall(POST(apiUrl, body = payload.toString().toRequestBody(jsonMime)))
                .awaitSuccess()
                .use { it.isSuccessful }
        }

    fun createOAuth(token: String): OAuth {
        val yearToMS = TimeUnit.DAYS.toMillis(365)
        return OAuth(token, "Bearer", System.currentTimeMillis() + yearToMS, yearToMS)
    }

    suspend fun getCurrentUser(): Pair<Int, String> = getCurrentUserProfile().let { (id, scoreFormat, _) -> id to scoreFormat }

    suspend fun getCurrentUserProfile(): Triple<Int, String, String> =
        withIOContext {
            val payload =
                buildJsonObject {
                    put("query", currentUserQuery())
                }
            with(json) {
                authClient
                    .newCall(
                        POST(
                            apiUrl,
                            body = payload.toString().toRequestBody(jsonMime),
                        ),
                    ).awaitSuccess()
                    .parseAs<JsonObject>()
                    .let {
                        val data = it["data"]!!.jsonObject
                        val viewer = data["Viewer"]!!.jsonObject
                        Triple(
                            viewer["id"]!!.jsonPrimitive.int,
                            viewer["mediaListOptions"]!!.jsonObject["scoreFormat"]!!.jsonPrimitive.content,
                            viewer["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        )
                    }
            }
        }

    private fun jsonToALUserManga(struct: JsonObject): ALUserManga =
        ALUserManga(
            struct["id"]!!.jsonPrimitive.long,
            struct["status"]!!.jsonPrimitive.content,
            struct["scoreRaw"]?.jsonPrimitive?.floatOrNull?.toInt() ?: 0,
            struct["progress"]?.jsonPrimitive?.intOrNull ?: 0,
            parseDate(struct, "startedAt"),
            parseDate(struct, "completedAt"),
            struct["private"]?.jsonPrimitive?.booleanOrNull ?: false,
            jsonToALManga(struct["media"]!!.jsonObject),
        )

    private fun createDate(dateValue: Long): AniListDate? {
        if (dateValue == -1L) return AniListDate()
        if (dateValue == 0L) return null
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = dateValue
        return calendar.toAniList()
    }

    private fun Calendar.toAniList(): AniListDate = AniListDate(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))

    @Serializable
    private data class AniListDate(
        val year: Int? = null,
        val month: Int? = null,
        val day: Int? = null,
    )

    companion object {
        private const val clientId = "47403"
        private const val apiUrl = "https://graphql.anilist.co/"
        private const val baseUrl = "https://anilist.co/api/v2/"
        private const val baseMangaUrl = "https://anilist.co/manga/"

        fun mangaUrl(mediaId: Long): String = baseMangaUrl + mediaId

        internal fun parseSearchResponse(response: JsonObject): List<TrackSearch> {
            val data = response["data"] as? JsonObject ?: return emptyList()
            val page = data["Page"] as? JsonObject ?: return emptyList()
            val media = page["media"] as? JsonArray ?: return emptyList()
            return media.map { jsonToALManga(it.jsonObject).toTrack() }
        }

        private fun jsonToALManga(struct: JsonObject): ALManga =
            ALManga(
                struct["id"]!!.jsonPrimitive.long,
                (struct["title"] as? JsonObject)?.get("userPreferred")?.jsonPrimitive?.contentOrNull.orEmpty(),
                (struct["coverImage"] as? JsonObject)?.get("large")?.jsonPrimitive?.contentOrNull.orEmpty(),
                struct["description"]?.jsonPrimitive?.contentOrNull,
                struct["format"]?.jsonPrimitive?.contentOrNull?.replace("_", "-").orEmpty(),
                struct["status"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                parseDate(struct, "startDate"),
                struct["chapters"]?.jsonPrimitive?.intOrNull ?: 0,
            )

        private fun parseDate(
            struct: JsonObject,
            dateKey: String,
        ): Long =
            try {
                val dateObj = struct[dateKey] as? JsonObject ?: return 0L
                val year = dateObj["year"]?.jsonPrimitive?.intOrNull ?: return 0L
                val month = (dateObj["month"]?.jsonPrimitive?.intOrNull ?: return 0L) - 1
                val day = dateObj["day"]?.jsonPrimitive?.intOrNull ?: return 0L
                val date = Calendar.getInstance()
                date.set(year, month, day)
                date.timeInMillis
            } catch (_: Exception) {
                0L
            }

        private val oauthState = OAuthStateValidator("anilist")

        fun authUrl() =
            "${baseUrl.toUri()}oauth/authorize"
                .toUri()
                .buildUpon()
                .appendQueryParameter("client_id", clientId)
                .appendQueryParameter("response_type", "token")
                .appendQueryParameter("state", oauthState.createState())
                .build()!!

        fun verifyOAuthState(state: String?): Boolean = oauthState.verify(state)

        fun addToLibraryQuery() =
            """
            |mutation AddManga(${'$'}mangaId: Int, ${'$'}progress: Int, ${'$'}status: MediaListStatus, ${'$'}private: Boolean, ${'$'}startedAt: FuzzyDateInput, ${'$'}completedAt: FuzzyDateInput) {
                |SaveMediaListEntry (mediaId: ${'$'}mangaId, progress: ${'$'}progress, status: ${'$'}status, private: ${'$'}private, startedAt: ${'$'}startedAt, completedAt: ${'$'}completedAt) {
                |   id
                |   status
                |}
            |}
            |
            """.trimMargin()

        fun deleteFromLibraryQuery() =
            """
                |mutation DeleteManga(${'$'}listId: Int) {
                |DeleteMediaListEntry (id: ${'$'}listId) {
                    |deleted

                |}
            |}
            """.trimMargin()

        fun updateInLibraryQuery() =
            """
            |mutation UpdateManga(${'$'}listId: Int, ${'$'}progress: Int, ${'$'}status: MediaListStatus, ${'$'}score: Int, ${'$'}private: Boolean, ${'$'}startedAt: FuzzyDateInput, ${'$'}completedAt: FuzzyDateInput) {
                |SaveMediaListEntry (id: ${'$'}listId, progress: ${'$'}progress, status: ${'$'}status, scoreRaw: ${'$'}score, private: ${'$'}private, startedAt: ${'$'}startedAt, completedAt: ${'$'}completedAt) {
                    |id
                    |status
                    |progress
                    |startedAt {
                        |year
                        |month
                        |day
                    |}
                    |completedAt {
                        |year
                        |month
                        |day
                    |}
                |}
            |}
            |
            """.trimMargin()

        fun searchQuery() =
            """
            |query Search(${'$'}query: String) {
                |Page (perPage: 50) {
                    |media(search: ${'$'}query, type: MANGA, format_not_in: [NOVEL]) {
                        |id
                        |title {
                            |userPreferred
                        |}
                        |coverImage {
                            |large
                        |}
                        |format
                        |status
                        |chapters
                        |description
                        |startDate {
                            |year
                            |month
                            |day
                        |}
                    |}
                |}
            |}
            |
            """.trimMargin()

        fun mangaDetailsQuery() =
            """
            |query (${'$'}id: Int!) {
                |Page (perPage: 1) {
                    |media(id: ${'$'}id, type: MANGA, format_not_in: [NOVEL]) {
                        |id
                        |title {
                            |userPreferred
                        |}
                        |coverImage {
                            |large
                        |}
                        |format
                        |status
                        |chapters
                        |description
                        |startDate {
                            |year
                            |month
                            |day
                        |}
                    |}
                |}
            |}
            |
            """.trimMargin()

        fun findLibraryMangaQuery() =
            """
            |query (${'$'}id: Int!, ${'$'}manga_id: Int!) {
                |Page {
                    |mediaList(userId: ${'$'}id, type: MANGA, mediaId: ${'$'}manga_id) {
                        |id
                        |status
                        |scoreRaw: score(format: POINT_100)
                        |progress
                        |private
                        |startedAt {
                            |year
                            |month
                            |day
                        |}
                        |completedAt {
                            |year
                            |month
                            |day
                        |}
                        |media {
                            |id
                            |title {
                                |userPreferred
                            |}
                            |coverImage {
                                |large
                            |}
                            |format
                            |status
                            |chapters
                            |description
                            |startDate {
                                |year
                                |month
                                |day
                            |}
                        |}
                    |}
                |}
            |}
            |
            """.trimMargin()

        fun currentUserQuery() =
            """
            |query User {
                |Viewer {
                    |id
                    |name
                    |mediaListOptions {
                        |scoreFormat
                    |}
                |}
            |}
            |
            """.trimMargin()
    }
}
