package app.akaread.data.backup

import app.akaread.data.backup.models.Backup
import app.akaread.data.backup.models.BackupCategory
import app.akaread.data.backup.models.BackupChapter
import app.akaread.data.backup.models.BackupExtensionStore
import app.akaread.data.backup.models.BackupHistory
import app.akaread.data.backup.models.BackupManga
import app.akaread.data.backup.models.BackupPreference
import app.akaread.data.backup.models.BackupSource
import app.akaread.data.backup.models.BackupSourcePreferences
import app.akaread.data.backup.models.BackupTracking
import app.akaread.data.backup.models.BooleanPreferenceValue
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import okio.Buffer
import okio.GzipSink
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class BackupStreamTest {
    private val parser = ProtoBuf

    private fun sampleEntries() =
        listOf(
            BackupManga(
                source = 101L,
                url = "/manga/alpha",
                title = "Alpha",
                description = "A long description",
                chapters = listOf(BackupChapter(url = "/ch/1", name = "Ch 1", chapterNumber = 1f)),
                history = listOf(BackupHistory(url = "/ch/1", lastRead = 1234L, readDuration = 56L)),
                tracking = listOf(BackupTracking(syncId = 2, libraryId = 0, mediaId = 42L, title = "Alpha")),
                categories = listOf(0),
            ),
            BackupManga(
                source = 202L,
                url = "/manga/beta",
                title = "Beta",
                tracking = listOf(BackupTracking(syncId = 5, libraryId = 0, mediaId = 99L, title = "Beta")),
            ),
        )

    private fun sampleMetadata() =
        Backup(
            backupManga = emptyList(),
            backupCategories = listOf(BackupCategory(name = "Action", order = 0, id = 7L)),
            backupSources =
                listOf(
                    BackupSource(name = "Source One", sourceId = 101L, language = "en"),
                    BackupSource(name = "Source Two", sourceId = 202L, language = "ja"),
                ),
            backupPreferences = listOf(BackupPreference("pref_key", BooleanPreferenceValue(true))),
            backupSourcePreferences =
                listOf(
                    BackupSourcePreferences(
                        sourceKey = "source_101",
                        prefs = listOf(BackupPreference("src_pref", BooleanPreferenceValue(false))),
                    ),
                ),
            backupExtensionStores =
                listOf(
                    BackupExtensionStore(
                        indexUrl = "https://example.com/repo.json",
                        name = "Example Repo",
                        badgeLabel = "Official",
                        contactWebsite = "https://example.com",
                        signingKey = "aabbcc",
                        contactDiscord = "https://discord.gg/example",
                        isLegacy = false,
                        extensionListUrl = "https://example.com/ext.pb",
                        iconUrl = "https://example.com/icon.png",
                    ),
                ),
        )

    @Test
    fun writerAndReaderRoundtripMatchesFullProtoBufEncoding() {
        val entries = sampleEntries()
        val metadata = sampleMetadata()
        val fullBackup = metadata.copy(backupManga = entries)

        val emptyBuffer = Buffer()
        val emptyWriter = BackupWriter(emptyBuffer, parser)
        assertTrue(emptyWriter.isEmpty)
        emptyWriter.writeMetadata(Backup(emptyList()))
        assertTrue(emptyWriter.isEmpty)

        val streamedBuffer = Buffer()
        val writer = BackupWriter(streamedBuffer, parser)
        entries.forEach { writer.writeEntry(it) }
        writer.writeMetadata(metadata)
        assertFalse(writer.isEmpty)
        val streamedBytes = streamedBuffer.readByteArray()

        assertEquals(fullBackup, parser.decodeFromByteArray(Backup.serializer(), streamedBytes))

        val readerFromStream = BackupReader(Buffer().write(streamedBytes), parser)
        val readEntries = mutableListOf<BackupManga>()
        while (readerFromStream.nextEntry()) {
            readEntries += readerFromStream.readEntry()
        }
        assertEquals(entries, readEntries)
        assertEquals(metadata, readerFromStream.readMetadata())

        val fullEncodedBytes = parser.encodeToByteArray(fullBackup)
        val readerFromFull = BackupReader(Buffer().write(fullEncodedBytes), parser)
        val fullReadEntries = mutableListOf<BackupManga>()
        while (readerFromFull.nextEntry()) {
            fullReadEntries += readerFromFull.readEntry()
        }
        assertEquals(entries, fullReadEntries)
        assertEquals(metadata, readerFromFull.readMetadata())
    }

    @Test
    fun partialEntryDecodingSkippingAndDirectMetadataReadWork() {
        val entries = sampleEntries()
        val metadata = sampleMetadata()
        val buffer = Buffer()
        val writer = BackupWriter(buffer, parser)
        entries.forEach { writer.writeEntry(it) }
        writer.writeMetadata(metadata)
        val bytes = buffer.readByteArray()

        val trackerIds = mutableSetOf<Int>()
        val partialReader = BackupReader(Buffer().write(bytes), parser)
        while (partialReader.nextEntry()) {
            partialReader.readEntry(BackupFileValidator.TrackedManga.serializer()).tracking.mapTo(trackerIds) { it.syncId }
        }
        assertEquals(setOf(2, 5), trackerIds)
        assertEquals(metadata, partialReader.readMetadata())

        val skipReader = BackupReader(Buffer().write(bytes), parser)
        assertTrue(skipReader.nextEntry())
        skipReader.skipEntry()
        assertEquals(metadata, skipReader.readMetadata())

        val metadataOnlyReader = BackupReader(Buffer().write(bytes), parser)
        assertEquals(metadata, metadataOnlyReader.readMetadata())
    }

    @Test
    fun malformedAndTruncatedInputsThrowIOExceptionAndUnknownWireTypesArePreserved() {
        val withUnknownFields =
            Buffer().apply {
                writeByte((12 shl 3) or 0) // varint
                writeByte(1)
                writeByte((13 shl 3) or 1) // fixed64
                writeLongLe(0x0102030405060708L)
                writeByte((14 shl 3) or 5) // fixed32
                writeIntLe(0x01020304)
                write(parser.encodeToByteArray(sampleMetadata()))
            }
        val unknownFieldReader = BackupReader(withUnknownFields, parser)
        assertEquals(sampleMetadata(), unknownFieldReader.readMetadata())

        val badInputs =
            listOf(
                byteArrayOf(0x00), // field number 0
                byteArrayOf(0x0B), // unsupported wire type 3
                byteArrayOf(0x80.toByte()), // truncated varint
                byteArrayOf(0x0A, 0x05, 0x01, 0x02), // truncated entry payload
                byteArrayOf(
                    0x80.toByte(),
                    0x80.toByte(),
                    0x80.toByte(),
                    0x80.toByte(),
                    0x80.toByte(),
                    0x80.toByte(),
                    0x80.toByte(),
                    0x80.toByte(),
                    0x80.toByte(),
                    0x80.toByte(),
                    0x01,
                ), // overlong varint
                byteArrayOf(0x0A, 0x02, 0x0B, 0x00), // corrupt entry bytes
            )
        badInputs.forEach { payload ->
            assertThrows(IOException::class.java) {
                val reader = BackupReader(Buffer().write(payload), parser)
                while (reader.nextEntry()) {
                    reader.readEntry()
                }
                reader.readMetadata()
            }
        }
    }

    @Test
    fun oversizedEntryOrMetadataThrowsIOExceptionBeforeAllocating() {
        // Entry tag (field 1, length-delimited) followed by varint length = 64 MiB + 1.
        val oversizedEntryLength = BackupReader.MAX_ENTRY_BYTES + 1L
        val oversizedEntry = Buffer().apply { writeByte(0x0A) }
        var remaining = oversizedEntryLength
        while ((remaining and 0x7FL.inv()) != 0L) {
            oversizedEntry.writeByte((remaining and 0x7F).toInt() or 0x80)
            remaining = remaining ushr 7
        }
        oversizedEntry.writeByte(remaining.toInt())

        assertThrows(IOException::class.java) {
            BackupReader(oversizedEntry, parser).nextEntry()
        }

        val metadataBytes = parser.encodeToByteArray(sampleMetadata())
        assertThrows(IOException::class.java) {
            BackupReader(
                source = Buffer().write(metadataBytes),
                parser = parser,
                maxMetadataBytes = 16L,
            ).readMetadata()
        }
    }

    @Test
    fun verifyWrittenBackupAcceptsValidStreamsAndRejectsEmptyTruncatedOrCorruptFiles() {
        val entries = sampleEntries()
        val metadata = sampleMetadata()

        val plainBuf = Buffer()
        openBackupWriteSink(plainBuf, passphrase = null).use { sink ->
            val writer = BackupWriter(sink, parser)
            entries.forEach(writer::writeEntry)
            writer.writeMetadata(metadata)
        }
        val plainBytes = plainBuf.readByteArray()
        verifyWrittenBackup(Buffer().write(plainBytes), encrypted = false, expectedBytes = plainBytes.size.toLong())

        val encBuf = Buffer()
        openBackupWriteSink(encBuf, passphrase = "secret".toCharArray()).use { sink ->
            val writer = BackupWriter(sink, parser)
            entries.forEach(writer::writeEntry)
            writer.writeMetadata(metadata)
        }
        val encBytes = encBuf.readByteArray()
        verifyWrittenBackup(Buffer().write(encBytes), encrypted = true, expectedBytes = encBytes.size.toLong())

        assertThrows(IllegalStateException::class.java) {
            verifyWrittenBackup(Buffer(), encrypted = false, expectedBytes = 0L)
        }
        assertThrows(IllegalStateException::class.java) {
            verifyWrittenBackup(Buffer().write(plainBytes.copyOf(plainBytes.size - 1)), encrypted = false, expectedBytes = plainBytes.size.toLong())
        }
        assertThrows(IllegalStateException::class.java) {
            verifyWrittenBackup(Buffer().write("{}".toByteArray()), encrypted = false)
        }
        val emptyGzip = Buffer()
        GzipSink(emptyGzip).buffer().use { it.flush() }
        assertThrows(IllegalStateException::class.java) {
            verifyWrittenBackup(emptyGzip, encrypted = false)
        }
        assertThrows(IllegalStateException::class.java) {
            verifyWrittenBackup(Buffer().write(plainBytes), encrypted = true, expectedBytes = plainBytes.size.toLong())
        }
        assertThrows(IllegalStateException::class.java) {
            verifyWrittenBackup(Buffer().write(encBytes.copyOf(40)), encrypted = true)
        }
        assertThrows(IllegalStateException::class.java) {
            verifyWrittenBackup(Buffer().write(encBytes.copyOf(encBytes.size - 1)), encrypted = true, expectedBytes = encBytes.size.toLong())
        }
    }
}
