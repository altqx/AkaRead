package app.akaread.util.storage.archive

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.CodingErrorAction
import java.nio.file.StandardOpenOption
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

interface ArchiveEntryCursor : Closeable {
    fun openEntry(entryName: String): InputStream?
}

class ArchiveReader private constructor(
    private val zipBackend: SeekableZipArchive?,
    private val address: Long,
    private val size: Long,
    passphrases: List<CharArray>,
    private val archiveFormatHint: String?,
) : Closeable {
    private val lock = Any()
    private var isClosed = false
    private var openStreams = 0
    private var releasedBackend = false
    private val storedPassphrases: List<CharArray> =
        if (zipBackend != null) emptyList() else passphrases.map { it.copyOf() }

    internal val isRandomAccess: Boolean
        get() = zipBackend != null

    constructor(
        pfd: ParcelFileDescriptor,
        passphrases: List<CharArray> = emptyList(),
        archiveFormatHint: String? = null,
    ) : this(
        init = openFromPfd(pfd, archiveFormatHint, skipZipProbe = false),
        passphrases = passphrases,
        archiveFormatHint = archiveFormatHint,
    )

    private constructor(
        init: BackendInit,
        passphrases: List<CharArray>,
        archiveFormatHint: String?,
    ) : this(
        zipBackend = init.zip,
        address = init.address,
        size = init.size,
        passphrases = passphrases,
        archiveFormatHint = archiveFormatHint,
    )

    private fun acquireStreamRef(): List<CharArray> =
        synchronized(lock) {
            if (isClosed) throw IOException("ArchiveReader closed")
            openStreams++
            storedPassphrases.map { it.copyOf() }
        }

    private fun acquireZipStreamRef() {
        synchronized(lock) {
            if (isClosed) throw IOException("ArchiveReader closed")
            openStreams++
        }
    }

    private fun openLibArchiveStream(): ArchiveInputStream {
        val released = AtomicBoolean(false)
        val release = {
            if (released.compareAndSet(false, true)) {
                onStreamClosed()
            }
        }
        val passphrasesCopy = acquireStreamRef()
        return try {
            ArchiveInputStream(
                buffer = address,
                size = size,
                passphrases = passphrasesCopy,
                archiveFormatHint = archiveFormatHint,
                onClose = release,
            )
        } catch (e: Throwable) {
            release()
            throw e
        } finally {
            passphrasesCopy.forEach { it.fill('\u0000') }
        }
    }

    private fun onStreamClosed() {
        val shouldRelease =
            synchronized(lock) {
                openStreams--
                if (isClosed && openStreams == 0 && !releasedBackend) {
                    releasedBackend = true
                    true
                } else {
                    false
                }
            }
        if (shouldRelease) {
            releaseBackend()
        }
    }

    private fun releaseBackend() {
        if (zipBackend != null) {
            zipBackend.close()
        } else if (address != 0L) {
            Os.munmap(address, size)
        }
    }

    fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T {
        val zip = zipBackend
        if (zip != null) {
            synchronized(lock) {
                if (isClosed) throw IOException("ArchiveReader closed")
            }
            return block(zip.entriesSequence())
        }
        return openLibArchiveStream().use {
            block(generateSequence { it.getNextEntry() })
        }
    }

    fun getInputStream(entryName: String): InputStream? {
        val zip = zipBackend
        if (zip != null) {
            val released = AtomicBoolean(false)
            val release = {
                if (released.compareAndSet(false, true)) {
                    onStreamClosed()
                }
            }
            acquireZipStreamRef()
            return try {
                val stream = zip.openEntryStream(entryName, onClose = release)
                if (stream == null) {
                    release()
                }
                stream
            } catch (e: Throwable) {
                release()
                throw e
            }
        }

        val archive = openLibArchiveStream()
        try {
            while (true) {
                val entry = archive.getNextEntry() ?: break
                if (entry.name == entryName) {
                    return archive
                }
            }
        } catch (e: Throwable) {
            archive.close()
            throw e
        }
        archive.close()
        return null
    }

    fun openSequentialCursor(): ArchiveEntryCursor =
        if (zipBackend != null) {
            object : ArchiveEntryCursor {
                override fun openEntry(entryName: String): InputStream? = getInputStream(entryName)

                override fun close() = Unit
            }
        } else {
            SequentialLibArchiveCursor()
        }

    override fun close() {
        val shouldRelease =
            synchronized(lock) {
                if (isClosed) return
                isClosed = true
                storedPassphrases.forEach { it.fill('\u0000') }
                if (openStreams == 0 && !releasedBackend) {
                    releasedBackend = true
                    true
                } else {
                    false
                }
            }
        if (shouldRelease) {
            releaseBackend()
        }
    }

    private inner class SequentialLibArchiveCursor : ArchiveEntryCursor {
        private var currentStream: ArchiveInputStream? = null
        private var closed = false

        override fun openEntry(entryName: String): InputStream? {
            if (closed) throw IOException("ArchiveEntryCursor closed")
            var stream = currentStream
            if (stream != null) {
                val found =
                    try {
                        advanceToEntry(stream, entryName)
                    } catch (e: Throwable) {
                        closeCurrentStream()
                        throw e
                    }
                if (found) {
                    return NonClosingEntryInputStream(stream)
                }
                closeCurrentStream()
            }

            stream = openLibArchiveStream()
            currentStream = stream
            return try {
                if (advanceToEntry(stream, entryName)) {
                    NonClosingEntryInputStream(stream)
                } else {
                    closeCurrentStream()
                    null
                }
            } catch (e: Throwable) {
                closeCurrentStream()
                throw e
            }
        }

        private fun advanceToEntry(
            stream: ArchiveInputStream,
            targetName: String,
        ): Boolean {
            while (true) {
                val entry = stream.getNextEntry() ?: return false
                if (entry.name == targetName) return true
            }
        }

        private fun closeCurrentStream() {
            val s = currentStream
            currentStream = null
            s?.closeQuietly()
        }

        override fun close() {
            if (closed) return
            closed = true
            closeCurrentStream()
        }
    }

    private class NonClosingEntryInputStream(
        private val delegate: ArchiveInputStream,
    ) : InputStream() {
        override fun read(): Int = delegate.read()

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int = delegate.read(b, off, len)

        override fun close() = Unit
    }

    private data class BackendInit(
        val zip: SeekableZipArchive?,
        val address: Long,
        val size: Long,
    )

    internal companion object {
        private val NON_ZIP_FORMAT_HINTS = setOf("rar", "cbr", "7z", "cb7", "tar", "cbt")

        private fun openFromPfd(
            pfd: ParcelFileDescriptor,
            archiveFormatHint: String?,
            skipZipProbe: Boolean,
        ): BackendInit {
            val size = pfd.statSize
            if (size <= 0L) {
                throw IOException("Archive is empty or has unknown size: $size")
            }

            if (!skipZipProbe && shouldProbeZip(archiveFormatHint)) {
                val zip = tryOpenZipFromPfd(pfd, size)
                if (zip != null) {
                    return BackendInit(zip = zip, address = 0L, size = size)
                }
            }

            val address = Os.mmap(0, size, OsConstants.PROT_READ, OsConstants.MAP_PRIVATE, pfd.fileDescriptor, 0)
            return BackendInit(zip = null, address = address, size = size)
        }

        private fun tryOpenZipFromPfd(
            pfd: ParcelFileDescriptor,
            size: Long,
        ): SeekableZipArchive? {
            val dupPfd = runCatching { pfd.dup() }.getOrNull() ?: return null
            // AutoCloseInputStream delegates FD closing to dupPfd to satisfy Android fdsan ownership.
            val stream =
                try {
                    ParcelFileDescriptor.AutoCloseInputStream(dupPfd)
                } catch (_: Throwable) {
                    dupPfd.closeQuietly()
                    return null
                }
            val zip =
                try {
                    SeekableZipArchive.tryOpen(
                        channel = stream.channel,
                        fileSize = size,
                        ownerCloseable = stream,
                    )
                } catch (_: Throwable) {
                    null
                }
            if (zip == null) {
                stream.closeQuietly()
            }
            return zip
        }

        internal fun openFromFile(
            file: File,
            passphrases: List<CharArray> = emptyList(),
        ): ArchiveReader {
            val ext = file.extension.ifBlank { null }
            if (file.isFile && shouldProbeZip(ext)) {
                val channel = FileChannel.open(file.toPath(), StandardOpenOption.READ)
                val size =
                    try {
                        channel.size()
                    } catch (e: Throwable) {
                        channel.closeQuietly()
                        throw e
                    }
                if (size <= 0L) {
                    channel.closeQuietly()
                    throw IOException("Archive is empty or has unknown size: $size")
                }
                val zip =
                    try {
                        SeekableZipArchive.tryOpen(
                            channel = channel,
                            fileSize = size,
                            ownerCloseable = channel,
                        )
                    } catch (_: Throwable) {
                        null
                    }
                if (zip != null) {
                    return ArchiveReader(
                        zipBackend = zip,
                        address = 0L,
                        size = size,
                        passphrases = emptyList(),
                        archiveFormatHint = ext,
                    )
                }
                channel.closeQuietly()
            }

            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                ArchiveReader(
                    init = openFromPfd(pfd, ext, skipZipProbe = true),
                    passphrases = passphrases,
                    archiveFormatHint = ext,
                )
            }
        }

        private fun shouldProbeZip(archiveFormatHint: String?): Boolean {
            val hint = archiveFormatHint?.lowercase(Locale.ROOT) ?: return true
            return hint !in NON_ZIP_FORMAT_HINTS
        }
    }
}

