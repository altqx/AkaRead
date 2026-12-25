package app.akaread.crash

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExtensionSafeModeTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun flagPersistsAcrossSeparateProcessInstancesAndClearsOnDisable() {
        val dir = tempFolder.newFolder("no_backup")
        val errorHandlerProcess = ExtensionSafeMode(dir)
        val mainProcess = ExtensionSafeMode(dir)

        assertFalse(mainProcess.isEnabled())
        errorHandlerProcess.enable()
        assertTrue(mainProcess.isEnabled())

        mainProcess.disable()
        assertFalse(errorHandlerProcess.isEnabled())
        assertFalse(mainProcess.isEnabled())
    }

    @Test
    fun crashLoopSuggestionTracksRapidStartupCrashesAndExpiresOldEntries() {
        val dir = tempFolder.newFolder("no_backup_crashes")
        var now = 1_000_000L
        val safeMode = ExtensionSafeMode(dir, clock = { now })

        safeMode.recordCrash(processStartMs = now - ExtensionSafeMode.STARTUP_WINDOW_MS - 5_000L)
        assertFalse(safeMode.shouldSuggestSafeMode())

        safeMode.recordCrash(processStartMs = now - 2_000L)
        assertFalse(safeMode.shouldSuggestSafeMode())

        now += 10_000L
        safeMode.recordCrash(processStartMs = now - 1_500L)
        assertTrue(safeMode.shouldSuggestSafeMode())

        now += ExtensionSafeMode.CRASH_LOOP_WINDOW_MS + 1_000L
        assertFalse(safeMode.shouldSuggestSafeMode())
    }
}
