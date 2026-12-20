package app.akaread.data.track.hikka.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class HKOAuth(
    @SerialName("secret")
    val accessToken: String,
    val expiration: Long,
    val created: Long,
) {
    fun isExpired(nowSeconds: Long = System.currentTimeMillis() / 1000): Boolean =
        nowSeconds >= (expiration - EXPIRY_BUFFER_SECONDS)

    companion object {
        private const val EXPIRY_BUFFER_SECONDS = 5 * 60L
    }
}
