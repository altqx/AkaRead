package app.akaread.data.track.bangumi

import kotlinx.serialization.Serializable

@Serializable
data class OAuth(
    val access_token: String,
    val token_type: String,
    val created_at: Long = System.currentTimeMillis() / 1000,
    val expires_in: Long,
    val refresh_token: String?,
    val user_id: Long?,
) {
    fun isExpired(nowSeconds: Long = System.currentTimeMillis() / 1000): Boolean =
        nowSeconds > (created_at + expires_in - 3600)
}
