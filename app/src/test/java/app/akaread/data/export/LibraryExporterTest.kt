package app.akaread.data.export

import app.akaread.ui.setting.compose.backupsettings.StorageUsage
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryExporterTest {
    @Test
    fun storageUsageFractionHandlesBoundaryAndPartialValues() {
        assertEquals(0f, StorageUsage("/zero", availableBytes = 0L, totalBytes = 0L).usedFraction, 0f)
        assertEquals(0f, StorageUsage("/neg-total", availableBytes = 100L, totalBytes = -1L).usedFraction, 0f)
        assertEquals(0f, StorageUsage("/neg-avail", availableBytes = -1L, totalBytes = 100L).usedFraction, 0f)
        assertEquals(1f, StorageUsage("/full", availableBytes = 0L, totalBytes = 1000L).usedFraction, 0f)
        assertEquals(0f, StorageUsage("/empty", availableBytes = 1000L, totalBytes = 1000L).usedFraction, 0f)
        assertEquals(0f, StorageUsage("/clamped-low", availableBytes = 1500L, totalBytes = 1000L).usedFraction, 0f)
        assertEquals(0.75f, StorageUsage("/partial", availableBytes = 250L, totalBytes = 1000L).usedFraction, 0.0001f)
    }
}
