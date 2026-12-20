package eu.kanade.tachiyomi.util

import org.junit.Assert.assertEquals
import org.junit.Test

class CrashLogUtilTest {
    @Test
    fun logcatCommandUsesZonedYearFormatPriorityAndPreservesPathsWithSpaces() {
        val outputPath = "/cache/dir with spaces/tachiyomi_crash_logs.txt"

        assertEquals(
            listOf("logcat", "*:E", "-d", "-v", "year", "-v", "zone", "-f", outputPath),
            logcatCommand(outputPath, verbose = false).toList(),
        )
        assertEquals(
            listOf("logcat", "*:V", "-d", "-v", "year", "-v", "zone", "-f", outputPath),
            logcatCommand(outputPath, verbose = true).toList(),
        )
    }
}
