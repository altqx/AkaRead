package eu.kanade.tachiyomi.ui.setting

import eu.kanade.tachiyomi.ui.onboarding.OnboardingPolicy
import eu.kanade.tachiyomi.ui.onboarding.OnboardingState
import eu.kanade.tachiyomi.ui.onboarding.OnboardingStepId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsLayoutAndOnboardingTest {
    @Test
    fun twoPaneBreakpointAndListPaneWidthScaling() {
        assertFalse(SettingsLayoutPolicy.useTwoPane(0))
        assertFalse(SettingsLayoutPolicy.useTwoPane(360))
        assertFalse(SettingsLayoutPolicy.useTwoPane(SettingsLayoutPolicy.TWO_PANE_MIN_WIDTH_DP - 1))
        assertTrue(SettingsLayoutPolicy.useTwoPane(SettingsLayoutPolicy.TWO_PANE_MIN_WIDTH_DP))
        assertTrue(SettingsLayoutPolicy.useTwoPane(840))
        assertTrue(SettingsLayoutPolicy.useTwoPane(1280))

        assertEquals(SettingsLayoutPolicy.MIN_LIST_PANE_WIDTH_DP, SettingsLayoutPolicy.listPaneWidthDp(400))
        assertEquals(SettingsLayoutPolicy.MIN_LIST_PANE_WIDTH_DP, SettingsLayoutPolicy.listPaneWidthDp(600))
        assertEquals(245, SettingsLayoutPolicy.listPaneWidthDp(700))
        assertEquals(294, SettingsLayoutPolicy.listPaneWidthDp(840))
        assertEquals(SettingsLayoutPolicy.MAX_LIST_PANE_WIDTH_DP, SettingsLayoutPolicy.listPaneWidthDp(1000))
        assertEquals(SettingsLayoutPolicy.MAX_LIST_PANE_WIDTH_DP, SettingsLayoutPolicy.listPaneWidthDp(1440))
    }

    @Test
    fun onboardingLaunchGatingDistinguishesFreshInstallFromUpgrades() {
        assertTrue(
            OnboardingPolicy.shouldShowOnLaunch(
                shownOnboardingFlow = false,
                lastVersionCode = 0,
                hasLibraryManga = false,
            ),
        )
        assertFalse(
            OnboardingPolicy.shouldMarkCompletedOnUpgrade(
                shownOnboardingFlow = false,
                lastVersionCode = 0,
                hasLibraryManga = false,
            ),
        )

        assertFalse(
            OnboardingPolicy.shouldShowOnLaunch(
                shownOnboardingFlow = false,
                lastVersionCode = 123,
                hasLibraryManga = false,
            ),
        )
        assertTrue(
            OnboardingPolicy.shouldMarkCompletedOnUpgrade(
                shownOnboardingFlow = false,
                lastVersionCode = 123,
                hasLibraryManga = false,
            ),
        )

        assertFalse(
            OnboardingPolicy.shouldShowOnLaunch(
                shownOnboardingFlow = false,
                lastVersionCode = 0,
                hasLibraryManga = true,
            ),
        )
        assertTrue(
            OnboardingPolicy.shouldMarkCompletedOnUpgrade(
                shownOnboardingFlow = false,
                lastVersionCode = 0,
                hasLibraryManga = true,
            ),
        )

        assertFalse(
            OnboardingPolicy.shouldShowOnLaunch(
                shownOnboardingFlow = true,
                lastVersionCode = 0,
                hasLibraryManga = false,
            ),
        )
        assertFalse(
            OnboardingPolicy.shouldMarkCompletedOnUpgrade(
                shownOnboardingFlow = true,
                lastVersionCode = 123,
                hasLibraryManga = true,
            ),
        )
    }

    @Test
    fun onboardingStateTransitionsAndClampsBounds() {
        val start = OnboardingState()
        assertEquals(OnboardingStepId.WELCOME, start.currentStep)
        assertTrue(start.isFirstStep)
        assertFalse(start.isLastStep)
        assertEquals(0.25f, start.progress, 0.0001f)

        assertEquals(start, start.back())

        val appearance = start.next()
        assertEquals(OnboardingStepId.APPEARANCE, appearance.currentStep)
        assertFalse(appearance.isFirstStep)
        assertFalse(appearance.isLastStep)
        assertEquals(0.5f, appearance.progress, 0.0001f)

        val permissions = appearance.next()
        assertEquals(OnboardingStepId.PERMISSIONS, permissions.currentStep)
        assertEquals(0.75f, permissions.progress, 0.0001f)

        val ready = permissions.next()
        assertEquals(OnboardingStepId.READY, ready.currentStep)
        assertFalse(ready.isFirstStep)
        assertTrue(ready.isLastStep)
        assertEquals(1f, ready.progress, 0.0001f)

        assertEquals(ready, ready.next())
        assertEquals(permissions, ready.back())
        assertEquals(ready, start.skipToEnd())
        assertEquals(OnboardingStepId.WELCOME, OnboardingState(currentIndex = -5).currentStep)
        assertEquals(OnboardingStepId.READY, OnboardingState(currentIndex = 99).currentStep)
    }
}