internal class SeekableZipArchive private constructor(
    private val channel: FileChannel,
    private val ownerCloseable: Closeable,
    private val fileSize: Long,
    private val entries: List<ZipEntryMeta>,
    private val entriesByName: Map<String, ZipEntryMeta>,
) : Closeable {
    fun entriesSequence(): Sequence<ArchiveEntry> = entries.asSequence().map { it.archiveEntry }

    fun openEntryStream(
        entryName: String,
        onClose: () -> Unit,
    ): InputStream? {
        val meta = entriesByName[entryName] ?: return null
        val lfh = ByteArray(LFH_FIXED_SIZE)
        readFully(channel, meta.localHeaderOffset, lfh)
        if (readIntLE(lfh, 0) != LFH_SIGNATURE) {
            throw IOException("Corrupt ZIP local header for entry: $entryName")
        }
        val localGpFlag = readUShortLE(lfh, 6)
        if ((localGpFlag and GP_FLAG_ENCRYPTED) != 0 || (localGpFlag and GP_FLAG_STRONG_ENCRYPTED) != 0) {
            throw IOException("Encrypted ZIP entry encountered on unencrypted fast path: $entryName")
        }
        val localNameLen = readUShortLE(lfh, 26)
        val localExtraLen = readUShortLE(lfh, 28)
        val headerSize = LFH_FIXED_SIZE.toLong() + localNameLen + localExtraLen
        if (!isRangeWithin(meta.localHeaderOffset, headerSize, fileSize)) {
            throw IOException("ZIP entry header out of bounds: $entryName")
        }
        val dataOffset = meta.localHeaderOffset + headerSize
        if (!isRangeWithin(dataOffset, meta.compressedSize, fileSize)) {
            throw IOException("ZIP entry data out of bounds: $entryName")
        }

        return when (meta.method) {
            METHOD_STORED ->
                BoundedChannelInputStream(
                    channel = channel,
                    startOffset = dataOffset,
                    length = meta.compressedSize,
                    addDummyByte = false,
                    onClose = onClose,
                )
            METHOD_DEFLATED -> {
                val inflater = Inflater(true)
                val slice =
                    BoundedChannelInputStream(
                        channel = channel,
                        startOffset = dataOffset,
                        length = meta.compressedSize,
                        addDummyByte = true,
                        onClose = {},
                    )
                ZipInflaterInputStream(slice, inflater, onClose)
            }
            else -> throw IOException("Unsupported ZIP compression method: ${meta.method}")
        }
    }

    override fun close() {
        channel.closeQuietly()
        ownerCloseable.closeQuietly()
    }

    internal data class ZipEntryMeta(
        val archiveEntry: ArchiveEntry,
        val method: Int,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Long,
    )

    private class BoundedChannelInputStream(
        private val channel: FileChannel,
        startOffset: Long,
        length: Long,
        private val addDummyByte: Boolean,
        private val onClose: () -> Unit,
    ) : InputStream() {
        private var position = startOffset
        private var remaining = length
        private var dummySent = false
        private val closed = AtomicBoolean(false)
        private val singleByte = ByteArray(1)

        override fun read(): Int {
            val n = read(singleByte, 0, 1)
            return if (n <= 0) -1 else singleByte[0].toInt() and 0xFF
        }

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int {
            if (off < 0 || len < 0 || len > b.size - off) {
                throw IndexOutOfBoundsException()
            }
            if (closed.get()) throw IOException("ZIP entry stream closed")
            if (len == 0) return 0
            if (remaining <= 0L) {
                if (addDummyByte && !dummySent) {
                    dummySent = true
                    b[off] = 0
                    return 1
                }
                return -1
            }
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = channel.read(ByteBuffer.wrap(b, off, toRead), position)
            if (n <= 0) {
                throw EOFException("Unexpected EOF while reading ZIP entry")
            }
            position += n
            remaining -= n
            return n
        }

        override fun available(): Int =
            if (closed.get()) {
                0
            } else {
                remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }

        override fun close() {
            if (closed.compareAndSet(false, true)) {
                onClose()
            }
        }
    }

    private class ZipInflaterInputStream(
        private val slice: BoundedChannelInputStream,
        private val inflater: Inflater,
        private val onClose: () -> Unit,
    ) : InflaterInputStream(slice, inflater, INFLATER_BUFFER_SIZE) {
        private val isStreamClosed = AtomicBoolean(false)

        override fun close() {
            if (!isStreamClosed.compareAndSet(false, true)) return
            try {
                super.close()
            } finally {
                // InflaterInputStream does not end() a caller-supplied Inflater.
                inflater.end()
                slice.close()
                onClose()
            }
        }
    }

    companion object {
        private const val LFH_SIGNATURE = 0x04034B50
        private const val CD_SIGNATURE = 0x02014B50
        private const val EOCD_SIGNATURE = 0x06054B50
        private const val ZIP64_EOCD_LOCATOR_SIGNATURE = 0x07064B50
        private const val ZIP64_EOCD_SIGNATURE = 0x06064B50

        private const val LFH_FIXED_SIZE = 30
        private const val CD_FIXED_SIZE = 46
        private const val EOCD_MIN_SIZE = 22
        private const val ZIP64_LOCATOR_SIZE = 20
        private const val ZIP64_EOCD_MIN_SIZE = 56

        private const val GP_FLAG_ENCRYPTED = 0x0001
        private const val GP_FLAG_STRONG_ENCRYPTED = 0x0040
        private const val GP_FLAG_UTF8 = 0x0800

        private const val METHOD_STORED = 0
        private const val METHOD_DEFLATED = 8

        private const val EXTRA_ZIP64 = 0x0001
        private const val EXTRA_UNICODE_PATH = 0x7075
        private const val EXTRA_WINZIP_AES = 0x9901

        private const val FAST_TAIL_BYTES = 8192L
        private const val MAX_EOCD_SCAN_BYTES = EOCD_MIN_SIZE + 65535L
        private const val MAX_CENTRAL_DIR_BYTES = 64L * 1024L * 1024L
        private const val MAX_ENTRY_COUNT = 500_000L
        private const val INFLATER_BUFFER_SIZE = 8192

        fun tryOpen(
            channel: FileChannel,
            fileSize: Long,
            ownerCloseable: Closeable,
        ): SeekableZipArchive? {
            if (fileSize < EOCD_MIN_SIZE) return null

            val fastLen = minOf(fileSize, FAST_TAIL_BYTES).toInt()
            val fastStart = fileSize - fastLen
            val fastBuf = ByteArray(fastLen)

            if (fastStart > 0L) {
                val magic = ByteArray(4)
                if (!tryReadFully(channel, 0L, magic)) return null
                val firstSig = readIntLE(magic, 0)
                if (firstSig != LFH_SIGNATURE && firstSig != EOCD_SIGNATURE) return null
            }

            if (!tryReadFully(channel, fastStart, fastBuf)) return null
            if (fastStart == 0L) {
                val firstSig = readIntLE(fastBuf, 0)
                if (firstSig != LFH_SIGNATURE && firstSig != EOCD_SIGNATURE) return null
            }

            val eocd = findEocd(channel, fileSize, fastBuf, fastStart) ?: return null
            if (eocd.diskNumber != 0 || eocd.cdStartDisk != 0) return null

            var expectedEntries = eocd.totalEntries.toLong()
            var cdSize = eocd.cdSize
            var cdOffset = eocd.cdOffset

            val needsZip64 =
                eocd.entriesOnDisk == 0xFFFF ||
                    eocd.totalEntries == 0xFFFF ||
                    cdSize == 0xFFFFFFFFL ||
                    cdOffset == 0xFFFFFFFFL
            if (needsZip64) {
                val z64 = readZip64Eocd(channel, eocd.eocdOffset) ?: return null
                expectedEntries = z64.totalEntries
                cdSize = z64.cdSize
                cdOffset = z64.cdOffset
            }

            if (expectedEntries < 0L || expectedEntries > MAX_ENTRY_COUNT) return null
            if (cdSize < 0L || cdSize > MAX_CENTRAL_DIR_BYTES) return null
            if (!isRangeWithin(cdOffset, cdSize, eocd.eocdOffset)) return null

            val cdBytes: ByteArray
            val cdStartInBuf: Int
            val cdEndInBuf: Int
            if (cdOffset >= fastStart && isRangeWithin(cdOffset, cdSize, fileSize)) {
                cdBytes = fastBuf
                cdStartInBuf = (cdOffset - fastStart).toInt()
                cdEndInBuf = cdStartInBuf + cdSize.toInt()
            } else {
                cdBytes = ByteArray(cdSize.toInt())
                if (cdBytes.isNotEmpty() && !tryReadFully(channel, cdOffset, cdBytes)) return null
                cdStartInBuf = 0
                cdEndInBuf = cdBytes.size
            }

            val initialCap = expectedEntries.toInt().coerceAtMost(4096)
            val entries = ArrayList<ZipEntryMeta>(initialCap)
            val entriesByName = HashMap<String, ZipEntryMeta>(initialCap)
            var strictUtf8: java.nio.charset.CharsetDecoder? = null

            var pos = cdStartInBuf
            while (pos < cdEndInBuf) {
                if (pos + CD_FIXED_SIZE > cdEndInBuf) return null
                if (readIntLE(cdBytes, pos) != CD_SIGNATURE) return null

                val versionMadeBy = readUShortLE(cdBytes, pos + 4)
                val gpFlag = readUShortLE(cdBytes, pos + 8)
                if ((gpFlag and GP_FLAG_ENCRYPTED) != 0 || (gpFlag and GP_FLAG_STRONG_ENCRYPTED) != 0) {
                    return null
                }

                val method = readUShortLE(cdBytes, pos + 10)
                if (method != METHOD_STORED && method != METHOD_DEFLATED) {
                    return null
                }

                var compressedSize = readUIntLE(cdBytes, pos + 20)
                var uncompressedSize = readUIntLE(cdBytes, pos + 24)
                val nameLen = readUShortLE(cdBytes, pos + 28)
                val extraLen = readUShortLE(cdBytes, pos + 30)
                val commentLen = readUShortLE(cdBytes, pos + 32)
                val externalAttrs = readUIntLE(cdBytes, pos + 38)
                var localHeaderOffset = readUIntLE(cdBytes, pos + 42)

                val nameStart = pos + CD_FIXED_SIZE
                val extraStart = nameStart + nameLen
                val nextPos = extraStart + extraLen + commentLen
                if (nextPos > cdEndInBuf) return null

                var unicodePath: String? = null
                var extraPos = extraStart
                val extraEnd = extraStart + extraLen
                while (extraPos + 4 <= extraEnd) {
                    val headerId = readUShortLE(cdBytes, extraPos)
                    val dataSize = readUShortLE(cdBytes, extraPos + 2)
                    val dataStart = extraPos + 4
                    if (dataStart + dataSize > extraEnd) return null

                    when (headerId) {
                        EXTRA_WINZIP_AES -> return null
                        EXTRA_ZIP64 -> {
                            var zPos = dataStart
                            val zEnd = dataStart + dataSize
                            if (uncompressedSize == 0xFFFFFFFFL) {
                                if (zPos + 8 > zEnd) return null
                                uncompressedSize = readLongLE(cdBytes, zPos)
                                zPos += 8
                            }
                            if (compressedSize == 0xFFFFFFFFL) {
                                if (zPos + 8 > zEnd) return null
                                compressedSize = readLongLE(cdBytes, zPos)
                                zPos += 8
                            }
                            if (localHeaderOffset == 0xFFFFFFFFL) {
                                if (zPos + 8 > zEnd) return null
                                localHeaderOffset = readLongLE(cdBytes, zPos)
                                zPos += 8
                            }
                        }
                        EXTRA_UNICODE_PATH -> {
                            if (dataSize >= 5 && (cdBytes[dataStart].toInt() and 0xFF) == 1) {
                                val expectedCrc = readUIntLE(cdBytes, dataStart + 1)
                                val crc = CRC32().apply { update(cdBytes, nameStart, nameLen) }.value
                                if (crc == expectedCrc) {
                                    unicodePath = String(cdBytes, dataStart + 5, dataSize - 5, Charsets.UTF_8)
                                }
                            }
                        }
                    }
                    extraPos = dataStart + dataSize
                }

                if (compressedSize < 0L || uncompressedSize < 0L) return null
                if (!isRangeWithin(localHeaderOffset, LFH_FIXED_SIZE.toLong(), cdOffset)) return null

                val name =
                    if (unicodePath != null) {
                        unicodePath
                    } else if ((gpFlag and GP_FLAG_UTF8) != 0 || isPureAscii(cdBytes, nameStart, nameLen)) {
                        String(cdBytes, nameStart, nameLen, Charsets.UTF_8)
                    } else {
                        val decoder =
                            strictUtf8 ?: Charsets.UTF_8
                                .newDecoder()
                                .onMalformedInput(CodingErrorAction.REPORT)
                                .onUnmappableCharacter(CodingErrorAction.REPORT)
                                .also { strictUtf8 = it }
                        decodeStrictUtf8(cdBytes, nameStart, nameLen, decoder) ?: return null
                    }

                val hostOs = versionMadeBy ushr 8
                val unixMode = ((externalAttrs ushr 16) and 0xFFFFL).toInt()
                val unixType = unixMode and 0xF000
                val isFile =
                    when {
                        name.endsWith("/") -> false
                        hostOs == 3 && unixType != 0 -> unixType == 0x8000
                        hostOs == 0 && (externalAttrs and 0x10L) != 0L && uncompressedSize == 0L -> false
                        else -> true
                    }

                val meta =
                    ZipEntryMeta(
                        archiveEntry = ArchiveEntry(name, isFile),
                        method = method,
                        compressedSize = compressedSize,
                        uncompressedSize = uncompressedSize,
                        localHeaderOffset = localHeaderOffset,
                    )
                entries.add(meta)
                entriesByName.putIfAbsent(name, meta)
                pos = nextPos
            }

            if (entries.size.toLong() != expectedEntries) return null
            return SeekableZipArchive(
                channel = channel,
                ownerCloseable = ownerCloseable,
                fileSize = fileSize,
                entries = entries,
                entriesByName = entriesByName,
            )
        }

        private fun decodeStrictUtf8(
            bytes: ByteArray,
            offset: Int,
            length: Int,
            strictUtf8: java.nio.charset.CharsetDecoder,
        ): String? =
            try {
                strictUtf8.reset()
                strictUtf8.decode(ByteBuffer.wrap(bytes, offset, length)).toString()
            } catch (_: Exception) {
                null
            }

        private fun isPureAscii(
            bytes: ByteArray,
            offset: Int,
            length: Int,
        ): Boolean {
            for (i in offset until offset + length) {
                if (bytes[i] < 0) return false
            }
            return true
        }

        private data class EocdRecord(
            val eocdOffset: Long,
            val diskNumber: Int,
            val cdStartDisk: Int,
            val entriesOnDisk: Int,
            val totalEntries: Int,
            val cdSize: Long,
            val cdOffset: Long,
        )

        private data class Zip64EocdRecord(
            val totalEntries: Long,
            val cdSize: Long,
            val cdOffset: Long,
        )

        private fun findEocd(
            channel: FileChannel,
            fileSize: Long,
            fastBuf: ByteArray,
            fastStart: Long,
        ): EocdRecord? {
            scanEocdBuffer(fastBuf, fastStart)?.let { return it }

            val maxLen = minOf(fileSize, MAX_EOCD_SCAN_BYTES).toInt()
            if (maxLen <= fastBuf.size) return null
            val fullStart = fileSize - maxLen
            val fullBuf = ByteArray(maxLen)
            if (!tryReadFully(channel, fullStart, fullBuf)) return null
            return scanEocdBuffer(fullBuf, fullStart)
        }

        private fun scanEocdBuffer(
            buf: ByteArray,
            bufFileOffset: Long,
        ): EocdRecord? {
            var pos = buf.size - EOCD_MIN_SIZE
            while (pos >= 0) {
                if (readIntLE(buf, pos) == EOCD_SIGNATURE) {
                    val commentLen = readUShortLE(buf, pos + 20)
                    if (commentLen == buf.size - pos - EOCD_MIN_SIZE) {
                        return EocdRecord(
                            eocdOffset = bufFileOffset + pos,
                            diskNumber = readUShortLE(buf, pos + 4),
                            cdStartDisk = readUShortLE(buf, pos + 6),
                            entriesOnDisk = readUShortLE(buf, pos + 8),
                            totalEntries = readUShortLE(buf, pos + 10),
                            cdSize = readUIntLE(buf, pos + 12),
                            cdOffset = readUIntLE(buf, pos + 16),
                        )
                    }
                }
                pos--
            }
            return null
        }

        private fun readZip64Eocd(
            channel: FileChannel,
            eocdOffset: Long,
        ): Zip64EocdRecord? {
            val locatorOffset = eocdOffset - ZIP64_LOCATOR_SIZE
            if (locatorOffset < 0L) return null
            val locator = ByteArray(ZIP64_LOCATOR_SIZE)
            if (!tryReadFully(channel, locatorOffset, locator)) return null
            if (readIntLE(locator, 0) != ZIP64_EOCD_LOCATOR_SIGNATURE) return null
            if (readUIntLE(locator, 4) != 0L || readUIntLE(locator, 16) != 1L) return null

            val z64Offset = readLongLE(locator, 8)
            if (!isRangeWithin(z64Offset, ZIP64_EOCD_MIN_SIZE.toLong(), locatorOffset)) return null

            val z64 = ByteArray(ZIP64_EOCD_MIN_SIZE)
            if (!tryReadFully(channel, z64Offset, z64)) return null
            if (readIntLE(z64, 0) != ZIP64_EOCD_SIGNATURE) return null
            if (readUIntLE(z64, 16) != 0L || readUIntLE(z64, 20) != 0L) return null

            return Zip64EocdRecord(
                totalEntries = readLongLE(z64, 32),
                cdSize = readLongLE(z64, 40),
                cdOffset = readLongLE(z64, 48),
            )
        }

        private fun isRangeWithin(
            offset: Long,
            length: Long,
            limit: Long,
        ): Boolean = offset >= 0L && length >= 0L && offset <= limit && length <= limit - offset

        private fun tryReadFully(
            channel: FileChannel,
            startOffset: Long,
            dst: ByteArray,
        ): Boolean =
            try {
                readFully(channel, startOffset, dst)
                true
            } catch (_: IOException) {
                false
            }

        private fun readFully(
            channel: FileChannel,
            startOffset: Long,
            dst: ByteArray,
        ) {
            val buffer = ByteBuffer.wrap(dst)
            var pos = startOffset
            while (buffer.hasRemaining()) {
                val n = channel.read(buffer, pos)
                if (n <= 0) throw EOFException("Unexpected EOF at offset $pos")
                pos += n
            }
        }

        private fun readUShortLE(
            b: ByteArray,
            off: Int,
        ): Int = (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

        private fun readIntLE(
            b: ByteArray,
            off: Int,
        ): Int =
            (b[off].toInt() and 0xFF) or
                ((b[off + 1].toInt() and 0xFF) shl 8) or
                ((b[off + 2].toInt() and 0xFF) shl 16) or
                ((b[off + 3].toInt() and 0xFF) shl 24)

        private fun readUIntLE(
            b: ByteArray,
            off: Int,
        ): Long = readIntLE(b, off).toLong() and 0xFFFFFFFFL

        private fun readLongLE(
            b: ByteArray,
            off: Int,
        ): Long = readUIntLE(b, off) or (readUIntLE(b, off + 4) shl 32)
    }
}

private fun Closeable.closeQuietly() {
    try {
        close()
    } catch (_: Throwable) {
    }
}

fun File.archiveReader(passphrases: List<CharArray> = emptyList()): ArchiveReader =
    ArchiveReader.openFromFile(this, passphrases = passphrases)
