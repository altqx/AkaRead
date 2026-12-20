package app.akaread.util.storage

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Returns the content uri of a file using [FileProvider].
 */
fun File.getUriCompat(
    context: Context,
    authority: String = "${context.packageName}.provider",
): Uri = FileProvider.getUriForFile(context, authority, this)
