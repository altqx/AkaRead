package app.akaread.data.image.coil

import app.akaread.util.storage.DiskUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceImageKeyerTest {
    @Test
    fun `cache key is deterministic, isolated by sourceId, and null for blank urls`() {
        val url = "https://cdn.example.com/banners/series-1.webp?w=1200"
        val expectedHash = DiskUtil.hashKeyForDisk(url)

        val keySource1 = SourceImageKeyer.keyFor(SourceImage(url = url, sourceId = 101L))
        val keySource1Repeat = SourceImageKeyer.keyFor(SourceImage(url = url, sourceId = 101L))
        val keySource2 = SourceImageKeyer.keyFor(SourceImage(url = url, sourceId = 202L))
        val keyOtherUrl = SourceImageKeyer.keyFor(SourceImage(url = "$url&v=2", sourceId = 101L))

        assertEquals("src-img:101:$expectedHash", keySource1)
        assertEquals(keySource1, keySource1Repeat)
        assertEquals("src-img:202:$expectedHash", keySource2)
        assertNotEquals(keySource1, keySource2)
        assertNotEquals(keySource1, keyOtherUrl)

        assertNull(SourceImageKeyer.keyFor(SourceImage(url = "", sourceId = 101L)))
        assertNull(SourceImageKeyer.keyFor(SourceImage(url = "   ", sourceId = 101L)))
    }
}
