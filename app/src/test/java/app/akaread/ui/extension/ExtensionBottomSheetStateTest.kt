package app.akaread.ui.extension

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
}
