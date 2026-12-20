package eu.kanade.tachiyomi.data.download

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class DownloaderPageNumberTest {
    @Test
    fun padsToMinimumThreeDigitsAndExpandsForLargeChapters() {
        assertEquals("000", formatPageNumber(pageNumber = 0, pageCount = 0))
        assertEquals("007", formatPageNumber(pageNumber = 7, pageCount = 50))
        assertEquals("099", formatPageNumber(pageNumber = 99, pageCount = 999))
        assertEquals("0007", formatPageNumber(pageNumber = 7, pageCount = 1000))
        assertEquals("1234", formatPageNumber(pageNumber = 1234, pageCount = 1500))
        assertEquals("00042", formatPageNumber(pageNumber = 42, pageCount = 10000))
    }

    @Test
    fun usesAsciiDigitsRegardlessOfDefaultLocale() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("007", formatPageNumber(pageNumber = 7, pageCount = 20))
            assertEquals("0042", formatPageNumber(pageNumber = 42, pageCount = 1200))
        } finally {
            Locale.setDefault(original)
        }
    }
}
