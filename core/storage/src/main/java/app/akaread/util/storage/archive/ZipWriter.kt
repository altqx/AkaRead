package app.akaread.util.storage.archive

import android.content.Context
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import com.hippo.unifile.UniFile
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.concurrent.Volatile

class ZipWriter(
    private val context: Context,
    private val pfd: ParcelFileDescriptor,
) : Closeable {
    private val archive: Long
    private val entry: Long
    private val buffer = ByteBuffer.allocateDirect(8192)

    @Volatile
    private var isClosed = false

    init {
        var openedArchive = 0L
        var openedEntry = 0L
        try {
            openedArchive = Archive.writeNew()
            openedEntry = ArchiveEntry.new2(openedArchive)
            Archive.setCharset(openedArchive, Charsets.UTF_8.name().toByteArray())
            Archive.writeSetFormatZip(openedArchive)
            Archive.writeZipSetCompressionStore(openedArchive)
            Archive.writeOpenFd(openedArchive, pfd.fd)
        } catch (e: Throwable) {
            if (openedEntry != 0L) ArchiveEntry.free(openedEntry)
            if (openedArchive != 0L) Archive.writeFree(openedArchive)
            pfd.close()
            throw e
        }
        archive = openedArchive
        entry = openedEntry
    }

    constructor(context: Context, file: UniFile) : this(context, file.openFileDescriptor(context, "wt"))

    fun write(file: UniFile) {
        val name = file.name ?: return
        file.openFileDescriptor(context, "r").use {
            val fd = it.fileDescriptor
            ArchiveEntry.clear(entry)
            ArchiveEntry.setPathnameUtf8(entry, name)
            val stat = Os.fstat(fd)
            val archiveStat = stat.toArchiveStat()
            if (stat.st_size <= 0L) {
                val fileLength = file.length()
                if (fileLength > 0L) {
                    archiveStat.stSize = fileLength
                    if (!OsConstants.S_ISREG(stat.st_mode)) {
                        archiveStat.stMode = (stat.st_mode and OsConstants.S_IFMT.inv()) or OsConstants.S_IFREG
                    }
                }
            }
            ArchiveEntry.setStat(entry, archiveStat)
            Archive.writeHeader(archive, entry)
            while (true) {
                buffer.clear()
                Os.read(fd, buffer)
                if (buffer.position() == 0) break
                buffer.flip()
                while (buffer.hasRemaining()) {
                    val before = buffer.position()
                    Archive.writeData(archive, buffer)
                    if (buffer.position() <= before) {
                        throw IOException("Failed to write archive entry data: $name")
                    }
                }
            }
            Archive.writeFinishEntry(archive)
        }
    }

    override fun close() {
        synchronized(this) {
            if (isClosed) return
            isClosed = true
        }
        try {
            ArchiveEntry.free(entry)
            Archive.writeFree(archive)
        } finally {
            pfd.close()
        }
    }
}

private fun StructStat.toArchiveStat() =
    ArchiveEntry.StructStat().apply {
        stDev = st_dev
        stMode = st_mode
        stNlink = st_nlink.toInt()
        stUid = st_uid
        stGid = st_gid
        stRdev = st_rdev
        stSize = st_size
        stBlksize = st_blksize
        stBlocks = st_blocks
        stAtim = st_atime.toTimespec()
        stMtim = st_mtime.toTimespec()
        stCtim = st_ctime.toTimespec()
        stIno = st_ino
    }

private fun Long.toTimespec() = ArchiveEntry.StructTimespec().also { it.tvSec = this }
