package app.akaread.util.storage.archive

import me.zhanghai.android.libarchive.Archive
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import me.zhanghai.android.libarchive.ArchiveEntry as LibArchiveEntry

internal class ArchiveInputStream(
    buffer: Long,
    size: Long,
    private val onClose: () -> Unit = {},
) : InputStream() {
    private val lock = Any()
    private var isClosed = false
    private val archive = Archive.readNew()

    init {
        try {
            Archive.setCharset(archive, Charsets.UTF_8.name().toByteArray())
            Archive.readSupportFilterAll(archive)
            Archive.readSupportFormatAll(archive)
            Archive.readOpenMemoryUnsafe(archive, buffer, size)
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    private val oneByteBuffer = ByteBuffer.allocateDirect(1)

    override fun read(): Int =
        synchronized(lock) {
            if (isClosed) throw IOException("ArchiveInputStream closed")
            oneByteBuffer.clear()
            Archive.readData(archive, oneByteBuffer)
            oneByteBuffer.flip()
            if (oneByteBuffer.hasRemaining()) oneByteBuffer.get().toUByte().toInt() else -1
        }

    override fun read(
        b: ByteArray,
        off: Int,
        len: Int,
    ): Int =
        synchronized(lock) {
            if (isClosed) throw IOException("ArchiveInputStream closed")
            if (len == 0) return 0
            val buffer = ByteBuffer.wrap(b, off, len)
            Archive.readData(archive, buffer)
            val read = buffer.position() - off
            if (read > 0) read else -1
        }

    override fun close() {
        val shouldNotify =
            synchronized(lock) {
                if (isClosed) return
                isClosed = true
                if (archive != 0L) {
                    Archive.readFree(archive)
                }
                true
            }
        if (shouldNotify) {
            onClose()
        }
    }

    fun getNextEntry(): ArchiveEntry? {
        synchronized(lock) {
            if (isClosed) throw IOException("ArchiveInputStream closed")
            while (true) {
                val entry = Archive.readNextHeader(archive)
                if (entry == 0L) return null
                val name = LibArchiveEntry.pathnameUtf8(entry) ?: LibArchiveEntry.pathname(entry)?.decodeToString() ?: continue
                val isFile = LibArchiveEntry.filetype(entry) == LibArchiveEntry.AE_IFREG
                return ArchiveEntry(name, isFile)
            }
        }
    }
}
