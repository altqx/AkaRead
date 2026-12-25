package app.akaread.data.download

import app.akaread.data.metadata.COMIC_INFO_FILE
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SharedCbzMemoryBudget(
    val maxBytes: Long = DEFAULT_MAX_BYTES,
) {
    private val used = AtomicLong(0L)

    val usedBytes: Long
        get() = used.get()

    fun tryAcquire(bytes: Long): Boolean {
        if (bytes <= 0L) return true
        while (true) {
            val current = used.get()
            if (current + bytes > maxBytes) return false
            if (used.compareAndSet(current, current + bytes)) return true
        }
    }

    fun release(bytes: Long) {
        if (bytes <= 0L) return
        while (true) {
            val current = used.get()
            val next = (current - bytes).coerceAtLeast(0L)
            if (used.compareAndSet(current, next)) return
        }
    }

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 64L * 1024L * 1024L
        val DEFAULT: SharedCbzMemoryBudget = SharedCbzMemoryBudget(DEFAULT_MAX_BYTES)
    }
}

data class CbzBuildResult(
    val entryCount: Int,
    val totalBytes: Long,
    val spilledToDisk: Boolean,
    val inMemoryPeakBytes: Long,
)

class InMemoryCbzBuilder(
    private val spillDir: File,
    private val budget: SharedCbzMemoryBudget = SharedCbzMemoryBudget.DEFAULT,
) : Closeable {
    private sealed class EntryData(
        val name: String,
        val size: Long,
        val crc32: Long,
    ) {
        class InMemory(
            name: String,
            val bytes: ByteArray,
            crc32: Long,
        ) : EntryData(name, bytes.size.toLong(), crc32)

        class Spilled(
            name: String,
            val file: File,
            size: Long,
            crc32: Long,
        ) : EntryData(name, size, crc32)
    }

    private val entries = linkedMapOf<String, EntryData>()
    private var reservedBytes: Long = 0L
    private var peakReservedBytes: Long = 0L
    private var spilled: Boolean = false
    private var sessionSpillDir: File? = null
    private var closed: Boolean = false

    fun addEntry(
        name: String,
        bytes: ByteArray,
    ) {
        addEntryInternal(name, bytes, copyBytes = true)
    }

    fun addEntry(
        name: String,
        input: InputStream,
        sizeHint: Long = -1L,
    ) {
        check(!closed) { "InMemoryCbzBuilder is already closed" }
        val safeName = sanitizeEntryName(name)
        removeExisting(safeName)

        if (spilled) {
            streamInputToSpill(safeName, input)
            return
        }

        if (sizeHint > 0L) {
            if (sizeHint <= Int.MAX_VALUE && budget.tryAcquire(sizeHint)) {
                var acquired = sizeHint
                try {
                    val buf = ByteArray(sizeHint.toInt())
                    var totalRead = 0
                    while (totalRead < buf.size) {
                        val read = input.read(buf, totalRead, buf.size - totalRead)
                        if (read < 0) break
                        totalRead += read
                    }
                    val extraByte = if (totalRead == buf.size) input.read() else -1
                    if (extraByte == -1) {
                        val finalBytes =
                            if (totalRead == buf.size) {
                                buf
                            } else {
                                val excess = sizeHint - totalRead.toLong()
                                budget.release(excess)
                                acquired = totalRead.toLong()
                                buf.copyOf(totalRead)
                            }
                        val crc = CRC32().apply { update(finalBytes) }.value
                        reservedBytes += acquired
                        if (reservedBytes > peakReservedBytes) peakReservedBytes = reservedBytes
                        entries[safeName] = EntryData.InMemory(safeName, finalBytes, crc)
                        return
                    }
                    budget.release(acquired)
                    acquired = 0L
                    addStreamWithPrefix(safeName, buf, totalRead, extraByte, input)
                    return
                } catch (e: Throwable) {
                    if (acquired > 0L) budget.release(acquired)
                    throw e
                }
            } else {
                spillExistingEntriesToDisk()
                streamInputToSpill(safeName, input)
                return
            }
        }

        addStreamWithPrefix(safeName, prefix = null, prefixLen = 0, extraByte = -1, input = input)
    }

    fun addComicInfo(comicInfoXml: String) {
        addEntryInternal(COMIC_INFO_FILE, comicInfoXml.toByteArray(Charsets.UTF_8), copyBytes = false)
    }

    private fun addEntryInternal(
        name: String,
        bytes: ByteArray,
        copyBytes: Boolean,
    ) {
        check(!closed) { "InMemoryCbzBuilder is already closed" }
        val safeName = sanitizeEntryName(name)
        val crc = CRC32().apply { update(bytes) }.value

        removeExisting(safeName)

        if (!spilled && budget.tryAcquire(bytes.size.toLong())) {
            reservedBytes += bytes.size.toLong()
            if (reservedBytes > peakReservedBytes) peakReservedBytes = reservedBytes
            val storedBytes = if (copyBytes) bytes.copyOf() else bytes
            entries[safeName] = EntryData.InMemory(safeName, storedBytes, crc)
        } else {
            spillExistingEntriesToDisk()
            val spillFile = allocateSpillFile()
            spillFile.writeBytes(bytes)
            entries[safeName] = EntryData.Spilled(safeName, spillFile, bytes.size.toLong(), crc)
        }
    }

    private fun addStreamWithPrefix(
        safeName: String,
        prefix: ByteArray?,
        prefixLen: Int,
        extraByte: Int,
        input: InputStream,
    ) {
        val maxInMemory = (budget.maxBytes - budget.usedBytes).coerceAtLeast(0L)
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        val baos = ExposedByteArrayOutputStream(prefixLen.coerceAtLeast(8192))
        val crc = CRC32()
        var total = 0L

        if (prefix != null && prefixLen > 0) {
            baos.write(prefix, 0, prefixLen)
            crc.update(prefix, 0, prefixLen)
            total += prefixLen
        }
        if (extraByte >= 0) {
            baos.write(extraByte)
            crc.update(extraByte)
            total += 1L
        }

        if (total > maxInMemory) {
            spillExistingEntriesToDisk()
            streamPrefixAndInputToSpill(safeName, baos.rawBuffer(), baos.size(), crc, total, input, buffer)
            return
        }

        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxInMemory) {
                spillExistingEntriesToDisk()
                val spillFile = allocateSpillFile()
                FileOutputStream(spillFile).use { fos ->
                    BufferedOutputStream(fos).use { bos ->
                        if (baos.size() > 0) {
                            bos.write(baos.rawBuffer(), 0, baos.size())
                        }
                        bos.write(buffer, 0, read)
                        crc.update(buffer, 0, read)
                        while (true) {
                            val more = input.read(buffer)
                            if (more <= 0) break
                            bos.write(buffer, 0, more)
                            crc.update(buffer, 0, more)
                            total += more
                        }
                    }
                }
                entries[safeName] = EntryData.Spilled(safeName, spillFile, total, crc.value)
                return
            }
            baos.write(buffer, 0, read)
            crc.update(buffer, 0, read)
        }

        val finalBytes = baos.toOwnedByteArray()
        if (budget.tryAcquire(total)) {
            reservedBytes += total
            if (reservedBytes > peakReservedBytes) peakReservedBytes = reservedBytes
            entries[safeName] = EntryData.InMemory(safeName, finalBytes, crc.value)
        } else {
            spillExistingEntriesToDisk()
            val spillFile = allocateSpillFile()
            spillFile.writeBytes(finalBytes)
            entries[safeName] = EntryData.Spilled(safeName, spillFile, total, crc.value)
        }
    }

    private fun streamInputToSpill(
        safeName: String,
        input: InputStream,
    ) {
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        val crc = CRC32()
        streamPrefixAndInputToSpill(safeName, null, 0, crc, 0L, input, buffer)
    }

    private fun streamPrefixAndInputToSpill(
        safeName: String,
        prefix: ByteArray?,
        prefixLen: Int,
        crc: CRC32,
        initialSize: Long,
        input: InputStream,
        buffer: ByteArray,
    ) {
        val spillFile = allocateSpillFile()
        var total = initialSize
        FileOutputStream(spillFile).use { fos ->
            if (prefix != null && prefixLen > 0) {
                fos.write(prefix, 0, prefixLen)
            }
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                fos.write(buffer, 0, read)
                crc.update(buffer, 0, read)
                total += read
            }
        }
        entries[safeName] = EntryData.Spilled(safeName, spillFile, total, crc.value)
    }

    private class ExposedByteArrayOutputStream(
        initialCapacity: Int,
    ) : ByteArrayOutputStream(initialCapacity) {
        fun rawBuffer(): ByteArray = buf

        fun toOwnedByteArray(): ByteArray = if (count == buf.size) buf else toByteArray()
    }

    fun writeTo(output: OutputStream): CbzBuildResult {
        check(!closed) { "InMemoryCbzBuilder is already closed" }
        val ordered = entries.values.sortedBy { it.name }
        var totalBytes = 0L
        val buffer = ByteArray(STREAM_BUFFER_SIZE)

        ZipOutputStream(BufferedOutputStream(output, STREAM_BUFFER_SIZE)).use { zipOut ->
            zipOut.setMethod(ZipEntry.STORED)
            for (item in ordered) {
                val zipEntry =
                    ZipEntry(item.name).apply {
                        method = ZipEntry.STORED
                        size = item.size
                        compressedSize = item.size
                        crc = item.crc32
                    }
                zipOut.putNextEntry(zipEntry)
                when (item) {
                    is EntryData.InMemory -> zipOut.write(item.bytes)
                    is EntryData.Spilled -> {
                        FileInputStream(item.file).use { fis ->
                            while (true) {
                                val read = fis.read(buffer)
                                if (read <= 0) break
                                zipOut.write(buffer, 0, read)
                            }
                        }
                    }
                }
                zipOut.closeEntry()
                totalBytes += item.size
            }
        }

        val result =
            CbzBuildResult(
                entryCount = ordered.size,
                totalBytes = totalBytes,
                spilledToDisk = spilled,
                inMemoryPeakBytes = peakReservedBytes,
            )
        close()
        return result
    }

    fun writeToFile(targetFile: File): CbzBuildResult {
        targetFile.parentFile?.mkdirs()
        val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        try {
            val result = FileOutputStream(tmpFile).use { writeTo(it) }
            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            return result
        } catch (e: Throwable) {
            tmpFile.delete()
            throw e
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        if (reservedBytes > 0L) {
            budget.release(reservedBytes)
            reservedBytes = 0L
        }
        entries.clear()
        sessionSpillDir?.deleteRecursively()
        sessionSpillDir = null
    }

    private fun removeExisting(safeName: String) {
        when (val existing = entries.remove(safeName)) {
            is EntryData.InMemory -> {
                budget.release(existing.size)
                reservedBytes = (reservedBytes - existing.size).coerceAtLeast(0L)
            }
            is EntryData.Spilled -> existing.file.delete()
            null -> Unit
        }
    }

    private fun spillExistingEntriesToDisk() {
        spilled = true
        val toConvert = entries.values.filterIsInstance<EntryData.InMemory>()
        for (item in toConvert) {
            val spillFile = allocateSpillFile()
            spillFile.writeBytes(item.bytes)
            entries[item.name] = EntryData.Spilled(item.name, spillFile, item.size, item.crc32)
        }
        if (reservedBytes > 0L) {
            budget.release(reservedBytes)
            reservedBytes = 0L
        }
    }

    private fun allocateSpillFile(): File {
        val dir =
            sessionSpillDir
                ?: File(spillDir, "cbz-spill-${UUID.randomUUID()}").also {
                    if (!it.exists() && !it.mkdirs()) {
                        throw IOException("Failed to create CBZ spill directory: ${it.absolutePath}")
                    }
                    sessionSpillDir = it
                }
        return File(dir, "entry-${UUID.randomUUID()}.bin")
    }

    companion object {
        private const val STREAM_BUFFER_SIZE = 64 * 1024

        internal fun sanitizeEntryName(raw: String): String {
            val normalized = raw.replace('\\', '/').trimStart('/')
            val segments =
                normalized
                    .split('/')
                    .filter { it.isNotEmpty() && it != "." && it != ".." }
            require(segments.isNotEmpty()) { "Invalid CBZ entry name: $raw" }
            return segments.joinToString("/")
        }
    }
}
