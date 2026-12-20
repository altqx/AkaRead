package app.akaread.data.track.mangabaka.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MangaBakaOAuth(
    @SerialName("access_token")
    val accessToken: String,
    @SerialName("refresh_token")
    val refreshToken: String,
    @SerialName("expires_in")
    val expiresIn: Long,
    @SerialName("expires_at")
    val expiresAt: Long,
    @SerialName("token_type")
    val tokenType: String,
    val scope: String,
) {
    fun isExpired(nowSeconds: Long = System.currentTimeMillis() / 1000): Boolean =
        nowSeconds + EXPIRY_BUFFER_SECONDS > expiresAt

    companion object {
        private const val EXPIRY_BUFFER_SECONDS = 60L
    }
}
