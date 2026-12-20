package app.akaread.extension.model

import kotlinx.serialization.Serializable

@Serializable
data class RepoMetadata(
    val name: String,
    val website: String,
    val discordUrl: String? = null,
    val iconUrl: String? = null,
    val badgeLabel: String = "",
    val signingKey: String = "",
)
