package app.akaread.extension

import app.akaread.extension.api.resolveExtensionUpdates
import app.akaread.extension.model.Extension
import app.akaread.extension.model.ExtensionApiVersion
import app.akaread.extension.util.ExtensionInstallTracker
import app.akaread.ui.main.shouldCheckExtensionUpdates
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ExtensionApiAndTrackerTest {
    @Test
    fun checksExtensionApiVersionBoundsAndParsesVersionNames() {
        assertTrue(ExtensionApiVersion.isSupported(1.3))
        assertTrue(ExtensionApiVersion.isSupported(1.4))
        assertTrue(ExtensionApiVersion.isSupported(1.6))
        assertTrue(ExtensionApiVersion.isSupported(1.7))
        assertFalse(ExtensionApiVersion.isSupported(1.29))
        assertFalse(ExtensionApiVersion.isSupported(1.71))
        assertFalse(ExtensionApiVersion.isSupported(Double.NaN))
        assertFalse(ExtensionApiVersion.isSupported(null))

        assertEquals(1.3, ExtensionApiVersion.parseSupported("1.3.0"))
        assertEquals(1.5, ExtensionApiVersion.parseSupported("1.5.4"))
        assertEquals(1.6, ExtensionApiVersion.parseSupported("1.6.10"))
        assertEquals(1.7, ExtensionApiVersion.parseSupported("1.7.0"))
        assertNull(ExtensionApiVersion.parseSupported("1.2.9"))
        assertNull(ExtensionApiVersion.parseSupported("1.8.0"))
        assertNull(ExtensionApiVersion.parseSupported("invalid"))
        assertNull(ExtensionApiVersion.parseSupported(null))
    }

    @Test
    fun tracksPackagesWithoutHashCollisionsAndInvalidatesReplacedIds() {
        val pkgA = "FB"
        val pkgB = "Ea"
        assertEquals(pkgA.hashCode(), pkgB.hashCode())

        val tracker = ExtensionInstallTracker<String>()
        val idA = tracker.start(pkgA, "pending-a")
        val idB = tracker.start(pkgB, "pending-b")

        assertTrue(idA > 0L && idB > 0L)
        assertNotEquals(idA, idB)
        assertEquals(pkgA, tracker.packageNameFor(idA))
        assertEquals(pkgB, tracker.packageNameFor(idB))
        assertEquals("pending-a", tracker.stateFor(pkgA))
        assertEquals("pending-b", tracker.stateFor(pkgB))
        assertTrue(tracker.isActive(pkgA))
        assertTrue(tracker.isActive(pkgB))

        tracker.setSession(pkgA, 101)
        tracker.setSession(pkgB, 202)
        assertEquals(101, tracker.sessionIdFor(pkgA))
        assertEquals(pkgB, tracker.packageNameForSession(202))

        val idAReplaced = tracker.start(pkgA, "restarted-a")
        assertNotEquals(idA, idAReplaced)
        assertNull(tracker.packageNameFor(idA))
        assertEquals(pkgA, tracker.packageNameFor(idAReplaced))
        assertEquals(idAReplaced, tracker.downloadIdFor(pkgA))
        assertEquals("restarted-a", tracker.stateFor(pkgA))

        assertEquals("restarted-a", tracker.finish(pkgA))
        assertFalse(tracker.isActive(pkgA))
        assertNull(tracker.packageNameFor(idAReplaced))
        assertNull(tracker.sessionIdFor(pkgA))
        assertNull(tracker.packageNameForSession(101))

        assertTrue(tracker.isActive(pkgB))
        assertEquals(pkgB, tracker.packageNameFor(idB))
        assertEquals(202, tracker.removeSession(pkgB))
        assertNull(tracker.sessionIdFor(pkgB))
    }

    @Test
    fun extensionUpdateThrottleRespectsSixHourWindowOnColdStart() {
        val sixHours = TimeUnit.HOURS.toMillis(6)
        val now = 1_700_000_000_000L

        assertFalse(
            shouldCheckExtensionUpdates(
                force = false,
                hasAvailableExtensions = false,
                lastCheckMillis = now - TimeUnit.MINUTES.toMillis(30),
                nowMillis = now,
                minIntervalMillis = sixHours,
            ),
        )
        assertTrue(
            shouldCheckExtensionUpdates(
                force = false,
                hasAvailableExtensions = false,
                lastCheckMillis = now - sixHours,
                nowMillis = now,
                minIntervalMillis = sixHours,
            ),
        )
        assertTrue(
            shouldCheckExtensionUpdates(
                force = true,
                hasAvailableExtensions = false,
                lastCheckMillis = now - TimeUnit.MINUTES.toMillis(5),
                nowMillis = now,
                minIntervalMillis = sixHours,
            ),
        )
        assertFalse(
            shouldCheckExtensionUpdates(
                force = true,
                hasAvailableExtensions = true,
                lastCheckMillis = now - TimeUnit.MINUTES.toMillis(5),
                nowMillis = now,
                minIntervalMillis = sixHours,
            ),
        )
    }

    @Test
    fun resolveExtensionUpdatesAwaitsInitialLoadInsteadOfDuplicatingLoad() =
        runBlocking {
            val loadedBarrier = CompletableDeferred<Unit>()
            val awaitCalls = AtomicInteger(0)
            var installed = emptyList<Extension.Installed>()
            val available =
                listOf(
                    Extension.Available(
                        name = "Demo",
                        pkgName = "eu.kanade.tachiyomi.extension.en.demo",
                        versionName = "1.4.2",
                        versionCode = 2,
                        libVersion = 1.4,
                        lang = "en",
                        apkName = "demo.apk",
                        iconUrl = "",
                        sources = emptyList(),
                        repoUrl = "https://repo.example",
                    ),
                )

            val pending =
                async {
                    resolveExtensionUpdates(
                        availableExtensions = available,
                        awaitInstalledLoaded = {
                            awaitCalls.incrementAndGet()
                            loadedBarrier.await()
                        },
                        installedExtensionsProvider = { installed },
                    )
                }

            installed =
                listOf(
                    Extension.Installed(
                        name = "Demo",
                        pkgName = "eu.kanade.tachiyomi.extension.en.demo",
                        versionName = "1.4.1",
                        versionCode = 1,
                        libVersion = 1.4,
                        lang = "en",
                        pkgFactory = null,
                        sources = emptyList(),
                        icon = null,
                        isShared = false,
                    ),
                )
            loadedBarrier.complete(Unit)

            assertEquals(available, pending.await())
            assertEquals(1, awaitCalls.get())

            val emptyResult =
                resolveExtensionUpdates(
                    availableExtensions = emptyList(),
                    awaitInstalledLoaded = { awaitCalls.incrementAndGet() },
                    installedExtensionsProvider = { installed },
                )
            assertEquals(emptyList<Extension.Available>(), emptyResult)
            assertEquals(1, awaitCalls.get())
        }
}
