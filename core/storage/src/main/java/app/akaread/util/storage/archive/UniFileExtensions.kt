package app.akaread.util.storage.archive

import android.content.Context
import android.os.ParcelFileDescriptor
import com.hippo.unifile.UniFile

fun UniFile.openFileDescriptorOrNull(
    context: Context,
    mode: String,
): ParcelFileDescriptor? =
    try {
        context.contentResolver.openFileDescriptor(uri, mode)
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: UnsupportedOperationException) {
        null
    }

internal fun UniFile.openFileDescriptor(
    context: Context,
    mode: String,
): ParcelFileDescriptor = openFileDescriptorOrNull(context, mode) ?: error("Failed to open file descriptor: ${filePath ?: uri}")

fun UniFile.archiveReader(
    context: Context,
    passphrases: List<CharArray> = emptyList(),
): ArchiveReader {
    val ext = name?.let(ArchiveFormat::extensionOf)?.ifBlank { null }
    return openFileDescriptor(context, "r").use {
        ArchiveReader(it, passphrases = passphrases, archiveFormatHint = ext)
    }
}
