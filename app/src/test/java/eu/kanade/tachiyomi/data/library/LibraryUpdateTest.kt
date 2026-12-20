package eu.kanade.tachiyomi.data.library

import android.os.Build
import androidx.work.NetworkType
import eu.kanade.tachiyomi.data.database.models.LibraryManga
import eu.kanade.tachiyomi.data.database.models.MangaImpl
import eu.kanade.tachiyomi.data.preference.DEVICE_BATTERY_NOT_LOW
import eu.kanade.tachiyomi.data.preference.DEVICE_CHARGING
import eu.kanade.tachiyomi.data.preference.DEVICE_NETWORK_NOT_METERED
import eu.kanade.tachiyomi.data.preference.DEVICE_ONLY_ON_WIFI
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryUpdateTest {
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
    fun retriesForNetworkRestrictionsOnlyBelowApi28() {
        var wifiChecked = false
        var meteredChecked = false

        assertFalse(
            shouldRetryForNetworkRestrictions(
                sdkInt = Build.VERSION_CODES.P,
                restrictions = setOf(DEVICE_ONLY_ON_WIFI, DEVICE_NETWORK_NOT_METERED),
                isConnectedToWifi = {
                    wifiChecked = true
                    false
                },
                isActiveNetworkMetered = {
                    meteredChecked = true
                    true
                },
            ),
        )
        assertFalse(wifiChecked)
        assertFalse(meteredChecked)

        assertTrue(
            shouldRetryForNetworkRestrictions(
                sdkInt = Build.VERSION_CODES.O_MR1,
                restrictions = setOf(DEVICE_ONLY_ON_WIFI),
                isConnectedToWifi = { false },
                isActiveNetworkMetered = { false },
            ),
        )
        assertTrue(
            shouldRetryForNetworkRestrictions(
                sdkInt = Build.VERSION_CODES.O_MR1,
                restrictions = setOf(DEVICE_NETWORK_NOT_METERED),
                isConnectedToWifi = { true },
                isActiveNetworkMetered = { true },
            ),
        )
        assertFalse(
            shouldRetryForNetworkRestrictions(
                sdkInt = Build.VERSION_CODES.O_MR1,
                restrictions = setOf(DEVICE_ONLY_ON_WIFI, DEVICE_NETWORK_NOT_METERED),
                isConnectedToWifi = { true },
                isActiveNetworkMetered = { false },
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
