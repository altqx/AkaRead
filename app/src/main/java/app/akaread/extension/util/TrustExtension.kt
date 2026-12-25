package app.akaread.extension.util

import android.content.pm.PackageInfo
import androidx.core.content.pm.PackageInfoCompat
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import app.akaread.extension.model.RepoMetadata
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

data class TrustSnapshot(
    val normalizedRepoSigningKeys: Set<String>,
    val trustedExtensions: Set<String>,
) {
    fun isTrusted(
        pkgName: String,
        versionCode: Long,
        fingerprints: List<String>,
    ): Boolean {
        if (fingerprints.isEmpty()) return false
        if (normalizedRepoSigningKeys.isNotEmpty()) {
            for (fp in fingerprints) {
                val normalized = normalizeSigningKey(fp)
                if (normalized.isNotEmpty() && normalized in normalizedRepoSigningKeys) {
                    return true
                }
            }
        }
        val key = "$pkgName:$versionCode:${fingerprints.last()}"
        return key in trustedExtensions
    }

    companion object {
        fun from(
            repoSigningKeys: Collection<String>,
            trustedExtensions: Set<String>,
        ): TrustSnapshot {
            val normalized = HashSet<String>(repoSigningKeys.size)
            for (raw in repoSigningKeys) {
                if (raw.isNotBlank()) {
                    val key = normalizeSigningKey(raw)
                    if (key.isNotEmpty()) {
                        normalized.add(key)
                    }
                }
            }
            return TrustSnapshot(
                normalizedRepoSigningKeys = normalized,
                trustedExtensions = trustedExtensions,
            )
        }
    }
}

class TrustExtension(
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
) {
    private val rawMetadataPref by lazy { preferences.getStringPref(KEY_EXTENSION_REPO_METADATA, "") }
    private val reposPref by lazy { preferences.extensionRepos() }
    private val trustedPref by lazy { preferences.trustedExtensions() }

    @Volatile
    private var cachedSnapshot: CachedTrustSnapshot? = null

    fun createSnapshot(): TrustSnapshot = currentSnapshot()

    fun isTrusted(
        pkgInfo: PackageInfo,
        signatureHash: String,
    ): Boolean = isTrusted(pkgInfo, listOf(signatureHash))

    fun isTrusted(
        pkgInfo: PackageInfo,
        fingerprints: List<String>,
    ): Boolean =
        currentSnapshot().isTrusted(
            pkgName = pkgInfo.packageName,
            versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo),
            fingerprints = fingerprints,
        )

    private fun currentSnapshot(): TrustSnapshot {
        val rawMetadata = rawMetadataPref.get()
        val configuredRepos = reposPref.get()
        val trustedExtensions = trustedPref.get()

        val cached = cachedSnapshot
        if (cached != null &&
            cached.rawMetadataJson == rawMetadata &&
            cached.configuredRepos == configuredRepos &&
            cached.trustedExtensions == trustedExtensions
        ) {
            return cached.snapshot
        }

        val repoSigningKeys =
            if (rawMetadata.isBlank() || configuredRepos.isEmpty()) {
                emptyList()
            } else {
                decodeRepoMetadata(rawMetadata)
                    .filterKeys { it in configuredRepos }
                    .values
                    .map { it.signingKey }
            }
        val snapshot = TrustSnapshot.from(repoSigningKeys, trustedExtensions)
        cachedSnapshot =
            CachedTrustSnapshot(
                rawMetadataJson = rawMetadata,
                configuredRepos = configuredRepos,
                trustedExtensions = trustedExtensions,
                snapshot = snapshot,
            )
        return snapshot
    }

    fun trust(
        pkgName: String,
        versionCode: Long,
        signatureHash: String,
    ) {
        preferences.trustedExtensions().let { exts ->
            val removed = exts.get().filterNot { it.startsWith("$pkgName:") }.toMutableSet()

            removed += "$pkgName:$versionCode:$signatureHash"
            exts.set(removed)
        }
        cachedSnapshot = null
    }

    fun revokeAll() {
        preferences.trustedExtensions().delete()
        cachedSnapshot = null
    }

    private data class CachedTrustSnapshot(
        val rawMetadataJson: String,
        val configuredRepos: Set<String>,
        val trustedExtensions: Set<String>,
        val snapshot: TrustSnapshot,
    )

    companion object {
        private const val KEY_EXTENSION_REPO_METADATA = "extension_repo_metadata"
        internal val METADATA_JSON = Json { ignoreUnknownKeys = true }

        internal fun decodeRepoMetadata(rawJson: String): Map<String, RepoMetadata> =
            if (rawJson.isBlank()) {
                emptyMap()
            } else {
                try {
                    METADATA_JSON.decodeFromString<Map<String, RepoMetadata>>(rawJson)
                } catch (_: Exception) {
                    emptyMap()
                }
            }
    }
}

internal fun normalizeSigningKey(key: String): String {
    var start = 0
    var end = key.length
    while (start < end && key[start] <= ' ') start++
    while (end > start && key[end - 1] <= ' ') end--
    if (start >= end) return ""

    val sb = StringBuilder(end - start)
    for (i in start until end) {
        val c = key[i]
        if (c == ':') continue
        sb.append(if (c in 'A'..'Z') (c.code + 32).toChar() else c.lowercaseChar())
    }
    return sb.toString()
}

internal fun signingKeyMatches(
    fingerprints: Collection<String>,
    expectedKey: String,
): Boolean {
    val normalizedExpected = normalizeSigningKey(expectedKey)
    if (normalizedExpected.isEmpty()) return false
    return fingerprints.any { normalizeSigningKey(it) == normalizedExpected }
}

internal fun findRepoSigningKey(
    metadataByUrl: Map<String, RepoMetadata>,
    repoUrl: String,
): String? {
    val direct = metadataByUrl[repoUrl]?.signingKey?.takeIf { it.isNotBlank() }
    if (direct != null) return direct
    val normalizedUrl = repoUrl.trimEnd('/')
    return metadataByUrl.entries
        .firstOrNull { it.key.trimEnd('/') == normalizedUrl }
        ?.value
        ?.signingKey
        ?.takeIf { it.isNotBlank() }
}

internal fun isExtensionTrusted(
    pkgName: String,
    versionCode: Long,
    fingerprints: List<String>,
    repoSigningKeys: Collection<String>,
    trustedExtensions: Set<String>,
): Boolean = TrustSnapshot.from(repoSigningKeys, trustedExtensions).isTrusted(pkgName, versionCode, fingerprints)
