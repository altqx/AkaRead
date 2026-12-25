package app.akaread.util.storage.archive

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveReaderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun readsStoredAndDeflatedCbzsInRandomOrderConcurrentlyAndHonorsLifecycle() {
        for (deflated in listOf(false, true)) {
            val pageCount = if (deflated) 120 else 1000
            val cbz = File(tempFolder.root, "omnibus_${if (deflated) "def" else "sto"}.cbz")
            val expectedPayloads = LinkedHashMap<String, ByteArray>(pageCount)
            ZipOutputStream(FileOutputStream(cbz).buffered()).use { zos ->
                if (!deflated) {
                    zos.setComment("Archive comment for EOCD scan verification")
                }
                zos.putNextEntry(ZipEntry("pages/"))
                zos.closeEntry()
                for (i in 1..pageCount) {
                    val name = String.format(Locale.US, "pages/%04d.avif", i)
                    val payload = ByteArray(1024 + (i % 137)) { idx -> ((i * 31 + idx) and 0xFF).toByte() }
                    expectedPayloads[name] = payload
                    writeEntry(zos, name, payload, deflated)
                }
                val unicodeName = "pages/日本語_ページ.jxl"
                val unicodeBytes = "unicode-jxl-payload".toByteArray(Charsets.UTF_8)
                expectedPayloads[unicodeName] = unicodeBytes
                writeEntry(zos, unicodeName, unicodeBytes, deflated)
            }

            cbz.archiveReader().use { reader ->
                assertTrue("Expected O(1) seekable ZIP backend", reader.isRandomAccess)
                val entries = reader.useEntries { it.toList() }
                assertEquals(pageCount + 2, entries.size)
                assertFalse(entries[0].isFile)
                assertEquals("pages/", entries[0].name)
                assertTrue(entries.drop(1).all { it.isFile })

                val sampleNames =
                    listOf(
                        "pages/0001.avif",
                        String.format(Locale.US, "pages/%04d.avif", pageCount / 2),
                        String.format(Locale.US, "pages/%04d.avif", pageCount),
                        "pages/日本語_ページ.jxl",
                    )
                for (name in sampleNames.reversed()) {
                    val actual = reader.getInputStream(name)?.use { it.readBytes() }
                    assertArrayEquals("Mismatch for $name", expectedPayloads[name], actual)
                }
                assertNull(reader.getInputStream("pages/does_not_exist.jpg"))

                reader.openSequentialCursor().use { cursor ->
                    for (name in sampleNames) {
                        val actual = cursor.openEntry(name)?.use { it.readBytes() }
                        assertArrayEquals("Cursor mismatch for $name", expectedPayloads[name], actual)
                    }
                }

                val pool = Executors.newFixedThreadPool(4)
                try {
                    val tasks =
                        (0 until 32).map { idx ->
                            val target = sampleNames[idx % sampleNames.size]
                            Callable {
                                val data = reader.getInputStream(target)!!.use { it.readBytes() }
                                target to data
                            }
                        }
                    for (future in pool.invokeAll(tasks)) {
                        val (name, data) = future.get()
                        assertArrayEquals("Concurrent read mismatch for $name", expectedPayloads[name], data)
                    }
                } finally {
                    pool.shutdownNow()
                }
            }

            // Active stream remains readable after reader.close(); new operations fail cleanly.
            val deferredReader = cbz.archiveReader()
            val heldStream = deferredReader.getInputStream("pages/0001.avif")!!
            deferredReader.close()
            assertArrayEquals(expectedPayloads["pages/0001.avif"], heldStream.use { it.readBytes() })
            try {
                deferredReader.useEntries { it.toList() }
                fail("Expected IOException after close")
            } catch (_: IOException) {
            }
            try {
                deferredReader.getInputStream("pages/0001.avif")
                fail("Expected IOException after close")
            } catch (_: IOException) {
            }
        }
    }

    @Test
    fun rejectsEncryptedUnsupportedCorruptAndNonZipArchivesForLibarchiveFallback() {
        val encryptedZip = File(tempFolder.root, "encrypted.cbz")
        encryptedZip.writeBytes(buildMinimalRawZip(entryName = "001.jpg", payload = byteArrayOf(1, 2, 3), gpFlag = 0x0001))
        assertNull("ZipCrypto encrypted ZIP must fall back to libarchive", tryOpenSeekableZip(encryptedZip))

        val strongEncryptedZip = File(tempFolder.root, "strong_encrypted.cbz")
        strongEncryptedZip.writeBytes(buildMinimalRawZip(entryName = "001.jpg", payload = byteArrayOf(1, 2, 3), gpFlag = 0x0040))
        assertNull("Strong encrypted ZIP must fall back to libarchive", tryOpenSeekableZip(strongEncryptedZip))

        val aesZip = File(tempFolder.root, "aes.cbz")
        aesZip.writeBytes(buildMinimalRawZip(entryName = "001.jpg", payload = byteArrayOf(1, 2, 3), method = 99))
        assertNull("WinZip AES method 99 must fall back to libarchive", tryOpenSeekableZip(aesZip))

        val lzmaZip = File(tempFolder.root, "lzma.cbz")
        lzmaZip.writeBytes(buildMinimalRawZip(entryName = "001.jpg", payload = byteArrayOf(1, 2, 3), method = 14))
        assertNull("Unsupported LZMA method 14 must fall back to libarchive", tryOpenSeekableZip(lzmaZip))

        val corruptZip = File(tempFolder.root, "corrupt.cbz")
        val validBytes = buildMinimalRawZip(entryName = "001.jpg", payload = byteArrayOf(1, 2, 3))
        corruptZip.writeBytes(validBytes.copyOf(validBytes.size - 10))
        assertNull("Truncated ZIP must fall back to libarchive", tryOpenSeekableZip(corruptZip))

        val rarBytes = File(tempFolder.root, "sample.cbr")
        rarBytes.writeBytes("Rar!\u001A\u0007\u0001\u0000".toByteArray(Charsets.ISO_8859_1) + ByteArray(64))
        assertNull("RAR magic must fall back to libarchive", tryOpenSeekableZip(rarBytes))

        val emptyFile = File(tempFolder.root, "empty.cbz").apply { createNewFile() }
        try {
            emptyFile.archiveReader()
            fail("Expected IOException for empty archive")
        } catch (_: IOException) {
        }
    }

    @Test
    fun handlesDuplicateEntriesDataDescriptorsSymlinksAndTraversalEntriesSafely() {
        val raw =
            buildRawZipWithEntries(
                listOf(
                    RawZipEntry("dup.jpg", "first-copy".toByteArray(), method = 0),
                    RawZipEntry("dup.jpg", "second-copy".toByteArray(), method = 0),
                    RawZipEntry("../escape.jpg", "evil-payload".toByteArray(), method = 0),
                    RawZipEntry("link.jpg", "target.jpg".toByteArray(), method = 0, versionMadeBy = 3 shl 8, externalAttrs = 0xA1FFL shl 16),
                ),
            )
        val file = File(tempFolder.root, "edge_cases.cbz").apply { writeBytes(raw) }
        val escapedOnDisk = File(tempFolder.root.parentFile, "escape.jpg")

        file.archiveReader().use { reader ->
            val entries = reader.useEntries { it.toList() }
            assertEquals(4, entries.size)
            assertFalse("Unix symlink must not be treated as regular file", entries[3].isFile)
            assertEquals("first-copy", reader.getInputStream("dup.jpg")!!.use { it.readBytes().decodeToString() })
            assertNull(LocalArchiveChapterSplitter.normalizeEntryPath("../escape.jpg"))
            assertFalse("Reading traversal entry must not write outside archive", escapedOnDisk.exists())
        }

        // Deflated ZipOutputStream writes data descriptors (GP flag bit 3 = 0x0008, LFH sizes = 0).
        val ddFile = File(tempFolder.root, "data_descriptor.cbz")
        val payload = ByteArray(16 * 1024) { (it % 251).toByte() }
        ZipOutputStream(FileOutputStream(ddFile)).use { zos ->
            writeEntry(zos, "001.png", payload, deflated = true)
        }
        ddFile.archiveReader().use { reader ->
            assertTrue(reader.isRandomAccess)
            assertArrayEquals(payload, reader.getInputStream("001.png")!!.use { it.readBytes() })
        }
    }

    private fun tryOpenSeekableZip(file: File): SeekableZipArchive? {
        val channel = FileChannel.open(file.toPath(), StandardOpenOption.READ)
        val zip = SeekableZipArchive.tryOpen(channel, channel.size(), channel)
        if (zip == null) {
            channel.close()
        } else {
            zip.close()
        }
        return zip
    }

    private fun writeEntry(
        zos: ZipOutputStream,
        name: String,
        data: ByteArray,
        deflated: Boolean,
    ) {
        val entry = ZipEntry(name)
        if (!deflated) {
            entry.method = ZipEntry.STORED
            entry.size = data.size.toLong()
            entry.compressedSize = data.size.toLong()
            entry.crc = CRC32().apply { update(data) }.value
        } else {
            entry.method = ZipEntry.DEFLATED
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private data class RawZipEntry(
        val name: String,
        val payload: ByteArray,
        val gpFlag: Int = 0x0800,
        val method: Int = 0,
        val versionMadeBy: Int = 20,
        val externalAttrs: Long = 0L,
    )

    private fun buildMinimalRawZip(
        entryName: String,
        payload: ByteArray,
        gpFlag: Int = 0x0800,
        method: Int = 0,
    ): ByteArray = buildRawZipWithEntries(listOf(RawZipEntry(entryName, payload, gpFlag, method)))

    private fun buildRawZipWithEntries(entries: List<RawZipEntry>): ByteArray {
        val out = ByteArrayOutputStream()
        val cd = ByteArrayOutputStream()
        for (e in entries) {
            val lfhOffset = out.size()
            val nameBytes = e.name.toByteArray(Charsets.UTF_8)
            val crc = CRC32().apply { update(e.payload) }.value

            val lfh =
                ByteBuffer
                    .allocate(30)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(0x04034B50)
                    .putShort(20)
                    .putShort(e.gpFlag.toShort())
                    .putShort(e.method.toShort())
                    .putShort(0)
                    .putShort(0)
                    .putInt(crc.toInt())
                    .putInt(e.payload.size)
                    .putInt(e.payload.size)
                    .putShort(nameBytes.size.toShort())
                    .putShort(0)
                    .array()
            out.write(lfh)
            out.write(nameBytes)
            out.write(e.payload)

            val cdh =
                ByteBuffer
                    .allocate(46)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(0x02014B50)
                    .putShort(e.versionMadeBy.toShort())
                    .putShort(20)
                    .putShort(e.gpFlag.toShort())
                    .putShort(e.method.toShort())
                    .putShort(0)
                    .putShort(0)
                    .putInt(crc.toInt())
                    .putInt(e.payload.size)
                    .putInt(e.payload.size)
                    .putShort(nameBytes.size.toShort())
                    .putShort(0)
                    .putShort(0)
                    .putShort(0)
                    .putShort(0)
                    .putInt(e.externalAttrs.toInt())
                    .putInt(lfhOffset)
                    .array()
            cd.write(cdh)
            cd.write(nameBytes)
        }
        val cdOffset = out.size()
        val cdBytes = cd.toByteArray()
        out.write(cdBytes)

        val eocd =
            ByteBuffer
                .allocate(22)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x06054B50)
                .putShort(0)
                .putShort(0)
                .putShort(entries.size.toShort())
                .putShort(entries.size.toShort())
                .putInt(cdBytes.size)
                .putInt(cdOffset)
                .putShort(0)
                .array()
        out.write(eocd)
        return out.toByteArray()
    }
}
