package eu.kanade.tachiyomi.util.storage.archive

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.concurrent.Volatile

class ArchiveReader(
    pfd: ParcelFileDescriptor,
) : Closeable {
    private val size = pfd.statSize
    private val address: Long

    @Volatile
    private var isClosed = false

    init {
        if (size <= 0L) {
            throw IOException("Archive is empty or has unknown size: $size")
        }
        address = Os.mmap(0, size, OsConstants.PROT_READ, OsConstants.MAP_PRIVATE, pfd.fileDescriptor, 0)
    }

    fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T =
        ArchiveInputStream(address, size).use {
            block(generateSequence { it.getNextEntry() })
        }

    fun getInputStream(entryName: String): InputStream? {
        val archive = ArchiveInputStream(address, size)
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

    override fun close() {
        synchronized(this) {
            if (isClosed) return
            isClosed = true
        }
        Os.munmap(address, size)
    }
}

fun File.archiveReader(): ArchiveReader = ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY).use { ArchiveReader(it) }
