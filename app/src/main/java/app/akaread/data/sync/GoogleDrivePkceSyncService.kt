package app.akaread.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import java.io.IOException
import java.security.SecureRandom

@Serializable
data class GoogleDriveTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresInSeconds: Long = 3600L,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("token_type") val tokenType: String = "Bearer",
    val scope: String? = null,
)

@Serializable
data class DriveFileEntry(
    val id: String,
    val name: String,
    @SerialName("modifiedTime") val modifiedTime: String? = null,
)

@Serializable
private data class DriveFileListResponse(
    val files: List<DriveFileEntry> = emptyList(),
)

data class SeriesDeltaFilenameInfo(
    val seriesHash: String,
    val deviceId: String,
)

class GoogleDrivePkceSyncService(
    baseClient: OkHttpClient,
    private val json: Json = DefaultJson,
) {
    private val client: OkHttpClient =
        baseClient
            .newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

    fun exchangeAuthorizationCode(
        clientId: String,
        redirectUri: String,
        authorizationCode: String,
        codeVerifier: String,
        tokenEndpoint: String = GOOGLE_TOKEN_ENDPOINT,
    ): GoogleDriveTokenResponse {
        val body =
            FormBody
                .Builder()
                .add("grant_type", "authorization_code")
                .add("client_id", clientId)
                .add("redirect_uri", redirectUri)
                .add("code", authorizationCode)
                .add("code_verifier", codeVerifier)
                .build()
        return executeTokenRequest(tokenEndpoint, body)
    }

    fun refreshAccessToken(
        clientId: String,
        refreshToken: String,
        tokenEndpoint: String = GOOGLE_TOKEN_ENDPOINT,
    ): GoogleDriveTokenResponse {
        val body =
            FormBody
                .Builder()
                .add("grant_type", "refresh_token")
                .add("client_id", clientId)
                .add("refresh_token", refreshToken)
                .build()
        return executeTokenRequest(tokenEndpoint, body)
    }

    fun listSeriesDeltas(
        accessToken: String,
        apiBaseUrl: String = GOOGLE_DRIVE_API_BASE,
    ): List<DriveFileEntry> {
        val url =
            apiBaseUrl
                .trimEnd('/')
                .toHttpUrl()
                .newBuilder()
                .addPathSegments("drive/v3/files")
                .addQueryParameter("q", "name contains '$DELTA_PREFIX' and name contains '$DELTA_EXTENSION' and trashed = false")
                .addQueryParameter("fields", "files(id,name,modifiedTime)")
                .build()
        val request =
            Request
                .Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
        return client.newCall(request).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            if (!response.isSuccessful) {
                throw IOException("Google Drive file list failed with HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            json.decodeFromString(DriveFileListResponse.serializer(), body).files
        }
    }

    fun uploadSeriesDelta(
        accessToken: String,
        filename: String,
        payload: ByteArray,
        existingFileId: String? = null,
        uploadBaseUrl: String = GOOGLE_DRIVE_UPLOAD_BASE,
    ): DriveFileEntry {
        val isCreate = existingFileId.isNullOrBlank()
        val builder =
            uploadBaseUrl
                .trimEnd('/')
                .toHttpUrl()
                .newBuilder()
                .addPathSegments("upload/drive/v3/files")
        if (!isCreate) {
            builder.addPathSegment(existingFileId!!)
        }
        val url =
            builder
                .addQueryParameter("uploadType", if (isCreate) "multipart" else "media")
                .build()
        val requestBody =
            if (isCreate) {
                val metadataJson =
                    buildJsonObject {
                        put("name", filename)
                        put("mimeType", "application/octet-stream")
                    }.toString()
                MultipartBody
                    .Builder()
                    .setType(MEDIA_TYPE_MULTIPART_RELATED)
                    .addPart(metadataJson.toRequestBody(MEDIA_TYPE_JSON))
                    .addPart(payload.toRequestBody(MEDIA_TYPE_OCTET_STREAM))
                    .build()
            } else {
                payload.toRequestBody(MEDIA_TYPE_OCTET_STREAM)
            }
        val request =
            Request
                .Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .apply {
                    if (isCreate) post(requestBody) else patch(requestBody)
                }.build()
        return client.newCall(request).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            if (!response.isSuccessful) {
                throw IOException("Google Drive delta upload failed with HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            json.decodeFromString(DriveFileEntry.serializer(), body)
        }
    }

    fun downloadFile(
        accessToken: String,
        fileId: String,
        apiBaseUrl: String = GOOGLE_DRIVE_API_BASE,
    ): ByteArray {
        val url =
            apiBaseUrl
                .trimEnd('/')
                .toHttpUrl()
                .newBuilder()
                .addPathSegments("drive/v3/files")
                .addPathSegment(fileId)
                .addQueryParameter("alt", "media")
                .build()
        val request =
            Request
                .Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
        return client.newCall(request).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            if (!response.isSuccessful) {
                throw IOException("Google Drive download failed with HTTP ${response.code}")
            }
            response.body?.bytes() ?: byteArrayOf()
        }
    }

    private fun executeTokenRequest(
        tokenEndpoint: String,
        body: FormBody,
    ): GoogleDriveTokenResponse {
        val request =
            Request
                .Builder()
                .url(tokenEndpoint)
                .post(body)
                .build()
        return client.newCall(request).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            if (!response.isSuccessful) {
                throw IOException("Google OAuth token request failed with HTTP ${response.code}")
            }
            val raw = response.body?.string().orEmpty()
            json.decodeFromString(GoogleDriveTokenResponse.serializer(), raw)
        }
    }

    private fun rejectRedirects(
        statusCode: Int,
        location: String?,
    ) {
        if (statusCode in 300..399) {
            throw SyncRedirectRejectedException(statusCode, location)
        }
    }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val GOOGLE_AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        const val GOOGLE_TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        const val GOOGLE_DRIVE_API_BASE = "https://www.googleapis.com"
        const val GOOGLE_DRIVE_UPLOAD_BASE = "https://www.googleapis.com"
        const val CODE_CHALLENGE_METHOD_S256 = "S256"

        private const val DELTA_PREFIX = "series_"
        private const val DELTA_EXTENSION = ".akabk"
        private const val VERIFIER_RANDOM_BYTES = 64
        private val DEVICE_ID_SAFE_REGEX = Regex("[^a-zA-Z0-9_-]")
        private val DELTA_FILENAME_REGEX = Regex("^series_([0-9a-f]{16})_([a-zA-Z0-9_-]+)\\.akabk$")
        private val MEDIA_TYPE_OCTET_STREAM = "application/octet-stream".toMediaType()
        private val MEDIA_TYPE_JSON = "application/json; charset=utf-8".toMediaType()
        private val MEDIA_TYPE_MULTIPART_RELATED = "multipart/related".toMediaType()
        private val DefaultJson =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        fun generateCodeVerifier(random: SecureRandom = SecureRandom()): String {
            val bytes = ByteArray(VERIFIER_RANDOM_BYTES).also(random::nextBytes)
            return bytes.toByteString().base64Url().trimEnd('=')
        }

        fun deriveCodeChallenge(codeVerifier: String): String {
            require(codeVerifier.length in 43..128) {
                "RFC 7636 code_verifier length must be in 43..128 characters"
            }
            return codeVerifier.encodeUtf8().sha256().base64Url().trimEnd('=')
        }

        fun buildAuthorizationUrl(
            clientId: String,
            redirectUri: String,
            codeChallenge: String,
            state: String,
            authEndpoint: String = GOOGLE_AUTH_ENDPOINT,
        ): String =
            authEndpoint
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("response_type", "code")
                .addQueryParameter("client_id", clientId)
                .addQueryParameter("redirect_uri", redirectUri)
                .addQueryParameter("scope", DRIVE_FILE_SCOPE)
                .addQueryParameter("code_challenge", codeChallenge)
                .addQueryParameter("code_challenge_method", CODE_CHALLENGE_METHOD_S256)
                .addQueryParameter("state", state)
                .addQueryParameter("access_type", "offline")
                .build()
                .toString()

        fun seriesDeltaFilename(
            sourceId: Long,
            mangaUrl: String,
            deviceId: String,
        ): String {
            val seriesHash = "$sourceId:$mangaUrl".encodeUtf8().sha256().hex().take(16)
            val sanitizedDevice =
                deviceId
                    .trim()
                    .replace(DEVICE_ID_SAFE_REGEX, "_")
                    .trim('_')
                    .take(32)
                    .ifBlank { "device" }
            return "$DELTA_PREFIX${seriesHash}_$sanitizedDevice$DELTA_EXTENSION"
        }

        fun parseSeriesDeltaFilename(filename: String): SeriesDeltaFilenameInfo? {
            val match = DELTA_FILENAME_REGEX.matchEntire(filename) ?: return null
            return SeriesDeltaFilenameInfo(
                seriesHash = match.groupValues[1],
                deviceId = match.groupValues[2],
            )
        }
    }
}
