package eu.kanade.tachiyomi.util.storage.archive

import android.content.Context
import android.os.ParcelFileDescriptor
import com.hippo.unifile.UniFile

internal fun UniFile.openFileDescriptorOrNull(
    context: Context,
    mode: String,
): ParcelFileDescriptor? = context.contentResolver.openFileDescriptor(uri, mode)

internal fun UniFile.openFileDescriptor(
    context: Context,
    mode: String,
): ParcelFileDescriptor = openFileDescriptorOrNull(context, mode) ?: error("Failed to open file descriptor: ${filePath ?: uri}")

fun UniFile.archiveReader(context: Context): ArchiveReader = openFileDescriptor(context, "r").use { ArchiveReader(it) }
