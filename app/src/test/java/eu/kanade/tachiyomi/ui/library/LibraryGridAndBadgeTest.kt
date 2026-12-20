package eu.kanade.tachiyomi.ui.library

import eu.kanade.tachiyomi.data.backup.BackupConst
import eu.kanade.tachiyomi.data.preference.PreferenceKeys
import eu.kanade.tachiyomi.ui.main.compose.RecentsBadgeSpec
import eu.kanade.tachiyomi.ui.main.compose.resolveRecentsBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryGridAndBadgeTest {
    @Test
    fun resolveGridColumnsHandlesAutoOverridesOrientationAndBounds() {
        assertEquals(
            3,
            LibraryGridColumns.resolve(
                isLandscape = false,
                portraitColumns = 0,
                landscapeColumns = 6,
                autoColumns = 3,
            ),
        )
        assertEquals(
            6,
            LibraryGridColumns.resolve(
                isLandscape = true,
                portraitColumns = 2,
                landscapeColumns = 6,
                autoColumns = 4,
            ),
        )
        assertEquals(
            2,
            LibraryGridColumns.resolve(
                isLandscape = false,
                portraitColumns = 2,
                landscapeColumns = 0,
                autoColumns = 5,
            ),
        )
        assertEquals(
            5,
            LibraryGridColumns.resolve(
                isLandscape = true,
                portraitColumns = 2,
                landscapeColumns = 0,
                autoColumns = 5,
            ),
        )
        assertEquals(
            1,
            LibraryGridColumns.resolve(
                isLandscape = false,
                portraitColumns = -3,
                landscapeColumns = 0,
                autoColumns = 0,
            ),
        )
        assertEquals(
            LibraryGridColumns.MAX_COLUMNS,
            LibraryGridColumns.resolve(
                isLandscape = true,
                portraitColumns = 2,
                landscapeColumns = 42,
                autoColumns = 4,
            ),
        )
    }

    @Test
    fun resolveRecentsBadgePrioritizesDownloadsOverUnseenUpdates() {
        assertEquals(
            RecentsBadgeSpec(count = 4, muted = false),
            resolveRecentsBadge(
                downloadQueueSize = 4,
                hasDownloadQueue = true,
                isDownloading = true,
                unseenUpdatesCount = 9,
            ),
        )
        assertEquals(
            RecentsBadgeSpec(count = 3, muted = true),
            resolveRecentsBadge(
                downloadQueueSize = 3,
                hasDownloadQueue = true,
                isDownloading = false,
                unseenUpdatesCount = 7,
            ),
        )
        assertEquals(
            RecentsBadgeSpec(count = 5, muted = false),
            resolveRecentsBadge(
                downloadQueueSize = 0,
                hasDownloadQueue = false,
                isDownloading = false,
                unseenUpdatesCount = 5,
            ),
        )
        assertEquals(
            RecentsBadgeSpec(count = 0, muted = true),
            resolveRecentsBadge(
                downloadQueueSize = 0,
                hasDownloadQueue = true,
                isDownloading = false,
                unseenUpdatesCount = 0,
            ),
        )
        assertEquals(
            RecentsBadgeSpec(count = 0, muted = true),
            resolveRecentsBadge(
                downloadQueueSize = 0,
                hasDownloadQueue = false,
                isDownloading = false,
                unseenUpdatesCount = -2,
            ),
        )
        assertTrue(BackupConst.isAppState(PreferenceKeys.lastSeenUpdatesTimestamp))
        assertTrue(BackupConst.isAppState(PreferenceKeys.unseenUpdatesCount))
    }

    @Test
    fun localBadgeIsIndependentOfDownloadBadge() {
        val localWithDownloadOff =
            LibraryGridColumns.resolveDownloadBadgeCount(
                isLocal = true,
                downloadCount = 0,
                showDownloadBadge = false,
                showLocalBadge = true,
            )
        assertEquals(LibraryGridColumns.LOCAL_BADGE_SENTINEL, localWithDownloadOff)
        assertTrue(LibraryGridColumns.shouldShowLocalBadge(localWithDownloadOff, showLocalBadge = true))
        assertFalse(LibraryGridColumns.shouldShowLocalBadge(localWithDownloadOff, showLocalBadge = false))

        assertNull(
            LibraryGridColumns.resolveDownloadBadgeCount(
                isLocal = true,
                downloadCount = 5,
                showDownloadBadge = true,
                showLocalBadge = false,
            ),
        )

        val remoteWithLocalOff =
            LibraryGridColumns.resolveDownloadBadgeCount(
                isLocal = false,
                downloadCount = 12,
                showDownloadBadge = true,
                showLocalBadge = false,
            )
        assertEquals(12, remoteWithLocalOff)
        assertFalse(LibraryGridColumns.shouldShowLocalBadge(remoteWithLocalOff, showLocalBadge = true))

        assertNull(
            LibraryGridColumns.resolveDownloadBadgeCount(
                isLocal = false,
                downloadCount = 12,
                showDownloadBadge = false,
                showLocalBadge = true,
            ),
        )
        assertNull(
            LibraryGridColumns.resolveDownloadBadgeCount(
                isLocal = false,
                downloadCount = -1,
                showDownloadBadge = true,
                showLocalBadge = true,
            ),
        )
    }
}
