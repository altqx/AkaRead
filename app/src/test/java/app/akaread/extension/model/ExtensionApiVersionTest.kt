package app.akaread.extension.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionApiVersionTest {
    @Test
    fun supportsVersionRange13Through17() {
        assertEquals(1.3, ExtensionApiVersion.LIB_VERSION_MIN, 0.0)
        assertEquals(1.7, ExtensionApiVersion.LIB_VERSION_MAX, 0.0)

        assertTrue(ExtensionApiVersion.isSupported(1.3))
        assertTrue(ExtensionApiVersion.isSupported(1.6))
        assertTrue(ExtensionApiVersion.isSupported(1.7))
        assertFalse(ExtensionApiVersion.isSupported(1.29))
        assertFalse(ExtensionApiVersion.isSupported(1.71))
        assertFalse(ExtensionApiVersion.isSupported(Double.NaN))
        assertFalse(ExtensionApiVersion.isSupported(null))

        assertEquals(1.3, ExtensionApiVersion.parseSupported("1.3.0"))
        assertEquals(1.7, ExtensionApiVersion.parseSupported("1.7.0"))
        assertNull(ExtensionApiVersion.parseSupported("1.2.9"))
        assertNull(ExtensionApiVersion.parseSupported("1.8.0"))
        assertNull(ExtensionApiVersion.parseSupported("invalid"))
        assertNull(ExtensionApiVersion.parseSupported(null))
    }
}
