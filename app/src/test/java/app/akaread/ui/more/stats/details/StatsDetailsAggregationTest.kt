package app.akaread.ui.more.stats.details

import app.akaread.data.database.models.LibraryManga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class StatsDetailsAggregationTest {
    @Test
    fun groupMangasByTagMatchesLegacyGroupingCasingAndDeduplication() {
        val m1 =
            LibraryManga().apply {
                id = 1L
                genre = "Action, drama, ACTION"
            }
        val m2 =
            LibraryManga().apply {
                id = 2L
                genre = "action, Comedy"
            }
        val m3 =
            LibraryManga().apply {
                id = 3L
                genre = "DRAMA, Sci-Fi"
            }
        val m4 =
            LibraryManga().apply {
                id = 4L
                genre = null
            }
        val mangas = listOf(m1, m2, m3, m4)

        val grouped = groupMangasByTag(mangas)

        val legacyTags = mangas.flatMap { it.genres }.distinctBy { it.uppercase() }
        val expected =
            legacyTags.map { tag ->
                tag to mangas.filter { it.genres.any { mangaTag -> mangaTag.equals(tag, ignoreCase = true) } }
            }

        assertEquals(expected.map { it.first }, grouped.map { it.first })
        assertEquals(expected.map { it.second.map { m -> m.id } }, grouped.map { it.second.map { m -> m.id } })
        assertEquals(listOf("Action", "drama", "Comedy", "Sci-Fi"), grouped.map { it.first })
        assertEquals(listOf(1L, 2L), grouped[0].second.map { it.id })
    }

    @Test
    fun resolveStartYearRequiresReadChapterAndPositiveTimestamp() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.set(2023, Calendar.JULY, 15, 12, 0, 0)
        val ts2023 = cal.timeInMillis

        assertEquals(2023, resolveStartYear(hasRead = true, firstReadAt = ts2023, calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))))
        assertNull(resolveStartYear(hasRead = false, firstReadAt = ts2023, calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))))
        assertNull(resolveStartYear(hasRead = true, firstReadAt = null, calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))))
        assertNull(resolveStartYear(hasRead = true, firstReadAt = 0L, calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))))
        assertNull(resolveStartYear(hasRead = true, firstReadAt = -10L, calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))))
    }
}
