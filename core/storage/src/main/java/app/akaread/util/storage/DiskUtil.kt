package app.akaread.util.storage

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.StatFs
import android.system.Os
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.os.EnvironmentCompat
import com.hippo.unifile.UniFile
import java.io.File
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest

object DiskUtil {
    private val md5Digest: ThreadLocal<MessageDigest> =
        ThreadLocal.withInitial { MessageDigest.getInstance("MD5") }

    fun hashKeyForDisk(key: String): String {
        val digest = md5Digest.get()!!
        digest.reset()
        return digest
            .digest(key.toByteArray())
            .toHexString(lowercaseHexFormat)
    }

    fun formattedPath(
        context: Context,
        uriString: String,
    ): String {
        if (uriString.isBlank()) return ""
        val uri = uriString.toUri()
        return UniFile.fromUri(context, uri)?.filePath
            ?: uri.path
            ?: uriString
    }

    fun getDirectorySize(f: File): Long {
        if (!f.isDirectory) return f.length()
        var size = 0L
        for (file in f.listFiles().orEmpty()) {
            size += getDirectorySize(file)
        }
        return size
    }

    /**
     * Gets the available space for the disk that a file path points to, in bytes.
     */
    fun getAvailableStorageSpace(f: UniFile): Long =
        try {
            val path = f.filePath ?: f.uri.path
            if (path.isNullOrBlank()) {
                -1L
            } else {
                val stat = StatFs(path)
                stat.availableBlocksLong * stat.blockSizeLong
            }
        } catch (_: Exception) {
            -1L
        }

    fun getAvailableStorageSpace(
        context: Context,
        f: UniFile,
    ): Long {
        val fromPath = getAvailableStorageSpace(f)
        if (fromPath != -1L) return fromPath
        return try {
            context.contentResolver.openFileDescriptor(f.uri, "r")?.use { pfd ->
                val stat = Os.fstatvfs(pfd.fileDescriptor)
                val blockSize = if (stat.f_frsize > 0L) stat.f_frsize else stat.f_bsize
                stat.f_bavail * blockSize
            } ?: -1L
        } catch (_: Exception) {
            -1L
        }
    }

    fun getAvailableStorageSpace(f: File): Long =
        try {
            val stat = StatFs(f.path)
            stat.availableBlocksLong * stat.blockSizeLong
        } catch (_: Exception) {
            -1L
        }

    fun getTotalStorageSpace(f: File): Long =
        try {
            val stat = StatFs(f.path)
            stat.blockCountLong * stat.blockSizeLong
        } catch (_: Exception) {
            -1L
        }

    /**
     * Returns the root folders of all the available external storages.
     */
    fun getExternalStorages(context: Context): Collection<File> {
        val directories = mutableSetOf<File>()
        directories +=
            ContextCompat
                .getExternalFilesDirs(context, null)
                .filterNotNull()
                .mapNotNull {
                    val file = File(it.absolutePath.substringBefore("/Android/"))
                    val state = EnvironmentCompat.getStorageState(file)
                    if (state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY) {
                        file
                    } else {
                        null
                    }
                }

        return directories
    }

    /**
     * Don't display downloaded chapters in gallery apps by creating `.nomedia`.
     */
    fun createNoMediaFile(
        dir: UniFile?,
        context: Context?,
    ) {
        if (dir == null) return
        try {
            if (dir.exists()) {
                val nomedia = dir.findFile(NOMEDIA_FILE)
                if (nomedia == null) {
                    dir.createFile(NOMEDIA_FILE)
                    context?.let { scanMedia(it, dir.filePath) }
                }
            }
        } catch (_: SecurityException) {
        } catch (_: IllegalArgumentException) {
        }
    }

    /**
     * Scans the given file so that it can be shown in gallery apps.
     */
    fun scanMedia(
        context: Context,
        file: File,
    ) {
        scanMedia(context, file.path)
    }

    /**
     * Scans the given file path so that it can be shown in gallery apps.
     */
    fun scanMedia(
        context: Context,
        filePath: String?,
    ) {
        if (filePath.isNullOrBlank()) return
        MediaScannerConnection.scanFile(context, arrayOf(filePath), null, null)
    }

    /**
     * Mutates the given filename to make it valid for a FAT filesystem, replacing invalid
     * characters with "_" and disallowing leading dots.
     */
    fun buildValidFilename(
        origName: String,
        maxBytes: Int = MAX_FILE_NAME_BYTES,
        disallowNonAscii: Boolean = false,
    ): String {
        val name = origName.trim('.', ' ')
        if (name.isEmpty()) {
            return "(invalid)"
        }
        val sb = StringBuilder(name.length)
        var i = 0
        while (i < name.length) {
            val codePoint = name.codePointAt(i)
            val charCount = Character.charCount(codePoint)
            if (disallowNonAscii && codePoint >= 0x80) {
                sb.append(
                    String(Character.toChars(codePoint))
                        .toByteArray(Charsets.UTF_8)
                        .toHexString(lowercaseHexFormat),
                )
            } else if (charCount == 1 && !isValidFatFilenameChar(name[i])) {
                sb.append('_')
            } else {
                sb.appendCodePoint(codePoint)
            }
            i += charCount
        }
        return truncateToLength(sb.toString(), maxBytes)
            .trimEnd('.', ' ')
            .ifEmpty { "(invalid)" }
    }

    fun truncateToLength(
        s: String,
        maxBytes: Int,
    ): String {
        if (maxBytes <= 0) {
            return ""
        }
        val charset = Charsets.UTF_8
        val sba = s.toByteArray(charset)
        if (sba.size <= maxBytes) {
            return s
        }
        val decoder = charset.newDecoder()
        val bb = ByteBuffer.wrap(sba, 0, maxBytes)
        val cb = CharBuffer.allocate(maxBytes)
        // Drop an incomplete trailing UTF-8 sequence rather than emitting U+FFFD.
        decoder.onMalformedInput(CodingErrorAction.IGNORE)
        decoder.decode(bb, cb, true)
        decoder.flush(cb)
        return String(cb.array(), 0, cb.position())
    }

    private fun isValidFatFilenameChar(c: Char): Boolean {
        if (0x00.toChar() <= c && c <= 0x1f.toChar()) {
            return false
        }
        return when (c) {
            '"', '*', '/', ':', '<', '>', '?', '\\', '|', 0x7f.toChar() -> false
            else -> true
        }
    }

    private val lowercaseHexFormat = HexFormat { upperCase = false }

    const val NOMEDIA_FILE = ".nomedia"

    // 255-byte ext4 limit minus 15 bytes reserved for FUSE layers.
    const val MAX_FILE_NAME_BYTES = 240
}
