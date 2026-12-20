package eu.kanade.tachiyomi.ui.source.browse.repos.compose

data class RepoItemUi(
    val repo: String,
    val title: String,
    val metadataName: String? = null,
    val discordUrl: String? = null,
    val iconUrl: String? = null,
    val badgeLabel: String? = null,
    val isCreate: Boolean = false,
)
