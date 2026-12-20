package app.akaread.extension

import app.akaread.extension.model.ExtensionApiVersion
import app.akaread.extension.util.ExtensionInstallTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
