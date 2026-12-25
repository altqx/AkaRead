package app.akaread.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartialDownloadPagesTest {
    @Test
    fun mapsCompletedAndSplitPagesWhileExcludingInFlightTempAndMetadata() {
        val entries =
            listOf(
                "001.jpg" to "u1",
                "002__002.jpg" to "u2b",
                "002__001.jpg" to "u2a",
                "003.tmp" to "u3tmp",
                "003.jpg" to "u3race",
                "004.webp" to "u4",
                "005.tmp" to "u5tmp",
                ".nomedia" to "nomedia",
                "ComicInfo.xml" to "xml",
                "bgm.json" to "bgm",
                "audio" to "audioDir",
            )

        val completed =
            PartialDownloadPages.scanCompletedPages(
                entries = entries,
                isFile = { it != "audioDir" },
            )

        assertEquals(setOf(0, 1, 3), completed.keys)
        assertEquals(listOf("001.jpg"), completed[0]?.map { it.name })
        assertEquals(listOf("002__001.jpg", "002__002.jpg"), completed[1]?.map { it.name })
        assertFalse(2 in completed)
        assertEquals(listOf("004.webp"), completed[3]?.map { it.name })

        val flattened = PartialDownloadPages.flattenOrderedPages(entries, isFile = { it != "audioDir" })
        assertEquals(listOf("001.jpg", "002__001.jpg", "002__002.jpg", "004.webp"), flattened.map { it.name })
        assertTrue(flattened.none { it.name.endsWith(".tmp") })
    }
}
