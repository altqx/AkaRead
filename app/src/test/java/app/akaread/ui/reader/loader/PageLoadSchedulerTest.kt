package app.akaread.ui.reader.loader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageLoadSchedulerTest {
    @Test
    fun chunkedLoadWavesGrowFromOneToFiveAndBoundRemainder() {
        val waves = PageLoadScheduler.chunkedLoadWaves((0 until 20).toList())

        assertEquals(listOf(1, 2, 3, 4, 5, 5), waves.map { it.size })
        assertEquals((0 until 20).toList(), waves.flatten())
        assertEquals(emptyList<List<Int>>(), PageLoadScheduler.chunkedLoadWaves(emptyList()))
        assertEquals(listOf(listOf(0), listOf(1, 2)), PageLoadScheduler.chunkedLoadWaves(listOf(0, 1, 2)))
    }

    @Test
    fun chunkedLoadWavesRejectInvalidBounds() {
        assertThrowsIllegalArgument { PageLoadScheduler.chunkedLoadWaves(listOf(0), startSize = 0) }
        assertThrowsIllegalArgument { PageLoadScheduler.chunkedLoadWaves(listOf(0), startSize = 3, maxSize = 2) }
    }

    @Test
    fun planPrioritizedIndicesOrdersAroundSelectedPageAndHandlesScrubsAndBounds() {
        val middle =
            PageLoadScheduler.planPrioritizedIndices(
                totalPages = 10,
                currentIndex = 5,
                window = 0 until 10,
            )
        assertEquals(listOf(5, 6, 4, 7, 8, 9, 3, 2, 1, 0), middle)

        val scrubbedToEnd =
            PageLoadScheduler.planPrioritizedIndices(
                totalPages = 10,
                currentIndex = 9,
                window = 0 until 10,
            )
        assertEquals(listOf(9, 8, 7, 6, 5, 4, 3, 2, 1, 0), scrubbedToEnd)

        val atStart =
            PageLoadScheduler.planPrioritizedIndices(
                totalPages = 6,
                currentIndex = 0,
                window = 0 until 6,
            )
        assertEquals(listOf(0, 1, 2, 3, 4, 5), atStart)

        assertEquals(
            emptyList<Int>(),
            PageLoadScheduler.planPrioritizedIndices(totalPages = 0, currentIndex = 0, window = IntRange.EMPTY),
        )
        assertEquals(
            listOf(5, 4, 3, 2, 1, 0),
            PageLoadScheduler.planPrioritizedIndices(totalPages = 6, currentIndex = 99, window = 0 until 6),
        )
    }

    @Test
    fun loadAheadCapAndWindowRespectWifiOnlyMeteredStateAndPreloadSize() {
        assertFalse(
            PageLoadScheduler.isLoadAheadCapped(
                loadAheadOnlyOverWifi = false,
                isConnectedToWifi = false,
                isActiveNetworkMetered = true,
            ),
        )
        assertFalse(
            PageLoadScheduler.isLoadAheadCapped(
                loadAheadOnlyOverWifi = true,
                isConnectedToWifi = true,
                isActiveNetworkMetered = false,
            ),
        )
        assertTrue(
            PageLoadScheduler.isLoadAheadCapped(
                loadAheadOnlyOverWifi = true,
                isConnectedToWifi = false,
                isActiveNetworkMetered = false,
            ),
        )
        assertTrue(
            PageLoadScheduler.isLoadAheadCapped(
                loadAheadOnlyOverWifi = true,
                isConnectedToWifi = true,
                isActiveNetworkMetered = true,
            ),
        )

        assertEquals(
            8..16,
            PageLoadScheduler.computeLoadAheadWindow(
                totalPages = 30,
                currentIndex = 10,
                preloadSize = 6,
                isLoadAheadCapped = false,
            ),
        )
        assertEquals(
            0..6,
            PageLoadScheduler.computeLoadAheadWindow(
                totalPages = 30,
                currentIndex = 0,
                preloadSize = 6,
                isLoadAheadCapped = false,
            ),
        )
        assertEquals(
            8..11,
            PageLoadScheduler.computeLoadAheadWindow(
                totalPages = 30,
                currentIndex = 10,
                preloadSize = 0,
                isLoadAheadCapped = false,
            ),
        )
        assertEquals(
            8..29,
            PageLoadScheduler.computeLoadAheadWindow(
                totalPages = 30,
                currentIndex = 10,
                preloadSize = Int.MAX_VALUE,
                isLoadAheadCapped = false,
            ),
        )
        assertEquals(
            9..14,
            PageLoadScheduler.computeLoadAheadWindow(
                totalPages = 30,
                currentIndex = 10,
                preloadSize = 12,
                isLoadAheadCapped = true,
            ),
        )
        assertEquals(
            9..12,
            PageLoadScheduler.computeLoadAheadWindow(
                totalPages = 30,
                currentIndex = 10,
                preloadSize = 2,
                isLoadAheadCapped = true,
            ),
        )
        assertEquals(
            0..4,
            PageLoadScheduler.computeLoadAheadWindow(
                totalPages = 30,
                currentIndex = 0,
                preloadSize = 8,
                isLoadAheadCapped = true,
            ),
        )
        assertEquals(
            IntRange.EMPTY,
            PageLoadScheduler.computeLoadAheadWindow(
                totalPages = 0,
                currentIndex = 0,
                preloadSize = 6,
                isLoadAheadCapped = true,
            ),
        )
    }

    @Test
    fun readyPagesAreSkippedAndActiveWaveIndicesRetainOnlyNearWaves() {
        val ready = setOf(5, 6, 8)
        val window =
            PageLoadScheduler.computeLoadAheadWindow(
                totalPages = 15,
                currentIndex = 5,
                preloadSize = 6,
                isLoadAheadCapped = false,
            )
        assertEquals(3..11, window)
        val planned =
            PageLoadScheduler.planPrioritizedIndices(
                totalPages = 15,
                currentIndex = 5,
                window = window,
                isAlreadyReady = { it in ready },
            )
        assertEquals(listOf(4, 7, 9, 10, 11, 3), planned)

        val waves = PageLoadScheduler.chunkedLoadWaves(planned)
        assertEquals(listOf(listOf(4), listOf(7, 9), listOf(10, 11, 3)), waves)
        assertEquals(setOf(4, 7, 9, 10, 11, 3), PageLoadScheduler.activeWaveIndices(waves))
        assertEquals(emptySet<Int>(), PageLoadScheduler.activeWaveIndices(waves, retainedWaves = 0))
    }

    @Test
    fun boundedSlidingWindowPreventsSelfEvictionOnLargeHdChapters() {
        val cacheCapacityPages = (146.5 / 2.2).toInt()
        for (totalPages in listOf(120, 200)) {
            val lru = LinkedHashMap<Int, Unit>(cacheCapacityPages + 1, 0.75f, true)
            var selfEvictionStalls = 0
            var totalDownloads = 0

            for (current in 0 until totalPages) {
                if (current > 0 && !lru.containsKey(current)) {
                    selfEvictionStalls++
                }
                val window =
                    PageLoadScheduler.computeLoadAheadWindow(
                        totalPages = totalPages,
                        currentIndex = current,
                        preloadSize = 6,
                        isLoadAheadCapped = false,
                    )
                val planned =
                    PageLoadScheduler.planPrioritizedIndices(
                        totalPages = totalPages,
                        currentIndex = current,
                        window = window,
                        isAlreadyReady = { lru.containsKey(it) },
                    )
                for (index in planned) {
                    if (!lru.containsKey(index)) {
                        totalDownloads++
                        lru[index] = Unit
                        while (lru.size > cacheCapacityPages) {
                            lru.remove(lru.keys.first())
                        }
                    }
                }
            }

            assertEquals("Expected zero self-eviction stalls for $totalPages-page chapter", 0, selfEvictionStalls)
            assertEquals("Each page should be downloaded exactly once", totalPages, totalDownloads)
        }
    }

    private fun assertThrowsIllegalArgument(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            return
        }
    }
}
