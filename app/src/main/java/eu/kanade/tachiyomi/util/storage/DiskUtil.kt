package eu.kanade.tachiyomi.util.storage

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.StatFs
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.os.EnvironmentCompat
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.util.lang.Hash
import java.io.File
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction

object DiskUtil {
    fun hashKeyForDisk(key: String): String = Hash.md5(key)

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
        var size: Long = 0
        if (f.isDirectory) {
            for (file in f.listFiles()) {
                size += getDirectorySize(file)
            }
        } else {
            size = f.length()
        }
        return size
    }

    /**
     * Gets the available space for the disk that a file path points to, in bytes.
     */
    fun getAvailableStorageSpace(f: UniFile): Long =
        try {
            val stat = StatFs(f.uri.path)
            stat.availableBlocksLong * stat.blockSizeLong
        } catch (_: Exception) {
            -1L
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
     * Don't display downloaded chapters in gallery apps creating `.nomedia`.
     */
    fun createNoMediaFile(
        dir: UniFile?,
        context: Context?,
    ) {
        if (dir != null && dir.exists()) {
            val nomedia = dir.findFile(".nomedia")
            if (nomedia == null) {
                dir.createFile(".nomedia")
                context?.let { scanMedia(it, dir.filePath) }
            }
        }
    }

    /**
     * Scans the given file so that it can be shown in gallery apps, for example.
     */
    fun scanMedia(
        context: Context,
        file: File,
    ) {
        scanMedia(context, file.path)
    }

    /**
     * Scans the given file so that it can be shown in gallery apps, for example.
     */
    fun scanMedia(
        context: Context,
        filePath: String?,
    ) {
        MediaScannerConnection.scanFile(context, arrayOf(filePath), null, null)
    }

    /**
     * Mutate the given filename to make it valid for a FAT filesystem,
     * replacing any invalid characters with "_". This method doesn't allow hidden files (starting
     * with a dot), but you can manually add it later.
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

    /**
     * Returns true if the given character is a valid filename character, false otherwise.
     */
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
