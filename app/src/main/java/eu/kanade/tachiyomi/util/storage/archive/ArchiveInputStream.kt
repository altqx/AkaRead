package eu.kanade.tachiyomi.util.storage.archive

import me.zhanghai.android.libarchive.Archive
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.concurrent.Volatile
import me.zhanghai.android.libarchive.ArchiveEntry as LibArchiveEntry

internal class ArchiveInputStream(
    buffer: Long,
    size: Long,
) : InputStream() {
    private val lock = Any()

    @Volatile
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

    override fun read(): Int {
        read(oneByteBuffer)
        return if (oneByteBuffer.hasRemaining()) oneByteBuffer.get().toUByte().toInt() else -1
    }

    override fun read(
        b: ByteArray,
        off: Int,
        len: Int,
    ): Int {
        if (len == 0) return 0
        val buffer = ByteBuffer.wrap(b, off, len)
        Archive.readData(archive, buffer)
        val read = buffer.position() - off
        return if (read > 0) read else -1
    }

    private fun read(buffer: ByteBuffer) {
        buffer.clear()
        Archive.readData(archive, buffer)
        buffer.flip()
    }

    override fun close() {
        synchronized(lock) {
            if (isClosed) return
            isClosed = true
        }
        Archive.readFree(archive)
    }

    fun getNextEntry(): ArchiveEntry? {
        while (true) {
            val entry = Archive.readNextHeader(archive)
            if (entry == 0L) return null
            val name = LibArchiveEntry.pathnameUtf8(entry) ?: LibArchiveEntry.pathname(entry)?.decodeToString() ?: continue
            val isFile = LibArchiveEntry.filetype(entry) == LibArchiveEntry.AE_IFREG
            return ArchiveEntry(name, isFile)
        }
    }
}
