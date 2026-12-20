package eu.kanade.tachiyomi.ui.reader

import eu.kanade.tachiyomi.data.backup.models.BackupHistory
import eu.kanade.tachiyomi.ui.more.stats.formatReadDuration
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import org.junit.Assert.assertEquals
import org.junit.Test

@Serializable
private data class LegacyBackupHistory(
    @ProtoNumber(1) val url: String,
    @ProtoNumber(2) val lastRead: Long,
)

class ReadingSessionTimerTest {
    @Test
    fun startPauseResumeAndFlushAccumulateOnlyActiveTimeAndResetAfterFlush() {
        var now = 1_000L
        val timer = ReadingSessionTimer(clockMs = { now })

        timer.resume()
        now += 15_000L
        timer.resume()
        now += 5_000L
        timer.pause()
        now += 600_000L
        timer.resume()
        now += 10_000L

        assertEquals(30_000L, timer.flush())
        assertEquals(0L, timer.flush())

        timer.resume()
        now += 8_000L
        assertEquals(8_000L, timer.flush(keepRunning = true))
        now += 4_000L
        assertEquals(4_000L, timer.flush())

        timer.resume()
        now += 20_000L
        timer.restart()
        now += 3_000L
        assertEquals(3_000L, timer.flush())
    }

    @Test
    fun guardsAgainstBackwardClockCapsRunawaySegmentsAndDiscardsIncognito() {
        var now = 50_000L
        val timer = ReadingSessionTimer(clockMs = { now })

        timer.resume()
        now = 40_000L
        assertEquals(0L, timer.flush())

        timer.resume()
        now += ReadingSessionTimer.MAX_SEGMENT_DURATION_MS + 999_999L
        assertEquals(ReadingSessionTimer.MAX_SEGMENT_DURATION_MS, timer.flush())

        timer.resume()
        now += 25_000L
        assertEquals(0L, timer.flush(keepRunning = true, incognito = true))
        now += 12_000L
        assertEquals(0L, timer.flush())

        timer.resume()
        now += 10_000L
        timer.reset()
        now += 5_000L
        assertEquals(0L, timer.flush())
    }

    @Test
    fun formatReadDurationHandlesZeroNegativeAndMixedUnits() {
        assertEquals("None", formatReadDuration(-5_000L, "None"))
        assertEquals("None", formatReadDuration(0L, "None"))
        assertEquals("None", formatReadDuration(500L, "None"))
        assertEquals("45s", formatReadDuration(45_000L))
        assertEquals("12min 30s", formatReadDuration(12 * 60_000L + 30_000L))
        assertEquals("45min", formatReadDuration(45 * 60_000L))
        assertEquals("2h 15min", formatReadDuration(2 * 3_600_000L + 15 * 60_000L + 10_000L))
        assertEquals("2h", formatReadDuration(2 * 3_600_000L))
        assertEquals("1d 3h", formatReadDuration(24 * 3_600_000L + 3 * 3_600_000L + 20 * 60_000L))
        assertEquals("2d", formatReadDuration(2 * 24 * 3_600_000L))
    }

    @Test
    fun backupHistoryRoundtripsReadDurationAndDefaultsLegacyPayloadToZero() {
        val original =
            BackupHistory(
                url = "/series/chapter-1",
                lastRead = 1_700_000_000_000L,
                readDuration = 123_456L,
            )
        val restored = ProtoBuf.decodeFromByteArray<BackupHistory>(ProtoBuf.encodeToByteArray(original))
        assertEquals(original, restored)
        assertEquals(123_456L, restored.readDuration)

        val legacyBytes = ProtoBuf.encodeToByteArray(LegacyBackupHistory(url = "/series/chapter-2", lastRead = 42L))
        val decodedLegacy = ProtoBuf.decodeFromByteArray<BackupHistory>(legacyBytes)
        assertEquals("/series/chapter-2", decodedLegacy.url)
        assertEquals(42L, decodedLegacy.lastRead)
        assertEquals(0L, decodedLegacy.readDuration)
    }
}
