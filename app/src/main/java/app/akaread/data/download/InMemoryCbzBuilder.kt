package app.akaread.data.download

import app.akaread.data.metadata.COMIC_INFO_FILE
import java.io.BufferedOutputStream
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
        check(!closed) { "InMemoryCbzBuilder is already closed" }
        val safeName = sanitizeEntryName(name)
        val crc = CRC32().apply { update(bytes) }.value

        removeExisting(safeName)

        if (!spilled && budget.tryAcquire(bytes.size.toLong())) {
            reservedBytes += bytes.size.toLong()
            if (reservedBytes > peakReservedBytes) peakReservedBytes = reservedBytes
            entries[safeName] = EntryData.InMemory(safeName, bytes.copyOf(), crc)
        } else {
            spillExistingEntriesToDisk()
            val spillFile = allocateSpillFile()
            spillFile.writeBytes(bytes)
            entries[safeName] = EntryData.Spilled(safeName, spillFile, bytes.size.toLong(), crc)
        }
    }

    fun addEntry(
        name: String,
        input: InputStream,
    ) {
        addEntry(name, input.readBytes())
    }

    fun addComicInfo(comicInfoXml: String) {
        addEntry(COMIC_INFO_FILE, comicInfoXml.toByteArray(Charsets.UTF_8))
    }

    fun writeTo(output: OutputStream): CbzBuildResult {
        check(!closed) { "InMemoryCbzBuilder is already closed" }
        val ordered = entries.values.sortedBy { it.name }
        var totalBytes = 0L
        val buffer = ByteArray(8192)

        ZipOutputStream(BufferedOutputStream(output)).use { zipOut ->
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
