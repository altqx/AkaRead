package app.akaread.ui.navigation

import androidx.compose.runtime.snapshots.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AkaNavigatorTest {
    @Test
    fun `push pop and replaceRoot maintain non-empty backStack invariants`() {
        val navigator = AkaNavigator()
        assertEquals(listOf(AkaNavKey.Library), navigator.backStack.toList())
        assertEquals(AkaNavKey.Library, navigator.current)
        assertFalse(navigator.pop())
        assertEquals(listOf(AkaNavKey.Library), navigator.backStack.toList())

        val details = AkaNavKey.MangaDetails(mangaId = 42L, fromCatalogue = true)
        navigator.push(details)
        navigator.push(AkaNavKey.SettingsMain)
        assertEquals(listOf(AkaNavKey.Library, details, AkaNavKey.SettingsMain), navigator.backStack.toList())
        assertEquals(AkaNavKey.SettingsMain, navigator.current)

        assertTrue(navigator.pop())
        assertEquals(details, navigator.current)
        assertTrue(navigator.pop())
        assertEquals(AkaNavKey.Library, navigator.current)
        assertFalse(navigator.pop())

        navigator.push(AkaNavKey.About)
        navigator.replaceRoot(AkaNavKey.Browse)
        assertEquals(listOf(AkaNavKey.Browse), navigator.backStack.toList())
        assertEquals(AkaNavKey.Browse, navigator.current)

        var writes = 0
        val snapshot = Snapshot.takeMutableSnapshot(writeObserver = { writes++ })
        try {
            snapshot.enter {
                navigator.replaceRoot(AkaNavKey.Browse)
            }
        } finally {
            snapshot.dispose()
        }
        assertEquals(0, writes)
    }

    @Test
    fun `syncFromKeys defaults empty to Library skips equal lists and diffs suffix in place`() {
        val navigator = AkaNavigator(initialRoot = AkaNavKey.Browse)

        navigator.syncFromKeys(emptyList())
        assertEquals(listOf(AkaNavKey.Library), navigator.backStack.toList())

        val recents = AkaNavKey.Recents(viewType = 2)
        val details = AkaNavKey.MangaDetails(mangaId = 7L)
        navigator.syncFromKeys(listOf(AkaNavKey.Library, recents, details))
        assertEquals(listOf(AkaNavKey.Library, recents, details), navigator.backStack.toList())

        var equalWrites = 0
        val equalSnapshot = Snapshot.takeMutableSnapshot(writeObserver = { equalWrites++ })
        try {
            equalSnapshot.enter {
                navigator.syncFromKeys(listOf(AkaNavKey.Library, recents, details))
            }
        } finally {
            equalSnapshot.dispose()
        }
        assertEquals(0, equalWrites)

        val settings = AkaNavKey.SettingsMain
        val about = AkaNavKey.About
        navigator.syncFromKeys(listOf(AkaNavKey.Library, recents, settings, about))
        assertEquals(listOf(AkaNavKey.Library, recents, settings, about), navigator.backStack.toList())

        navigator.syncFromKeys(listOf(AkaNavKey.Library, AkaNavKey.Onboarding))
        assertEquals(listOf(AkaNavKey.Library, AkaNavKey.Onboarding), navigator.backStack.toList())
        assertEquals(AkaNavKey.Onboarding, navigator.current)
    }
}
