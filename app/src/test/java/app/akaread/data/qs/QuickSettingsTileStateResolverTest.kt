package app.akaread.data.qs

import app.akaread.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickSettingsTileStateResolverTest {
    @Test
    fun resolvesIncognitoStatesAndLockscreenBiometricGuard() {
        val offUnlocked =
            QuickSettingsTileStateResolver.resolveIncognito(
                enabled = false,
                deviceLocked = false,
                biometricsEnabled = true,
            )
        assertEquals(QuickSettingsTileVisualState.INACTIVE, offUnlocked.visualState)
        assertEquals(R.string.sys_qs_tile_incognito_subtitle_off, offUnlocked.subtitleRes)
        assertFalse(offUnlocked.requiresUnlockOnClick)

        val onLockedBiometrics =
            QuickSettingsTileStateResolver.resolveIncognito(
                enabled = true,
                deviceLocked = true,
                biometricsEnabled = true,
            )
        assertEquals(QuickSettingsTileVisualState.ACTIVE, onLockedBiometrics.visualState)
        assertEquals(R.string.sys_qs_tile_incognito_subtitle_on, onLockedBiometrics.subtitleRes)
        assertTrue(onLockedBiometrics.requiresUnlockOnClick)
    }

    @Test
    fun resolvesLibraryUpdateStatesAcrossRunningOfflineAndIdle() {
        val running =
            QuickSettingsTileStateResolver.resolveLibraryUpdate(
                isUpdating = true,
                offlineMode = true,
                deviceLocked = false,
                biometricsEnabled = false,
            )
        assertEquals(QuickSettingsTileVisualState.ACTIVE, running.visualState)
        assertEquals(R.string.sys_qs_tile_update_subtitle_running, running.subtitleRes)

        val offlineIdle =
            QuickSettingsTileStateResolver.resolveLibraryUpdate(
                isUpdating = false,
                offlineMode = true,
                deviceLocked = false,
                biometricsEnabled = false,
            )
        assertEquals(QuickSettingsTileVisualState.UNAVAILABLE, offlineIdle.visualState)
        assertEquals(R.string.sys_qs_tile_offline_subtitle_on, offlineIdle.subtitleRes)

        val onlineIdle =
            QuickSettingsTileStateResolver.resolveLibraryUpdate(
                isUpdating = false,
                offlineMode = false,
                deviceLocked = true,
                biometricsEnabled = true,
            )
        assertEquals(QuickSettingsTileVisualState.INACTIVE, onlineIdle.visualState)
        assertEquals(R.string.sys_qs_tile_update_subtitle_idle, onlineIdle.subtitleRes)
        assertTrue(onlineIdle.requiresUnlockOnClick)
    }

    @Test
    fun resolvesOfflineModeStatesWithoutRequiringUnlock() {
        val enabled = QuickSettingsTileStateResolver.resolveOfflineMode(enabled = true)
        assertEquals(QuickSettingsTileVisualState.ACTIVE, enabled.visualState)
        assertEquals(R.string.sys_qs_tile_offline_subtitle_on, enabled.subtitleRes)
        assertFalse(enabled.requiresUnlockOnClick)

        val disabled = QuickSettingsTileStateResolver.resolveOfflineMode(enabled = false)
        assertEquals(QuickSettingsTileVisualState.INACTIVE, disabled.visualState)
        assertEquals(R.string.sys_qs_tile_offline_subtitle_off, disabled.subtitleRes)
        assertFalse(disabled.requiresUnlockOnClick)
    }
}
