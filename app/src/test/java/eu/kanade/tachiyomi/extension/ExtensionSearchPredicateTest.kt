package eu.kanade.tachiyomi.extension

import eu.kanade.tachiyomi.extension.model.ContentWarning
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.source.online.HttpSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionSearchPredicateTest {
    private val installed =
        Extension.Installed(
            name = "Reader Pack",
            pkgName = "eu.kanade.tachiyomi.extension.en.readerpack",
            versionName = "1.4.2",
            versionCode = 142L,
            libVersion = 1.6,
            lang = "en",
            contentWarning = ContentWarning.SAFE,
            pkgFactory = null,
            sources =
                listOf(
                    fakeHttpSource(
                        id = 123456789L,
                        name = "Alpha Comics",
                        baseUrl = "https://api.alpha.example",
                        homeUrl = "https://alpha.example/home",
                    ),
                    fakeHttpSource(
                        id = 987654321L,
                        name = "Beta Scans",
                        baseUrl = "https://beta.example",
                    ),
                ),
            icon = null,
            hasUpdate = false,
            isObsolete = false,
            isShared = true,
            repoUrl = "https://repo.example/index.min.json",
        )

    private val available =
        Extension.Available(
            name = "Catalog Hub",
            pkgName = "eu.kanade.tachiyomi.extension.all.cataloghub",
            versionName = "1.0.0",
            versionCode = 100L,
            libVersion = 1.6,
            lang = "all",
            contentWarning = ContentWarning.SAFE,
            apkName = "cataloghub.apk",
            iconUrl = "https://repo.example/icon.png",
            sources =
                listOf(
                    Extension.AvailableSource(
                        name = "Gamma Manga",
                        id = 555666777L,
                        lang = "en",
                        baseUrl = "https://gamma.example",
                    ),
                ),
            repoUrl = "https://repo.example/index.min.json",
        )

    private val untrusted =
        Extension.Untrusted(
            name = "Pending Ext",
            pkgName = "eu.kanade.tachiyomi.extension.en.pending",
            versionName = "1.0.0",
            versionCode = 1L,
            libVersion = 1.5,
            signatureHash = "abc123",
        )

    @Test
    fun blankAndSeparatorOnlyQueriesMatchAllExtensions() {
        for (query in listOf("", "   ", ",", " , , ")) {
            assertTrue("Expected installed to match '$query'", matchesExtensionQuery(installed, query))
            assertTrue("Expected available to match '$query'", matchesExtensionQuery(available, query))
            assertTrue("Expected untrusted to match '$query'", matchesExtensionQuery(untrusted, query))
        }
    }

    @Test
    fun installedExtensionMatchesNameSubSourceUrlsAndExactSourceId() {
        assertTrue(matchesExtensionQuery(installed, "reader pack"))
        assertTrue(matchesExtensionQuery(installed, "beta scans"))
        assertTrue(matchesExtensionQuery(installed, "api.alpha.example"))
        assertTrue(matchesExtensionQuery(installed, "alpha.example/home"))
        assertTrue(matchesExtensionQuery(installed, "123456789"))

        assertFalse(matchesExtensionQuery(installed, "12345"))
        assertFalse(matchesExtensionQuery(installed, "nonexistent"))
    }

    @Test
    fun availableExtensionMatchesNameSubSourceUrlAndExactSourceId() {
        assertTrue(matchesExtensionQuery(available, "catalog"))
        assertTrue(matchesExtensionQuery(available, "gamma manga"))
        assertTrue(matchesExtensionQuery(available, "gamma.example"))
        assertTrue(matchesExtensionQuery(available, "555666777"))

        assertFalse(matchesExtensionQuery(available, "55566"))
        assertFalse(matchesExtensionQuery(available, "alpha.example"))
    }

    @Test
    fun commaSeparatedQueriesUseOrSemanticsWithTrimming() {
        assertTrue(matchesExtensionQuery(installed, " missing ,  beta scans , "))
        assertTrue(matchesExtensionQuery(available, "999999, gamma.example"))
        assertTrue(matchesExtensionQuery(untrusted, "unknown, pending ext"))

        assertFalse(matchesExtensionQuery(installed, "gamma.example, 555666777"))
        assertFalse(matchesExtensionQuery(available, "beta scans, 123456789"))
        assertFalse(matchesExtensionQuery(untrusted, "abc123, 123456789"))
    }

    private fun fakeHttpSource(
        id: Long,
        name: String,
        baseUrl: String,
        homeUrl: String = baseUrl,
    ): HttpSource =
        object : HttpSource() {
            override val id: Long = id
            override val name: String = name
            override val lang: String = "en"
            override val supportsLatest: Boolean = false
            override val baseUrl: String = baseUrl

            override fun getHomeUrl(): String = homeUrl
        }
}
