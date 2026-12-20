package eu.kanade.tachiyomi.data.export

import eu.kanade.tachiyomi.ui.setting.compose.backupsettings.StorageUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class LibraryExporterTest {
    @Test
    fun generatesCsvWithDefaultColumnsAndEscapesRfc4180Fields() {
        val entries =
            listOf(
                LibraryExporter.ExportEntry(
                    title = "Simple Title",
                    author = "Author A",
                    artist = "Artist A",
                    source = "Source A",
                    url = "https://example.com/1",
                ),
                LibraryExporter.ExportEntry(
                    title = "Title, with \"quotes\"",
                    author = "Line1\nLine2",
                    artist = "Line1\r\nLine2",
                    source = "  ",
                    url = "https://example.com/2",
                ),
                LibraryExporter.ExportEntry(
                    title = "Blank Fields",
                    author = null,
                    artist = "",
                    source = null,
                    url = null,
                ),
            )

        val csv = LibraryExporter.generateCsvData(entries, LibraryExporter.ExportOptions())
        val expected =
            listOf(
                "Title,Author,Artist,Source",
                "Simple Title,Author A,Artist A,Source A",
                "\"Title, with \"\"quotes\"\"\",\"Line1\nLine2\",\"Line1\r\nLine2\",",
                "Blank Fields,,,",
            ).joinToString("\r\n")

        assertEquals(expected, csv)
    }

    @Test
    fun respectsColumnSelectionHeaderToggleEmptyEntriesAndFilenameFormat() {
        val entry =
            LibraryExporter.ExportEntry(
                title = "Sample",
                author = "Author",
                artist = "Artist",
                source = "Source",
                url = "https://example.com/sample",
            )

        val defaults = LibraryExporter.ExportOptions()
        assertTrue(defaults.includeTitle)
        assertTrue(defaults.includeAuthor)
        assertTrue(defaults.includeArtist)
        assertTrue(defaults.includeSource)
        assertFalse(defaults.includeUrl)
        assertTrue(defaults.hasSelectedColumn)

        val customOptions =
            LibraryExporter.ExportOptions(
                includeTitle = true,
                includeAuthor = false,
                includeArtist = false,
                includeSource = false,
                includeUrl = true,
                includeHeader = false,
            )
        assertEquals("Sample,https://example.com/sample", LibraryExporter.generateCsvData(listOf(entry), customOptions))

        val noneSelected =
            LibraryExporter.ExportOptions(
                includeTitle = false,
                includeAuthor = false,
                includeArtist = false,
                includeSource = false,
                includeUrl = false,
            )
        assertFalse(noneSelected.hasSelectedColumn)
        assertEquals("", LibraryExporter.generateCsvData(listOf(entry), noneSelected))

        assertEquals("Title,Author,Artist,Source", LibraryExporter.generateCsvData(emptyList(), defaults))
        assertEquals("", LibraryExporter.generateCsvData(emptyList(), customOptions))

        val cal =
            Calendar.getInstance(TimeZone.getDefault()).apply {
                set(2026, Calendar.JANUARY, 2, 3, 4, 0)
                set(Calendar.MILLISECOND, 0)
            }
        assertEquals("akaread_library_2026-01-02_03-04.csv", LibraryExporter.getExportFilename(cal.time))
    }

    @Test
    fun storageUsageFractionHandlesBoundaryAndPartialValues() {
        assertEquals(0f, StorageUsage("/zero", availableBytes = 0L, totalBytes = 0L).usedFraction, 0f)
        assertEquals(0f, StorageUsage("/neg-total", availableBytes = 100L, totalBytes = -1L).usedFraction, 0f)
        assertEquals(0f, StorageUsage("/neg-avail", availableBytes = -1L, totalBytes = 100L).usedFraction, 0f)
        assertEquals(1f, StorageUsage("/full", availableBytes = 0L, totalBytes = 1000L).usedFraction, 0f)
        assertEquals(0f, StorageUsage("/empty", availableBytes = 1000L, totalBytes = 1000L).usedFraction, 0f)
        assertEquals(0f, StorageUsage("/clamped-low", availableBytes = 1500L, totalBytes = 1000L).usedFraction, 0f)
        assertEquals(0.75f, StorageUsage("/partial", availableBytes = 250L, totalBytes = 1000L).usedFraction, 0.0001f)
    }
}
