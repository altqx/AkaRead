package eu.kanade.tachiyomi.ui.migration

import eu.kanade.tachiyomi.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MigrationFlagsTest {
    @Test
    fun `flag bits stay backward compatible and do not collide`() {
        assertEquals(0b00001, MigrationFlags.CHAPTERS)
        assertEquals(0b00010, MigrationFlags.CATEGORIES)
        assertEquals(0b00100, MigrationFlags.TRACK)
        assertEquals(0b01000, MigrationFlags.CUSTOM_MANGA_INFO)
        assertEquals(0b10000, MigrationFlags.REMOVE_DOWNLOAD)

        val flags = MigrationFlags.flags
        assertEquals(flags.size, flags.distinct().size)
        assertEquals(flags.size, MigrationFlags.titles.size)
        assertEquals(R.string.delete_downloads_after_migration, MigrationFlags.titleForFlag(MigrationFlags.REMOVE_DOWNLOAD))
        assertTrue(flags.all { it != 0 && (it and (it - 1)) == 0 })
    }

    @Test
    fun `default mask enables legacy data flags without deleting downloads`() {
        assertTrue(MigrationFlags.hasChapters(MigrationFlags.DEFAULT))
        assertTrue(MigrationFlags.hasCategories(MigrationFlags.DEFAULT))
        assertTrue(MigrationFlags.hasTracks(MigrationFlags.DEFAULT))
        assertTrue(MigrationFlags.hasCustomMangaInfo(MigrationFlags.DEFAULT))
        assertFalse(MigrationFlags.hasRemoveDownload(MigrationFlags.DEFAULT))
        assertEquals(listOf(true, true, true, true, false), MigrationFlags.getEnabledFlags(MigrationFlags.DEFAULT))
    }

    @Test
    fun `bitmask encoding and decoding roundtrip all flag combinations`() {
        val cases =
            listOf(
                0b00000 to listOf(false, false, false, false, false),
                0b00001 to listOf(true, false, false, false, false),
                0b00010 to listOf(false, true, false, false, false),
                0b00100 to listOf(false, false, true, false, false),
                0b01000 to listOf(false, false, false, true, false),
                0b10000 to listOf(false, false, false, false, true),
                0b01111 to listOf(true, true, true, true, false),
                0b10101 to listOf(true, false, true, false, true),
                0b11111 to listOf(true, true, true, true, true),
            )

        for ((mask, expected) in cases) {
            assertEquals("decode($mask)", expected, MigrationFlags.getEnabledFlags(mask))
            assertEquals("encode($expected)", mask, MigrationFlags.getFlagsFromPositions(expected.toTypedArray()))
        }

        assertEquals(listOf(true, true, true, true, false), MigrationFlags.getEnabledFlags(Int.MAX_VALUE))
        assertFalse(MigrationFlags.hasRemoveDownload(Int.MAX_VALUE))
        assertEquals(0b0101, MigrationFlags.getFlagsFromPositions(arrayOf(true, false, true, false)))
    }
}
