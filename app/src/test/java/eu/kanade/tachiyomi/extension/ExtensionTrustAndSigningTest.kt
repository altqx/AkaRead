package eu.kanade.tachiyomi.extension

import eu.kanade.tachiyomi.extension.model.RepoMetadata
import eu.kanade.tachiyomi.extension.util.extensionDownloadId
import eu.kanade.tachiyomi.extension.util.findRepoSigningKey
import eu.kanade.tachiyomi.extension.util.isExtensionTrusted
import eu.kanade.tachiyomi.extension.util.normalizeSigningKey
import eu.kanade.tachiyomi.extension.util.signingKeyMatches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionTrustAndSigningTest {
    private val rawKey = "01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF"
    private val normalizedKey = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val tamperedKey = "ff23456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

    @Test
    fun signingKeyNormalizationAndMatchingHandleCaseColonsAndWhitespace() {
        assertEquals(normalizedKey, normalizeSigningKey("  $rawKey  "))
        assertTrue(signingKeyMatches(listOf(normalizedKey), rawKey))
        assertTrue(signingKeyMatches(listOf("other-old-cert", rawKey.lowercase()), " ${normalizedKey.uppercase()} "))

        assertFalse(signingKeyMatches(listOf(tamperedKey), rawKey))
        assertFalse(signingKeyMatches(emptyList(), rawKey))
        assertFalse(signingKeyMatches(listOf(normalizedKey), "   "))
        assertFalse(signingKeyMatches(listOf(normalizedKey), ":::"))
    }

    @Test
    fun repoSigningKeyLookupIgnoresBlankKeysAndTrailingSlashDifferences() {
        val metadata =
            mapOf(
                "https://repo.example/index.pb/" to RepoMetadata("Signed Repo", "https://repo.example", signingKey = rawKey),
                "https://blank.example/index.min.json" to RepoMetadata("Blank Repo", "https://blank.example", signingKey = "   "),
            )

        assertEquals(rawKey, findRepoSigningKey(metadata, "https://repo.example/index.pb/"))
        assertEquals(rawKey, findRepoSigningKey(metadata, "https://repo.example/index.pb"))
        assertNull(findRepoSigningKey(metadata, "https://blank.example/index.min.json"))
        assertNull(findRepoSigningKey(metadata, "https://unknown.example/index.pb"))
    }

    @Test
    fun repoLevelAutoTrustAndPerVersionManualTrustWorkTogether() {
        val pkg = "eu.kanade.tachiyomi.extension.en.sample"
        val manualEntry = "$pkg:12:$tamperedKey"

        assertTrue(
            isExtensionTrusted(
                pkgName = pkg,
                versionCode = 12L,
                fingerprints = listOf(normalizedKey),
                repoSigningKeys = listOf("", rawKey),
                trustedExtensions = emptySet(),
            ),
        )
        assertTrue(
            isExtensionTrusted(
                pkgName = pkg,
                versionCode = 99L,
                fingerprints = listOf(normalizedKey),
                repoSigningKeys = listOf(rawKey),
                trustedExtensions = emptySet(),
            ),
        )
        assertTrue(
            isExtensionTrusted(
                pkgName = pkg,
                versionCode = 12L,
                fingerprints = listOf(tamperedKey),
                repoSigningKeys = listOf(rawKey),
                trustedExtensions = setOf(manualEntry),
            ),
        )
        assertFalse(
            isExtensionTrusted(
                pkgName = pkg,
                versionCode = 13L,
                fingerprints = listOf(tamperedKey),
                repoSigningKeys = listOf(rawKey),
                trustedExtensions = setOf(manualEntry),
            ),
        )
        assertFalse(
            isExtensionTrusted(
                pkgName = pkg,
                versionCode = 12L,
                fingerprints = emptyList(),
                repoSigningKeys = listOf(rawKey),
                trustedExtensions = setOf(manualEntry),
            ),
        )
    }

    @Test
    fun downloadIdIsAlwaysNonNegativeAndStable() {
        val samples = listOf("a", "eu.kanade.tachiyomi.extension.en.sample", "eu.kanade.tachiyomi.extension.zh.test")
        for (pkgName in samples) {
            val id = extensionDownloadId(pkgName)
            assertTrue("Expected non-negative downloadId for $pkgName, got $id", id >= 0L)
            assertEquals(id, extensionDownloadId(pkgName))
        }
    }
}
