package eu.kanade.tachiyomi.data.updater

import eu.kanade.tachiyomi.data.download.MassDownloadGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyPolishPoliciesTest {
    @Test
    fun appUpdateSkipPolicySuppressesOnlyMatchingVersionOnAutoCheck() {
        assertFalse(
            AppUpdateSkipPolicy.shouldPromptUpdate(
                releaseVersion = "v1.4.2",
                skippedVersion = "v1.4.2",
                forceCheck = false,
            ),
        )
        assertTrue(
            AppUpdateSkipPolicy.shouldPromptUpdate(
                releaseVersion = "v1.4.2",
                skippedVersion = "v1.4.2",
                forceCheck = true,
            ),
        )
        assertTrue(
            AppUpdateSkipPolicy.shouldPromptUpdate(
                releaseVersion = "v1.4.3",
                skippedVersion = "v1.4.2",
                forceCheck = false,
            ),
        )
        assertTrue(
            AppUpdateSkipPolicy.shouldPromptUpdate(
                releaseVersion = "v1.4.2",
                skippedVersion = "",
                forceCheck = false,
            ),
        )
        assertTrue(
            AppUpdateSkipPolicy.shouldPromptUpdate(
                releaseVersion = "v1.4.2",
                skippedVersion = "   ",
                forceCheck = false,
            ),
        )
    }

    @Test
    fun massDownloadGuardEnforcesThresholdAndRespectsDisabledConfirmation() {
        assertFalse(MassDownloadGuard.shouldWarn(chapterCount = 0))
        assertFalse(MassDownloadGuard.shouldWarn(chapterCount = MassDownloadGuard.DEFAULT_THRESHOLD - 1))
        assertTrue(MassDownloadGuard.shouldWarn(chapterCount = MassDownloadGuard.DEFAULT_THRESHOLD))
        assertTrue(MassDownloadGuard.shouldWarn(chapterCount = MassDownloadGuard.DEFAULT_THRESHOLD + 10))
        assertFalse(
            MassDownloadGuard.shouldWarn(
                chapterCount = 100,
                confirmEnabled = false,
            ),
        )
        assertTrue(MassDownloadGuard.shouldWarn(chapterCount = 10, threshold = 10))
        assertFalse(MassDownloadGuard.shouldWarn(chapterCount = 9, threshold = 10))
        assertFalse(MassDownloadGuard.shouldWarn(chapterCount = 50, threshold = 0))
    }
}
