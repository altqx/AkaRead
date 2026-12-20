package app.akaread.data.track

import eu.kanade.tachiyomi.source.model.SManga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerAutoBinderTest {
    @Test
    fun trackerIdForMapsAllSupportedTrackersAndRejectsUnsupported() {
        val expected =
            mapOf(
                SManga.Tracker.MyAnimeList to TrackManager.MYANIMELIST,
                SManga.Tracker.AniList to TrackManager.ANILIST,
                SManga.Tracker.Kitsu to TrackManager.KITSU,
                SManga.Tracker.Shikimori to TrackManager.SHIKIMORI,
                SManga.Tracker.Bangumi to TrackManager.BANGUMI,
                SManga.Tracker.MangaUpdates to TrackManager.MANGA_UPDATES,
                SManga.Tracker.Hikka to TrackManager.HIKKA,
                SManga.Tracker.MangaBaka to TrackManager.MANGABAKA,
                SManga.Tracker.Comick to TrackManager.COMICK,
                SManga.Tracker.AnimePlanet to null,
                SManga.Tracker.NovelUpdates to null,
            )

        assertEquals(11, SManga.Tracker.entries.size)
        assertEquals(SManga.Tracker.entries.toSet(), expected.keys)

        for ((tracker, expectedId) in expected) {
            assertEquals("Unexpected tracker ID for $tracker", expectedId, trackerIdFor(tracker))
        }
        assertNull(trackerIdFor(SManga.Tracker.AnimePlanet))
        assertNull(trackerIdFor(SManga.Tracker.NovelUpdates))

        val mappedIds = expected.values.filterNotNull()
        assertEquals(9, mappedIds.size)
        assertEquals(9, mappedIds.toSet().size)
    }

    @Test
    fun selectTrackersToAutoBindFiltersExistingLoggedOutBlankAndUnmapped() {
        val sourceTrackers =
            linkedMapOf(
                SManga.Tracker.MyAnimeList to " 13 ",
                SManga.Tracker.AniList to "30013",
                SManga.Tracker.Kitsu to "   ",
                SManga.Tracker.Shikimori to "13",
                SManga.Tracker.MangaUpdates to "g8s832g",
                SManga.Tracker.AnimePlanet to "one-piece",
                SManga.Tracker.NovelUpdates to "one-piece",
                SManga.Tracker.Comick to "",
            )

        val candidates =
            selectTrackersToAutoBind(
                sourceTrackers = sourceTrackers,
                existingSyncIds = setOf(TrackManager.ANILIST),
                loggedInSyncIds =
                    setOf(
                        TrackManager.MYANIMELIST,
                        TrackManager.ANILIST,
                        TrackManager.KITSU,
                        TrackManager.MANGA_UPDATES,
                        TrackManager.COMICK,
                    ),
            )

        assertEquals(
            listOf(
                SManga.Tracker.MyAnimeList to "13",
                SManga.Tracker.MangaUpdates to "g8s832g",
            ),
            candidates,
        )

        assertTrue(
            selectTrackersToAutoBind(
                sourceTrackers = emptyMap(),
                existingSyncIds = emptySet(),
                loggedInSyncIds = setOf(TrackManager.ANILIST),
            ).isEmpty(),
        )
        assertTrue(
            selectTrackersToAutoBind(
                sourceTrackers = mapOf(SManga.Tracker.AniList to "30013"),
                existingSyncIds = emptySet(),
                loggedInSyncIds = emptySet(),
            ).isEmpty(),
        )
        assertTrue(
            selectTrackersToAutoBind(
                sourceTrackers = mapOf(SManga.Tracker.AniList to "30013"),
                existingSyncIds = setOf(TrackManager.ANILIST),
                loggedInSyncIds = setOf(TrackManager.ANILIST),
            ).isEmpty(),
        )
    }
}
