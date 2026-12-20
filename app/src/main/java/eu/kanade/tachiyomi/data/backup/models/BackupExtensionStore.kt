package eu.kanade.tachiyomi.data.backup.models

import eu.kanade.tachiyomi.extension.model.RepoMetadata
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
data class BackupExtensionStore(
    @ProtoNumber(1) var indexUrl: String,
    @ProtoNumber(2) var name: String = "",
    @ProtoNumber(3) var badgeLabel: String? = null,
    @ProtoNumber(4) var contactWebsite: String = "",
    @ProtoNumber(5) var signingKey: String = "",
    @ProtoNumber(6) var contactDiscord: String? = null,
    @ProtoNumber(7) var isLegacy: Boolean? = null,
    @ProtoNumber(8) var extensionListUrl: String? = null,
    @ProtoNumber(9) var iconUrl: String? = null,
) {
    fun toRepoMetadata(): RepoMetadata? {
        val cleanName = name.trim()
        val cleanWebsite = contactWebsite.trim()
        if (cleanName.isBlank() || cleanWebsite.isBlank()) return null
        return RepoMetadata(
            name = cleanName,
            website = cleanWebsite,
            discordUrl = contactDiscord?.takeIf { it.isNotBlank() },
            iconUrl = iconUrl?.takeIf { it.isNotBlank() },
            badgeLabel = badgeLabel.orEmpty(),
            signingKey = signingKey,
        )
    }

    companion object {
        fun fromRepo(
            indexUrl: String,
            metadata: RepoMetadata?,
        ): BackupExtensionStore =
            BackupExtensionStore(
                indexUrl = indexUrl,
                name = metadata?.name.orEmpty(),
                badgeLabel = metadata?.badgeLabel?.takeIf { it.isNotBlank() },
                contactWebsite = metadata?.website.orEmpty(),
                signingKey = metadata?.signingKey.orEmpty(),
                contactDiscord = metadata?.discordUrl?.takeIf { it.isNotBlank() },
                isLegacy = null,
                extensionListUrl = null,
                iconUrl = metadata?.iconUrl?.takeIf { it.isNotBlank() },
            )
    }
}
