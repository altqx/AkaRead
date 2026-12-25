package app.akaread.data.library

import androidx.work.NetworkType
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.MangaImpl
import app.akaread.data.preference.DEVICE_BATTERY_NOT_LOW
import app.akaread.data.preference.DEVICE_CHARGING
import app.akaread.data.preference.DEVICE_NETWORK_NOT_METERED
import app.akaread.data.preference.DEVICE_ONLY_ON_WIFI
import app.akaread.data.preference.MANGA_OUTSIDE_RELEASE_PERIOD
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class LibraryUpdateTest {
    @get:Rule
    val tempFolder = TemporaryFolder()
    @Test
    fun resolvesConstraintsForRestrictionCombinations() {
        assertEquals(
            LibraryUpdateConstraintSpec(
                fallbackNetworkType = NetworkType.CONNECTED,
                requireWifi = false,
                requireUnmetered = false,
                requiresCharging = false,
                requiresBatteryNotLow = false,
            ),
            resolveLibraryUpdateConstraints(emptySet()),
        )

        assertEquals(
            LibraryUpdateConstraintSpec(
                fallbackNetworkType = NetworkType.CONNECTED,
                requireWifi = true,
                requireUnmetered = false,
                requiresCharging = true,
                requiresBatteryNotLow = true,
            ),
            resolveLibraryUpdateConstraints(setOf(DEVICE_ONLY_ON_WIFI, DEVICE_CHARGING, DEVICE_BATTERY_NOT_LOW)),
        )

        assertEquals(
            LibraryUpdateConstraintSpec(
                fallbackNetworkType = NetworkType.UNMETERED,
                requireWifi = true,
                requireUnmetered = true,
                requiresCharging = false,
                requiresBatteryNotLow = false,
            ),
            resolveLibraryUpdateConstraints(setOf(DEVICE_ONLY_ON_WIFI, DEVICE_NETWORK_NOT_METERED)),
        )
    }

    @Test
    fun retriesForNetworkRestrictionsOnAllApiLevels() {
        assertTrue(
            shouldRetryForNetworkRestrictions(
                restrictions = setOf(DEVICE_ONLY_ON_WIFI),
                isConnectedToWifi = { false },
                isActiveNetworkMetered = { false },
            ),
        )
        assertTrue(
            shouldRetryForNetworkRestrictions(
                restrictions = setOf(DEVICE_NETWORK_NOT_METERED),
                isConnectedToWifi = { true },
                isActiveNetworkMetered = { true },
            ),
        )
        assertFalse(
            shouldRetryForNetworkRestrictions(
                restrictions = setOf(DEVICE_ONLY_ON_WIFI, DEVICE_NETWORK_NOT_METERED),
                isConnectedToWifi = { true },
                isActiveNetworkMetered = { false },
            ),
        )
        assertFalse(
            shouldRetryForNetworkRestrictions(
                restrictions = emptySet(),
                isConnectedToWifi = { false },
                isActiveNetworkMetered = { true },
            ),
        )
    }

    @Test
    fun computesAutoUpdateInitialDelayAndCalendarMiddleGroundPolicy() {
        val hour = TimeUnit.HOURS.toMillis(1)
        val min = TimeUnit.MINUTES.toMillis(1)
        val now = 100 * hour

        assertEquals(15 * min, computeAutoUpdateInitialDelayMs(intervalHours = 24, lastUpdateTimestampMs = 0L, nowMs = now))
        assertEquals(0L, computeAutoUpdateInitialDelayMs(intervalHours = 12, lastUpdateTimestampMs = now - 15 * hour, nowMs = now))
        assertEquals(4 * hour, computeAutoUpdateInitialDelayMs(intervalHours = 12, lastUpdateTimestampMs = now - 8 * hour, nowMs = now))
        assertEquals(0L, computeAutoUpdateInitialDelayMs(intervalHours = 0, lastUpdateTimestampMs = 0L, nowMs = now))

        val restrictions = setOf(MANGA_OUTSIDE_RELEASE_PERIOD)
        val windowUpper = 10_000L
        assertTrue(
            shouldSkipOutsideReleasePeriod(
                isAutoUpdate = true,
                restrictions = restrictions,
                nextUpdate = 20_000L,
                fetchWindowUpperBound = windowUpper,
            ),
        )
        assertFalse(
            shouldSkipOutsideReleasePeriod(
                isAutoUpdate = false,
                restrictions = restrictions,
                nextUpdate = 20_000L,
                fetchWindowUpperBound = windowUpper,
            ),
        )
        assertFalse(
            shouldSkipOutsideReleasePeriod(
                isAutoUpdate = true,
                restrictions = restrictions,
                nextUpdate = 5_000L,
                fetchWindowUpperBound = windowUpper,
            ),
        )
        assertFalse(
            shouldSkipOutsideReleasePeriod(
                isAutoUpdate = true,
                restrictions = restrictions,
                nextUpdate = 0L,
                fetchWindowUpperBound = windowUpper,
            ),
        )
    }

    @Test
    fun throttlesIntermediateProgressNotificationsButAlwaysEmitsFirstAndLast() {
        assertTrue(shouldEmitProgressNotification(current = 0, total = 10, nowMs = 100L, lastEmitMs = null))
        assertTrue(shouldEmitProgressNotification(current = 2, total = 10, nowMs = 100L, lastEmitMs = null))
        assertTrue(shouldEmitProgressNotification(current = 0, total = 10, nowMs = 150L, lastEmitMs = 100L))
        assertFalse(shouldEmitProgressNotification(current = 1, total = 10, nowMs = 599L, lastEmitMs = 100L))
        assertTrue(shouldEmitProgressNotification(current = 1, total = 10, nowMs = 600L, lastEmitMs = 100L))
        assertTrue(shouldEmitProgressNotification(current = 9, total = 10, nowMs = 610L, lastEmitMs = 600L))
        assertTrue(shouldEmitProgressNotification(current = 10, total = 10, nowMs = 610L, lastEmitMs = 600L))
        assertTrue(shouldEmitProgressNotification(current = 0, total = 0, nowMs = 100L, lastEmitMs = 100L))
    }

    @Test
    fun ordersSourceGroupsByLargestCountFirst() {
        val m1 = libraryManga(id = 1L, source = 10L)
        val m2 = libraryManga(id = 2L, source = 20L)
        val m3 = libraryManga(id = 3L, source = 30L)
        val m4 = libraryManga(id = 4L, source = 20L)
        val m5 = libraryManga(id = 5L, source = 40L)
        val m6 = libraryManga(id = 6L, source = 30L)
        val m7 = libraryManga(id = 7L, source = 20L)
        val m8 = libraryManga(id = 8L, source = 40L)
        val m9 = libraryManga(id = 9L, source = 40L)

        val ordered = orderLibraryUpdateGroups(listOf(m1, m2, m3, m4, m5, m6, m7, m8, m9))
        assertEquals(listOf(20L, 40L, 30L, 10L), ordered.map { it.first })
        assertEquals(listOf(2L, 4L, 7L), ordered[0].second.map { it.id })
        assertEquals(listOf(5L, 8L, 9L), ordered[1].second.map { it.id })
        assertEquals(listOf(3L, 6L), ordered[2].second.map { it.id })
        assertEquals(listOf(1L), ordered[3].second.map { it.id })
        assertEquals(emptyList<Pair<Long, List<LibraryManga>>>(), orderLibraryUpdateGroups(emptyList<LibraryManga>()))

        val future = libraryManga(id = 10L, source = 99L).apply { next_update = 50_000L }
        val unscheduled = libraryManga(id = 11L, source = 99L).apply { next_update = 0L }
        val overdue = libraryManga(id = 12L, source = 99L).apply { next_update = 1_000L }
        val dueToday = libraryManga(id = 13L, source = 99L).apply { next_update = 8_000L }
        val prioritized = orderLibraryUpdateGroups(listOf(future, unscheduled, dueToday, overdue), fetchWindowUpperBound = 10_000L)
        assertEquals(listOf(12L, 13L, 11L, 10L), prioritized.single().second.map { it.id })
    }

    @Test
    fun gatesMetadataRefreshDuringAndAfterChapterUpdate() {
        assertFalse(
            shouldFetchDetailsDuringChapterUpdate(
                autoUpdateMetadata = false,
                refreshCoversToo = false,
                sourceOverridesGetMangaUpdate = true,
            ),
        )
        assertTrue(
            shouldFetchDetailsDuringChapterUpdate(
                autoUpdateMetadata = false,
                refreshCoversToo = true,
                sourceOverridesGetMangaUpdate = true,
            ),
        )
        assertTrue(
            shouldFetchDetailsDuringChapterUpdate(
                autoUpdateMetadata = true,
                refreshCoversToo = false,
                sourceOverridesGetMangaUpdate = true,
            ),
        )
        assertTrue(
            shouldFetchDetailsDuringChapterUpdate(autoUpdateMetadata = true, refreshCoversToo = true, sourceOverridesGetMangaUpdate = true),
        )
        assertFalse(
            shouldFetchDetailsDuringChapterUpdate(
                autoUpdateMetadata = true,
                refreshCoversToo = true,
                sourceOverridesGetMangaUpdate = false,
            ),
        )

        val withNewChapters = libraryManga(id = 1L, source = 10L)
        val noNewChapters = libraryManga(id = 2L, source = 10L)
        val alreadyRefreshed = libraryManga(id = 3L, source = 10L)
        val failed = libraryManga(id = 4L, source = 10L)
        val all = listOf(withNewChapters, noNewChapters, alreadyRefreshed, failed)

        assertEquals(
            emptyList<LibraryManga>(),
            selectRemainingDetailsToRefresh(
                autoUpdateMetadata = false,
                refreshCoversToo = false,
                updatedManga = all,
                mangaWithNewChapters = listOf(withNewChapters, alreadyRefreshed),
                failedManga = setOf(failed),
                alreadyRefreshedIds = setOf(3L),
            ),
        )
        assertEquals(
            listOf(withNewChapters),
            selectRemainingDetailsToRefresh(
                autoUpdateMetadata = false,
                refreshCoversToo = true,
                updatedManga = all,
                mangaWithNewChapters = listOf(withNewChapters, alreadyRefreshed),
                failedManga = setOf(failed),
                alreadyRefreshedIds = setOf(3L),
            ),
        )
        assertEquals(
            listOf(withNewChapters, noNewChapters),
            selectRemainingDetailsToRefresh(
                autoUpdateMetadata = true,
                refreshCoversToo = false,
                updatedManga = all,
                mangaWithNewChapters = emptyList(),
                failedManga = setOf(failed),
                alreadyRefreshedIds = setOf(3L),
            ),
        )
        assertEquals(
            listOf(withNewChapters, noNewChapters),
            selectRemainingDetailsToRefresh(
                autoUpdateMetadata = true,
                refreshCoversToo = true,
                updatedManga = all,
                mangaWithNewChapters = listOf(withNewChapters),
                failedManga = setOf(failed),
                alreadyRefreshedIds = setOf(3L),
            ),
        )
    }

    @Test
    fun gatesTitleUpdatesAndPreservesOriginalTitleWhenDisabled() {
        assertFalse(shouldUpdateMangaTitle(autoUpdateMangaTitles = false, hasCustomTitle = false, isFavorite = true))
        assertFalse(shouldUpdateMangaTitle(autoUpdateMangaTitles = true, hasCustomTitle = true, isFavorite = true))
        assertFalse(shouldUpdateMangaTitle(autoUpdateMangaTitles = true, hasCustomTitle = true, isFavorite = false))
        assertTrue(shouldUpdateMangaTitle(autoUpdateMangaTitles = true, hasCustomTitle = false, isFavorite = true))
        assertTrue(shouldUpdateMangaTitle(autoUpdateMangaTitles = false, hasCustomTitle = false, isFavorite = false))

        val local =
            libraryManga(id = 1L, source = 10L).apply {
                title = "Original Title"
                author = "Old Author"
                description = "Old Description"
                thumbnail_url = "https://example.com/old.jpg"
                status = SManga.ONGOING
                update_strategy = UpdateStrategy.ALWAYS_UPDATE
                initialized = false
            }
        val remote =
            MangaImpl().apply {
                url = local.url
                title = "Renamed Source Title"
                author = "New Author"
                artist = "New Artist"
                description = "New Description"
                genre = "Action, Fantasy"
                thumbnail_url = "https://example.com/new.jpg"
                status = SManga.COMPLETED
                update_strategy = UpdateStrategy.ONLY_FETCH_ONCE
                initialized = true
            }

        local.copyFrom(remote, updateTitle = false)

        assertEquals("Original Title", local.originalTitle)
        assertEquals("New Author", local.originalAuthor)
        assertEquals("New Artist", local.originalArtist)
        assertEquals("New Description", local.originalDescription)
        assertEquals("Action, Fantasy", local.originalGenre)
        assertEquals("https://example.com/new.jpg", local.thumbnail_url)
        assertEquals(SManga.COMPLETED, local.originalStatus)
        assertEquals(UpdateStrategy.ONLY_FETCH_ONCE, local.update_strategy)
        assertTrue(local.initialized)
    }

    @Test
    fun skipsUnchangedCoverRefreshOnlyWhenCachedFileIsNonEmptyOrUrlEmpty() {
        val nonEmptyCover = tempFolder.newFile("cover.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val emptyCover = tempFolder.newFile("empty.jpg")
        val missingCover = File(tempFolder.root, "missing.jpg")
        val url = "https://cdn.example/cover.jpg"

        assertTrue(shouldSkipUnchangedCoverRefresh(url, url, nonEmptyCover))
        assertFalse(shouldSkipUnchangedCoverRefresh(url, url, emptyCover))
        assertFalse(shouldSkipUnchangedCoverRefresh(url, url, missingCover))
        assertFalse(shouldSkipUnchangedCoverRefresh(url, url, null))
        assertFalse(shouldSkipUnchangedCoverRefresh(url, "https://cdn.example/new.jpg", nonEmptyCover))
        assertTrue(shouldSkipUnchangedCoverRefresh(null, null, missingCover))
        assertTrue(shouldSkipUnchangedCoverRefresh("", "", missingCover))
        assertFalse(shouldSkipUnchangedCoverRefresh(null, url, nonEmptyCover))
    }

    @Test
    fun boundedTrackerSyncCapsPerServiceConcurrencyRunsServicesInParallelAndRespectsStop() =
        runBlocking(Dispatchers.Default) {
            val items = (1..16).map { id -> id to listOf(1, 2) }
            val perServiceActive = ConcurrentHashMap<Int, AtomicInteger>()
            val perServicePeak = ConcurrentHashMap<Int, AtomicInteger>()
            val totalActive = AtomicInteger(0)
            val totalPeak = AtomicInteger(0)
            val completed = ConcurrentHashMap.newKeySet<Pair<Int, Int>>()
            val gate = CompletableDeferred<Unit>()
            val reachedFour = AtomicInteger(0)

            executeBoundedTrackerSync(
                items = items,
                serviceIdOf = { it },
                maxConcurrentPerService = 2,
                isCancelledOrStopped = { false },
                onTrackRefresh = { mangaId, serviceId ->
                    val svcActive = perServiceActive.computeIfAbsent(serviceId) { AtomicInteger(0) }.incrementAndGet()
                    perServicePeak.computeIfAbsent(serviceId) { AtomicInteger(0) }.accumulateAndGet(svcActive, ::maxOf)
                    val allActive = totalActive.incrementAndGet()
                    totalPeak.accumulateAndGet(allActive, ::maxOf)
                    if (reachedFour.incrementAndGet() == 4) {
                        gate.complete(Unit)
                    }
                    gate.await()
                    completed.add(mangaId to serviceId)
                    totalActive.decrementAndGet()
                    perServiceActive[serviceId]!!.decrementAndGet()
                },
            )

            assertEquals(32, completed.size)
            assertTrue((perServicePeak[1]?.get() ?: 0) <= 2)
            assertTrue((perServicePeak[2]?.get() ?: 0) <= 2)
            assertEquals(4, totalPeak.get())

            val processed = AtomicInteger(0)
            executeBoundedTrackerSync(
                items = (1..20).map { it to listOf(1) },
                serviceIdOf = { it },
                maxConcurrentPerService = 1,
                isCancelledOrStopped = { processed.get() >= 3 },
                onTrackRefresh = { _, _ -> processed.incrementAndGet() },
            )
            assertEquals(3, processed.get())
        }

    private fun libraryManga(
        id: Long,
        source: Long,
    ): LibraryManga =
        LibraryManga().apply {
            this.id = id
            this.source = source
            url = "/manga/$id"
            title = "Manga $id"
            favorite = false
        }
}
