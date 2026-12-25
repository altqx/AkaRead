package app.akaread.ui.extension

import app.akaread.extension.model.ContentRating
import app.akaread.extension.model.ContentWarning
import app.akaread.extension.model.Extension
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionBottomSheetStateTest {
    @Test
    fun shouldFetchOnlineExtensionsReactsToRepoChangesErrorsAndTtl() {
        val repoA = setOf("https://repo-a.example/index.min.json")
        val repoAB = setOf("https://repo-a.example/index.min.json", "https://repo-b.example/index.min.json")

        assertTrue(
            shouldFetchOnlineExtensions(
                isLoading = false,
                shouldCallApi = false,
                hasFetchedOnline = true,
                lastOnlineFetchElapsedMs = 1_000L,
                nowElapsedMs = 2_000L,
                ttlMs = 300_000L,
                currentRepos = repoAB,
                lastFetchedRepos = repoA,
                hasError = false,
            ),
        )

        assertTrue(
            shouldFetchOnlineExtensions(
                isLoading = false,
                shouldCallApi = false,
                hasFetchedOnline = true,
                lastOnlineFetchElapsedMs = 1_000L,
                nowElapsedMs = 2_000L,
                ttlMs = 300_000L,
                currentRepos = emptySet(),
                lastFetchedRepos = repoA,
                hasError = false,
            ),
        )

        assertFalse(
            shouldFetchOnlineExtensions(
                isLoading = false,
                shouldCallApi = false,
                hasFetchedOnline = true,
                lastOnlineFetchElapsedMs = 1_000L,
                nowElapsedMs = 2_000L,
                ttlMs = 300_000L,
                currentRepos = repoA,
                lastFetchedRepos = repoA,
                hasError = false,
            ),
        )

        assertTrue(
            shouldFetchOnlineExtensions(
                isLoading = false,
                shouldCallApi = false,
                hasFetchedOnline = true,
                lastOnlineFetchElapsedMs = 1_000L,
                nowElapsedMs = 301_000L,
                ttlMs = 300_000L,
                currentRepos = repoA,
                lastFetchedRepos = repoA,
                hasError = false,
            ),
        )

        assertTrue(
            shouldFetchOnlineExtensions(
                isLoading = false,
                shouldCallApi = false,
                hasFetchedOnline = true,
                lastOnlineFetchElapsedMs = 1_000L,
                nowElapsedMs = 2_000L,
                ttlMs = 300_000L,
                currentRepos = repoA,
                lastFetchedRepos = repoA,
                hasError = true,
            ),
        )

        assertFalse(
            shouldFetchOnlineExtensions(
                isLoading = true,
                shouldCallApi = true,
                hasFetchedOnline = false,
                lastOnlineFetchElapsedMs = 0L,
                nowElapsedMs = 500_000L,
                ttlMs = 300_000L,
                currentRepos = repoAB,
                lastFetchedRepos = emptySet(),
                hasError = true,
            ),
        )
    }

    @Test
    fun searchStateStaysActiveWhileTypingAndResetsOnlyWhenClosedOrEmptyOnLeave() {
        val opened = ExtensionSheetSearchState().open()
        assertTrue(opened.isActive)
        assertEquals("", opened.query)

        val typed = opened.updateQuery("mangadex")
        assertTrue(typed.isActive)
        assertEquals("mangadex", typed.query)

        val cleared = typed.updateQuery("")
        assertTrue(cleared.isActive)
        assertEquals("", cleared.query)

        val keptOnTabSwitch = typed.onTabChanged(onExtensionTab = false)
        assertTrue(keptOnTabSwitch.isActive)
        assertEquals("mangadex", keptOnTabSwitch.query)

        val hiddenEmptyOnTabSwitch = cleared.onTabChanged(onExtensionTab = false)
        assertFalse(hiddenEmptyOnTabSwitch.isActive)

        val keptOnCollapse = typed.onSheetCollapsed()
        assertTrue(keptOnCollapse.isActive)
        assertEquals("mangadex", keptOnCollapse.query)

        val hiddenEmptyOnCollapse = cleared.onSheetCollapsed()
        assertFalse(hiddenEmptyOnCollapse.isActive)

        val closed = typed.close()
        assertFalse(closed.isActive)
        assertEquals("", closed.query)
    }

    @Test
    fun filterAvailableExtensionsExcludesInstalledUntrustedNotLoadedAndFiltersLangAndRating() {
        fun avail(
            name: String,
            pkg: String,
            lang: String = "en",
            warning: ContentWarning = ContentWarning.SAFE,
        ) = Extension.Available(
            name = name,
            pkgName = pkg,
            versionName = "1.0",
            versionCode = 1L,
            libVersion = 1.4,
            lang = lang,
            contentWarning = warning,
            apkName = "$pkg.apk",
            iconUrl = "",
            sources = emptyList(),
            repoUrl = "https://repo.example",
        )

        val installed =
            listOf(
                Extension.Installed(
                    name = "Installed",
                    pkgName = "pkg.installed",
                    versionName = "1.0",
                    versionCode = 1L,
                    libVersion = 1.4,
                    lang = "en",
                    pkgFactory = null,
                    sources = emptyList(),
                    icon = null,
                    isShared = true,
                ),
            )
        val untrusted =
            listOf(
                Extension.Untrusted(
                    name = "Untrusted",
                    pkgName = "pkg.untrusted",
                    versionName = "1.0",
                    versionCode = 1L,
                    libVersion = 1.4,
                    signatureHash = "abc",
                ),
            )
        val notLoaded =
            listOf(
                Extension.NotLoaded(
                    name = "NotLoaded",
                    pkgName = "pkg.notloaded",
                    versionName = "1.0",
                    versionCode = 1L,
                    isShared = true,
                    signatures = emptyList(),
                    reason = Extension.NotLoaded.Reason.Malformed,
                ),
            )
        val available =
            listOf(
                avail("Zeta", "pkg.zeta"),
                avail("Installed", "pkg.installed"),
                avail("Untrusted", "pkg.untrusted"),
                avail("NotLoaded", "pkg.notloaded"),
                avail("French", "pkg.fr", lang = "fr"),
                avail("Adult", "pkg.adult", warning = ContentWarning.NSFW),
                avail("Alpha", "pkg.alpha"),
            )

        val result =
            filterAvailableExtensions(
                available = available,
                installed = installed,
                untrusted = untrusted,
                notLoaded = notLoaded,
                activeLangs = setOf("en", "ja"),
                maxContentRating = ContentRating.Everyone,
                enabledContentWarnings = setOf(ContentWarning.SAFE),
            )

        assertEquals(listOf("pkg.alpha", "pkg.zeta"), result.map { it.pkgName })
    }
}
