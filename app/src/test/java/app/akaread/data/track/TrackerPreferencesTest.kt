package app.akaread.data.track

import app.akaread.data.database.models.Track
import app.akaread.data.preference.InMemoryPreferenceStore
import app.akaread.data.track.kitsu.Kitsu
import app.akaread.data.track.kitsu.toKitsuScore
import app.akaread.data.track.mangabaka.MangaBaka
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerPreferencesTest {
    @Test
    fun kitsuSimpleRatingConvertsAndRoundsDown() {
        val scores = Kitsu.getScoreList(Kitsu.RATING_SIMPLE)
        assertEquals(listOf("-", "😡", "😐", "😊", "😀"), scores)

        val expectedTenScale = listOf(0f, 1f, 4f, 7f, 10f)
        expectedTenScale.forEachIndexed { index, expectedScore ->
            assertEquals(expectedScore, Kitsu.indexToScore(index, Kitsu.RATING_SIMPLE), 0.0001f)
            assertEquals(scores[index], Kitsu.displayScore(expectedScore, Kitsu.RATING_SIMPLE))
            assertEquals(expectedScore, Kitsu.get10PointScore(expectedScore), 0.0001f)
        }

        assertEquals("-", Kitsu.displayScore(-1f, Kitsu.RATING_SIMPLE))
        assertEquals("-", Kitsu.displayScore(0.5f, Kitsu.RATING_SIMPLE))
        assertEquals("😡", Kitsu.displayScore(3.5f, Kitsu.RATING_SIMPLE))
        assertEquals("😐", Kitsu.displayScore(6.5f, Kitsu.RATING_SIMPLE))
        assertEquals("😊", Kitsu.displayScore(9.5f, Kitsu.RATING_SIMPLE))

        assertNull(Track.create(TrackManager.KITSU).apply { score = Kitsu.indexToScore(0, Kitsu.RATING_SIMPLE) }.toKitsuScore())
        assertEquals("2", Track.create(TrackManager.KITSU).apply { score = Kitsu.indexToScore(1, Kitsu.RATING_SIMPLE) }.toKitsuScore())
        assertEquals("8", Track.create(TrackManager.KITSU).apply { score = Kitsu.indexToScore(2, Kitsu.RATING_SIMPLE) }.toKitsuScore())
        assertEquals("14", Track.create(TrackManager.KITSU).apply { score = Kitsu.indexToScore(3, Kitsu.RATING_SIMPLE) }.toKitsuScore())
        assertEquals("20", Track.create(TrackManager.KITSU).apply { score = Kitsu.indexToScore(4, Kitsu.RATING_SIMPLE) }.toKitsuScore())
    }

    @Test
    fun kitsuRegularRatingConvertsAndRoundsDown() {
        val scores = Kitsu.getScoreList(Kitsu.RATING_REGULAR)
        assertEquals(
            listOf("0 ★", "0.5 ★", "1 ★", "1.5 ★", "2 ★", "2.5 ★", "3 ★", "3.5 ★", "4 ★", "4.5 ★", "5 ★"),
            scores,
        )

        for (index in 0..10) {
            val expectedScore = index.toFloat()
            assertEquals(expectedScore, Kitsu.indexToScore(index, Kitsu.RATING_REGULAR), 0.0001f)
            assertEquals(scores[index], Kitsu.displayScore(expectedScore, Kitsu.RATING_REGULAR))
            assertEquals(expectedScore, Kitsu.get10PointScore(expectedScore), 0.0001f)
        }

        assertEquals("0 ★", Kitsu.displayScore(-1f, Kitsu.RATING_REGULAR))
        assertEquals("0.5 ★", Kitsu.displayScore(1.5f, Kitsu.RATING_REGULAR))
        assertEquals("4.5 ★", Kitsu.displayScore(9.5f, Kitsu.RATING_REGULAR))
        assertEquals("18", Track.create(TrackManager.KITSU).apply { score = Kitsu.indexToScore(9, Kitsu.RATING_REGULAR) }.toKitsuScore())
    }

    @Test
    fun kitsuAdvancedRatingConvertsFullScaleAndNormalizesCase() {
        val scores = Kitsu.getScoreList("ADVANCED")
        assertEquals(20, scores.size)
        assertEquals("0", scores[0])
        assertEquals("1", scores[1])
        assertEquals("1.5", scores[2])
        assertEquals("9.5", scores[18])
        assertEquals("10", scores[19])

        assertEquals(0f, Kitsu.indexToScore(0, Kitsu.RATING_ADVANCED), 0.0001f)
        for (index in 1..19) {
            val expectedScore = (index + 1) / 2f
            assertEquals(expectedScore, Kitsu.indexToScore(index, Kitsu.RATING_ADVANCED), 0.0001f)
            assertEquals(scores[index], Kitsu.displayScore(expectedScore, Kitsu.RATING_ADVANCED))
            assertEquals(expectedScore, Kitsu.get10PointScore(expectedScore), 0.0001f)
            assertEquals((index + 1).toString(), Track.create(TrackManager.KITSU).apply { score = expectedScore }.toKitsuScore())
        }

        assertEquals(Kitsu.RATING_SIMPLE, Kitsu.normalizeScoreType("Simple"))
        assertEquals(Kitsu.RATING_REGULAR, Kitsu.normalizeScoreType("REGULAR"))
        assertEquals(Kitsu.RATING_ADVANCED, Kitsu.normalizeScoreType("unknown"))
        assertEquals(Kitsu.RATING_ADVANCED, Kitsu.normalizeScoreType(null))
    }

    @Test(expected = IllegalArgumentException::class)
    fun kitsuRejectsUnknownScoreType() {
        Kitsu.getScoreList("invalid")
    }

    @Test
    fun mangaBakaDefaultStatusMapsAndNormalizes() {
        assertEquals(MangaBaka.CONSIDERING, MangaBaka.defaultStatusFromPref(MangaBaka.PREF_CONSIDERING))
        assertEquals(MangaBaka.CONSIDERING, MangaBaka.defaultStatusFromPref("CONSIDERING"))
        assertEquals(MangaBaka.PLAN_TO_READ, MangaBaka.defaultStatusFromPref(MangaBaka.PREF_PTR))
        assertEquals(MangaBaka.PLAN_TO_READ, MangaBaka.defaultStatusFromPref("unexpected"))
        assertEquals(MangaBaka.PLAN_TO_READ, MangaBaka.defaultStatusFromPref(null))

        assertEquals(MangaBaka.PREF_CONSIDERING, MangaBaka.normalizeDefaultStatus("Considering"))
        assertEquals(MangaBaka.PREF_PTR, MangaBaka.normalizeDefaultStatus("PLAN_TO_READ"))
        assertEquals(MangaBaka.PREF_PTR, MangaBaka.normalizeDefaultStatus("other"))
        assertEquals(MangaBaka.PREF_PTR, MangaBaka.normalizeDefaultStatus(null))
    }

    @Test
    fun loggedServiceIdsChecksPreferencesWithoutInstantiatingTrackServices() {
        val store = InMemoryPreferenceStore()
        assertEquals(emptySet<Int>(), TrackManager.loggedServiceIds(store))
        assertFalse(TrackManager.hasLoggedServices(store))

        store.getString(TrackPreferences.trackUsername(TrackManager.KOMGA), "").set("user")
        assertEquals(emptySet<Int>(), TrackManager.loggedServiceIds(store))
        assertFalse(TrackManager.hasLoggedServices(store))

        store.getString(TrackPreferences.trackPassword(TrackManager.KOMGA), "").set("secret")
        store.getString(TrackPreferences.trackUsername(TrackManager.ANILIST), "").set("anilist-user")
        store.getString(TrackPreferences.trackPassword(TrackManager.ANILIST), "").set("token")
        assertEquals(setOf(TrackManager.KOMGA, TrackManager.ANILIST), TrackManager.loggedServiceIds(store))
        assertTrue(TrackManager.hasLoggedServices(store))

        store.getString(TrackPreferences.trackPassword(TrackManager.KOMGA), "").set("")
        assertEquals(setOf(TrackManager.ANILIST), TrackManager.loggedServiceIds(store))
    }
}
