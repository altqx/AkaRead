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
        assertEquals(0b100000, MigrationFlags.NOTES)

        val flags = MigrationFlags.flags
        assertEquals(flags.size, flags.distinct().size)
        assertEquals(flags.size, MigrationFlags.titles.size)
        assertEquals(R.string.delete_downloads_after_migration, MigrationFlags.titleForFlag(MigrationFlags.REMOVE_DOWNLOAD))
        assertEquals(R.string.notes, MigrationFlags.titleForFlag(MigrationFlags.NOTES))
        assertTrue(flags.all { it != 0 && (it and (it - 1)) == 0 })
    }

    @Test
    fun `default mask enables legacy data and notes flags without deleting downloads`() {
        assertTrue(MigrationFlags.hasChapters(MigrationFlags.DEFAULT))
        assertTrue(MigrationFlags.hasCategories(MigrationFlags.DEFAULT))
        assertTrue(MigrationFlags.hasTracks(MigrationFlags.DEFAULT))
        assertTrue(MigrationFlags.hasCustomMangaInfo(MigrationFlags.DEFAULT))
        assertTrue(MigrationFlags.hasNotes(MigrationFlags.DEFAULT))
        assertFalse(MigrationFlags.hasRemoveDownload(MigrationFlags.DEFAULT))
        assertEquals(listOf(true, true, true, true, false, true), MigrationFlags.getEnabledFlags(MigrationFlags.DEFAULT))
    }

    @Test
    fun `bitmask encoding and decoding roundtrip all flag combinations`() {
        val cases =
            listOf(
                0b000000 to listOf(false, false, false, false, false, false),
                0b000001 to listOf(true, false, false, false, false, false),
                0b000010 to listOf(false, true, false, false, false, false),
                0b000100 to listOf(false, false, true, false, false, false),
                0b001000 to listOf(false, false, false, true, false, false),
                0b010000 to listOf(false, false, false, false, true, false),
                0b100000 to listOf(false, false, false, false, false, true),
                0b101111 to listOf(true, true, true, true, false, true),
                0b010101 to listOf(true, false, true, false, true, false),
                0b111111 to listOf(true, true, true, true, true, true),
            )

        for ((mask, expected) in cases) {
            assertEquals("decode($mask)", expected, MigrationFlags.getEnabledFlags(mask))
            assertEquals("encode($expected)", mask, MigrationFlags.getFlagsFromPositions(expected.toTypedArray()))
        }

        assertEquals(listOf(true, true, true, true, false, true), MigrationFlags.getEnabledFlags(Int.MAX_VALUE))
        assertFalse(MigrationFlags.hasRemoveDownload(Int.MAX_VALUE))
        assertTrue(MigrationFlags.hasNotes(Int.MAX_VALUE))
        assertEquals(0b0101, MigrationFlags.getFlagsFromPositions(arrayOf(true, false, true, false)))
    }
}
