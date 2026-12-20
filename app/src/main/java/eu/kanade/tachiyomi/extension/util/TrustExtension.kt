package eu.kanade.tachiyomi.extension.util

import android.content.pm.PackageInfo
import androidx.core.content.pm.PackageInfoCompat
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.extension.model.RepoMetadata
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.Locale

class TrustExtension(
    private val preferences: PreferencesHelper = Injekt.get(),
) {
    fun isTrusted(
        pkgInfo: PackageInfo,
        signatureHash: String,
    ): Boolean = isTrusted(pkgInfo, listOf(signatureHash))

    fun isTrusted(
        pkgInfo: PackageInfo,
        fingerprints: List<String>,
    ): Boolean =
        isExtensionTrusted(
            pkgName = pkgInfo.packageName,
            versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo),
            fingerprints = fingerprints,
            repoSigningKeys = configuredRepoSigningKeys(),
            trustedExtensions = preferences.trustedExtensions().get(),
        )

    private fun configuredRepoSigningKeys(): List<String> {
        val configuredRepos = preferences.extensionRepos().get()
        return preferences
            .extensionRepoMetadata()
            .get()
            .filterKeys { it in configuredRepos }
            .values
            .map { it.signingKey }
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
    }

    fun revokeAll() {
        preferences.trustedExtensions().delete()
    }
}

internal fun normalizeSigningKey(key: String): String = key.trim().replace(":", "").lowercase(Locale.ROOT)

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
): Boolean {
    if (fingerprints.isEmpty()) return false
    val normalizedFingerprints = fingerprints.mapTo(HashSet()) { normalizeSigningKey(it) }
    val hasMatchingRepoKey =
        repoSigningKeys
            .asSequence()
            .filter { it.isNotBlank() }
            .map { normalizeSigningKey(it) }
            .any { it.isNotEmpty() && it in normalizedFingerprints }
    if (hasMatchingRepoKey) return true

    val key = "$pkgName:$versionCode:${fingerprints.last()}"
    return key in trustedExtensions
}
