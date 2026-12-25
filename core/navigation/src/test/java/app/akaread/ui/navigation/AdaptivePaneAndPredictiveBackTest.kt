package app.akaread.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptivePaneAndPredictiveBackTest {
    @Test
    fun adaptivePanePolicyEnforcesBreakpointsHingesAndSceneGroups() {
        assertFalse(AdaptivePanePolicy.shouldUseSettingsTwoPane(599, hasVerticalSeparatingHinge = false))
        assertTrue(AdaptivePanePolicy.shouldUseSettingsTwoPane(600, hasVerticalSeparatingHinge = false))
        assertTrue(AdaptivePanePolicy.shouldUseSettingsTwoPane(480, hasVerticalSeparatingHinge = true))

        assertFalse(AdaptivePanePolicy.shouldUseSeriesTwoPane(839, hasVerticalSeparatingHinge = false))
        assertTrue(AdaptivePanePolicy.shouldUseSeriesTwoPane(840, hasVerticalSeparatingHinge = false))
        assertTrue(AdaptivePanePolicy.shouldUseSeriesTwoPane(640, hasVerticalSeparatingHinge = true))

        assertEquals(AdaptivePanePolicy.SCENE_KEY_SERIES, AdaptivePanePolicy.sceneGroupFor(AkaNavKey.Library))
        assertEquals(
            AdaptivePanePolicy.SCENE_KEY_SERIES,
            AdaptivePanePolicy.sceneGroupFor(AkaNavKey.MangaDetails(mangaId = 1L)),
        )
        assertTrue(AdaptivePanePolicy.isListPaneKey(AkaNavKey.Library))
        assertTrue(AdaptivePanePolicy.isDetailPaneKey(AkaNavKey.MangaDetails(mangaId = 1L)))

        assertEquals(AdaptivePanePolicy.SCENE_KEY_SETTINGS, AdaptivePanePolicy.sceneGroupFor(AkaNavKey.SettingsMain))
        assertEquals(AdaptivePanePolicy.SCENE_KEY_SETTINGS, AdaptivePanePolicy.sceneGroupFor(AkaNavKey.SettingsAppearance))
        assertTrue(AdaptivePanePolicy.isListPaneKey(AkaNavKey.SettingsMain))
        assertTrue(AdaptivePanePolicy.isDetailPaneKey(AkaNavKey.About))

        assertNull(AdaptivePanePolicy.sceneGroupFor(AkaNavKey.Onboarding))
        assertNull(AdaptivePanePolicy.sceneGroupFor(AkaNavKey.ClearDatabase))
        assertNull(AdaptivePanePolicy.sceneGroupFor(AkaNavKey.MigrationList(emptyList())))
    }

    @Test
    fun predictiveBackGeometryTransformsBothForegroundAndPeekDestination() {
        val resting =
            PredictiveBackGeometry.compute(
                progress = 0f,
                swipeEdge = PredictiveBackGeometry.EDGE_LEFT,
                touchY = 500f,
                widthPx = 1000f,
                heightPx = 2000f,
                density = 2f,
            )
        assertFalse(resting.active)
        assertEquals(1f, resting.foregroundScale, 0.0001f)
        assertEquals(0f, resting.peekScrimAlpha, 0.0001f)

        val midLeft =
            PredictiveBackGeometry.compute(
                progress = 0.5f,
                swipeEdge = PredictiveBackGeometry.EDGE_LEFT,
                touchY = 1500f,
                widthPx = 1000f,
                heightPx = 2000f,
                density = 2f,
            )
        assertTrue(midLeft.active)
        assertTrue(midLeft.foregroundScale in 0.90f..0.99f)
        assertTrue(midLeft.foregroundTranslationXPx > 0f)
        assertTrue(midLeft.foregroundTranslationYPx > 0f)
        assertTrue(midLeft.foregroundCornerRadiusDp > 0f)
        assertTrue(midLeft.peekScale in 0.96f..1.0f)
        assertTrue(midLeft.peekTranslationXPx < 0f)
        assertTrue(midLeft.peekScrimAlpha > 0f)

        val fullRight =
            PredictiveBackGeometry.compute(
                progress = 1f,
                swipeEdge = PredictiveBackGeometry.EDGE_RIGHT,
                touchY = 1000f,
                widthPx = 1000f,
                heightPx = 2000f,
                density = 2f,
            )
        assertTrue(fullRight.active)
        assertEquals(0.90f, fullRight.foregroundScale, 0.0001f)
        assertTrue(fullRight.foregroundTranslationXPx < 0f)
        assertEquals(1f, fullRight.peekScale, 0.0001f)
        assertEquals(0f, fullRight.peekTranslationXPx, 0.0001f)
        assertEquals(0f, fullRight.peekScrimAlpha, 0.0001f)
    }
}
