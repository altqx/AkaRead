package eu.kanade.tachiyomi.ui.library

import eu.kanade.tachiyomi.presentation.browse.TriStateFilterState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class LibrarySortAndFilterSupportTest {
    @Test
    fun `per tracker tri state filters support more than five trackers independently`() {
        val loggedTrackers = setOf(1, 2, 3, 4, 5, 7, 10, 11)
        val perTracker =
            mapOf(
                1 to TriStateFilterState.IGNORE,
                2 to TriStateFilterState.IGNORE,
                3 to TriStateFilterState.EXCLUDE,
                4 to TriStateFilterState.IGNORE,
                5 to TriStateFilterState.IGNORE,
                7 to TriStateFilterState.INCLUDE,
                10 to TriStateFilterState.EXCLUDE,
                11 to TriStateFilterState.INCLUDE,
            )

        assertTrue(LibraryTrackerFilter.hasActive(overallTrackedState = 0, perTrackerStates = perTracker))
        assertTrue(LibraryTrackerFilter.matches(setOf(7), 0, perTracker, loggedTrackers))
        assertTrue(LibraryTrackerFilter.matches(setOf(11, 2), 0, perTracker, loggedTrackers))
        assertFalse(LibraryTrackerFilter.matches(setOf(7, 10), 0, perTracker, loggedTrackers))
        assertFalse(LibraryTrackerFilter.matches(setOf(11, 3), 0, perTracker, loggedTrackers))
        assertFalse(LibraryTrackerFilter.matches(setOf(1, 2), 0, perTracker, loggedTrackers))
        assertFalse(LibraryTrackerFilter.matches(emptySet(), 0, perTracker, loggedTrackers))
        assertTrue(LibraryTrackerFilter.matches(setOf(11), 1, perTracker, loggedTrackers))
        assertFalse(LibraryTrackerFilter.matches(setOf(11), 2, perTracker, loggedTrackers))
        assertTrue(LibraryTrackerFilter.matches(emptySet(), 2, emptyMap(), loggedTrackers))
        assertFalse(LibraryTrackerFilter.matches(setOf(11), 2, emptyMap(), loggedTrackers))
        assertFalse(LibraryTrackerFilter.hasActive(0, loggedTrackers.associateWith { TriStateFilterState.IGNORE }))
        assertEquals("pref_filter_tracking_11", LibraryTrackerFilter.prefKey(11))
    }

    @Test
    fun `legacy single tracker filter preserves include and exclude semantics`() {
        val logged = setOf(1, 2, 7, 11)

        assertTrue(LibraryTrackerFilter.matchesLegacy(setOf(11), 1, 11, logged))
        assertFalse(LibraryTrackerFilter.matchesLegacy(setOf(1, 2), 1, 11, logged))
        assertFalse(LibraryTrackerFilter.matchesLegacy(setOf(11), 2, 11, logged))
        assertTrue(LibraryTrackerFilter.matchesLegacy(setOf(1), 2, 11, logged))
        assertTrue(LibraryTrackerFilter.matchesLegacy(emptySet(), 2, null, logged))
        assertFalse(LibraryTrackerFilter.matchesLegacy(setOf(1), 2, null, logged))
        assertTrue(LibraryTrackerFilter.matchesLegacy(emptySet(), 0, 11, logged))
    }

    @Test
    fun `tracker mean normalizes scores and keeps unrated entries at end in both directions`() {
        val malEight = 8f
        val aniListNinety = 90f / 10f
        val mangaBakaSeventy = 70f / 10f
        val mean = LibrarySortComparators.computeTrackerMean(listOf(malEight, aniListNinety, mangaBakaSeventy, 0f))
        assertEquals(8.0f, mean ?: 0f, 0.001f)
        assertNull(LibrarySortComparators.computeTrackerMean(listOf(0f, -1f)))

        val items =
            listOf(
                "untracked" to 0f,
                "mid" to 7.5f,
                "high" to 9.2f,
                "low" to 4.0f,
                "unscored" to 0f,
            )

        val highestFirst =
            items
                .sortedWith { a, b ->
                    val cmp = LibrarySortComparators.compareTrackerMean(a.second, b.second, ascending = true)
                    if (cmp != 0) cmp else a.first.compareTo(b.first)
                }.map { it.first }
        assertEquals(listOf("high", "mid", "low", "unscored", "untracked"), highestFirst)

        val lowestFirst =
            items
                .sortedWith { a, b ->
                    val cmp = LibrarySortComparators.compareTrackerMean(a.second, b.second, ascending = false)
                    if (cmp != 0) cmp else a.first.compareTo(b.first)
                }.map { it.first }
        assertEquals(listOf("low", "mid", "high", "unscored", "untracked"), lowestFirst)
    }

    @Test
    fun `random sort is deterministic per seed and changes on reshuffle`() {
        val ids = (1L..40L).toList()
        val seed = 42
        val ordered = ids.sortedWith { a, b -> LibrarySortComparators.compareRandom(seed, a, b) }
        val orderedFromReversed =
            ids
                .reversed()
                .sortedWith { a, b -> LibrarySortComparators.compareRandom(seed, a, b) }

        assertEquals(ordered, orderedFromReversed)
        assertNotEquals(ids, ordered)

        val nextSeed = LibrarySortComparators.nextRandomSeed(seed, Random(1234))
        assertNotEquals(0, nextSeed)
        assertNotEquals(seed, nextSeed)

        val reshuffled = ids.sortedWith { a, b -> LibrarySortComparators.compareRandom(nextSeed, a, b) }
        assertNotEquals(ordered, reshuffled)
        assertEquals(ids.toSet(), reshuffled.toSet())
    }

    @Test
    fun `latest chapter and last update sort distinctly`() {
        data class Entry(
            val name: String,
            val latestUpload: Long,
            val lastUpdate: Long,
        )

        val a = Entry("A", latestUpload = 1000L, lastUpdate = 5000L)
        val b = Entry("B", latestUpload = 3000L, lastUpdate = 2000L)
        val c = Entry("C", latestUpload = 2000L, lastUpdate = 4000L)
        val entries = listOf(a, b, c)

        assertEquals(
            listOf("B", "C", "A"),
            entries
                .sortedWith { x, y ->
                    LibrarySortComparators.compareLatestChapter(x.latestUpload, y.latestUpload, ascending = true)
                }.map { it.name },
        )
        assertEquals(
            listOf("A", "C", "B"),
            entries
                .sortedWith { x, y ->
                    LibrarySortComparators.compareLatestChapter(x.latestUpload, y.latestUpload, ascending = false)
                }.map { it.name },
        )
        assertEquals(
            listOf("A", "C", "B"),
            entries
                .sortedWith { x, y ->
                    LibrarySortComparators.compareLastUpdate(x.lastUpdate, y.lastUpdate, ascending = true)
                }.map { it.name },
        )
        assertEquals(
            listOf("B", "C", "A"),
            entries
                .sortedWith { x, y ->
                    LibrarySortComparators.compareLastUpdate(x.lastUpdate, y.lastUpdate, ascending = false)
                }.map { it.name },
        )
    }

    @Test
    fun `library sort enum preserves unique values and distinguishes serialized modes`() {
        assertEquals(
            LibrarySort.entries.size,
            LibrarySort.entries
                .map { it.mainValue }
                .toSet()
                .size,
        )
        val nonDnd = LibrarySort.entries.filter { it != LibrarySort.DragAndDrop }
        val chars = nonDnd.flatMap { listOf(it.categoryValue, it.categoryValueDescending) }
        assertEquals(chars.size, chars.toSet().size)
        assertFalse(LibrarySort.DragAndDrop.categoryValue in chars)

        assertEquals(LibrarySort.LastUpdate, LibrarySort.deserialize("LAST_MANGA_UPDATE,DESCENDING"))
        assertEquals(LibrarySort.LatestChapter, LibrarySort.deserialize("LATEST_CHAPTER,DESCENDING"))
        assertEquals(LibrarySort.TrackerMean, LibrarySort.deserialize("TRACKER_MEAN,DESCENDING"))
        assertEquals(LibrarySort.Random, LibrarySort.deserialize("RANDOM,ASCENDING"))

        assertEquals("LAST_MANGA_UPDATE,ASCENDING", LibrarySort.LastUpdate.serialize())
        assertEquals("LATEST_CHAPTER,ASCENDING", LibrarySort.LatestChapter.serialize())
        assertEquals("TRACKER_MEAN,ASCENDING", LibrarySort.TrackerMean.serialize())
        assertEquals("RANDOM,ASCENDING", LibrarySort.Random.serialize())

        assertEquals(LibrarySort.LastUpdate, LibrarySort.valueOf(LibrarySort.LastUpdate.categoryValue))
        assertEquals(LibrarySort.LastUpdate, LibrarySort.valueOf(LibrarySort.LastUpdate.categoryValueDescending))
        assertEquals(LibrarySort.TrackerMean, LibrarySort.valueOf(LibrarySort.TrackerMean.categoryValue))
        assertEquals(LibrarySort.Random, LibrarySort.valueOf(LibrarySort.Random.categoryValue))
    }
}
