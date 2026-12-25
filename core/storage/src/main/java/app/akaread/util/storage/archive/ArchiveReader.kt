package app.akaread.util.storage.archive

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

class ArchiveReader(
    pfd: ParcelFileDescriptor,
    passphrases: List<CharArray> = emptyList(),
    private val archiveFormatHint: String? = null,
) : Closeable {
    private val size = pfd.statSize
    private val address: Long
    private val lock = Any()
    private var isClosed = false
    private var openStreams = 0
    private var unmapped = false
    private val storedPassphrases: List<CharArray> = passphrases.map { it.copyOf() }

    init {
        if (size <= 0L) {
            storedPassphrases.forEach { it.fill('\u0000') }
            throw IOException("Archive is empty or has unknown size: $size")
        }
        address = Os.mmap(0, size, OsConstants.PROT_READ, OsConstants.MAP_PRIVATE, pfd.fileDescriptor, 0)
    }

    private fun openStream(): ArchiveInputStream {
        val released = AtomicBoolean(false)
        val release = {
            if (released.compareAndSet(false, true)) {
                onStreamClosed()
            }
        }
        val passphrasesCopy =
            synchronized(lock) {
                if (isClosed) throw IOException("ArchiveReader closed")
                openStreams++
                storedPassphrases.map { it.copyOf() }
            }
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
        val shouldUnmap =
            synchronized(lock) {
                openStreams--
                if (isClosed && openStreams == 0 && !unmapped) {
                    unmapped = true
                    true
                } else {
                    false
                }
            }
        if (shouldUnmap) {
            Os.munmap(address, size)
        }
    }

    fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T =
        openStream().use {
            block(generateSequence { it.getNextEntry() })
        }

    fun getInputStream(entryName: String): InputStream? {
        val archive = openStream()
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
        val shouldUnmap =
            synchronized(lock) {
                if (isClosed) return
                isClosed = true
                storedPassphrases.forEach { it.fill('\u0000') }
                if (openStreams == 0 && !unmapped) {
                    unmapped = true
                    true
                } else {
                    false
                }
            }
        if (shouldUnmap) {
            Os.munmap(address, size)
        }
    }
}

fun File.archiveReader(passphrases: List<CharArray> = emptyList()): ArchiveReader =
    ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY).use {
        ArchiveReader(it, passphrases = passphrases, archiveFormatHint = extension.ifBlank { null })
    }
