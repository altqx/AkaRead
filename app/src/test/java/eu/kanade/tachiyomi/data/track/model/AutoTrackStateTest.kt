package eu.kanade.tachiyomi.data.track.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoTrackStateTest {
    @Test
    fun `legacy boolean migrates cleanly to always or never`() {
        assertEquals(AutoTrackState.ALWAYS, AutoTrackState.fromLegacyBoolean(true))
        assertEquals(AutoTrackState.NEVER, AutoTrackState.fromLegacyBoolean(false))
        assertEquals(
            listOf(AutoTrackState.ALWAYS, AutoTrackState.ASK, AutoTrackState.NEVER),
            AutoTrackState.entries,
        )
    }

    @Test
    fun `preference value resolves explicit states and falls back to legacy boolean`() {
        assertEquals(AutoTrackState.ALWAYS, AutoTrackState.fromPreferenceValue("ALWAYS", legacyEnabled = false))
        assertEquals(AutoTrackState.ASK, AutoTrackState.fromPreferenceValue("ask", legacyEnabled = false))
        assertEquals(AutoTrackState.NEVER, AutoTrackState.fromPreferenceValue("NEVER", legacyEnabled = true))
        assertEquals(AutoTrackState.ALWAYS, AutoTrackState.fromPreferenceValue(null, legacyEnabled = true))
        assertEquals(AutoTrackState.NEVER, AutoTrackState.fromPreferenceValue(null, legacyEnabled = false))
        assertEquals(AutoTrackState.ALWAYS, AutoTrackState.fromPreferenceValue("invalid", legacyEnabled = true))
        assertEquals(AutoTrackState.NEVER, AutoTrackState.fromPreferenceValue("", legacyEnabled = false))
    }
}
