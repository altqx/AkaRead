package eu.kanade.tachiyomi.data.library

import android.os.Build
import androidx.work.NetworkType
import eu.kanade.tachiyomi.data.preference.DEVICE_BATTERY_NOT_LOW
import eu.kanade.tachiyomi.data.preference.DEVICE_CHARGING
import eu.kanade.tachiyomi.data.preference.DEVICE_NETWORK_NOT_METERED
import eu.kanade.tachiyomi.data.preference.DEVICE_ONLY_ON_WIFI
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
}
