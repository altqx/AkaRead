package app.akaread.source

import android.content.ClipDescription
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.akaread.di.AppGraph
import app.akaread.util.storage.DiskUtil
import com.hippo.unifile.UniFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.Locale

object LocalArchiveImporter {
    private const val DEFAULT_SERIES_NAME = "Imported"

    val SUPPORTED_EXTENSIONS = setOf("cbz", "cbr", "cb7", "zip", "epub")

    val SUPPORTED_MIME_TYPES =
        setOf(
            "application/vnd.comicbook+zip",
            "application/vnd.comicbook-rar",
            "application/x-cbz",
            "application/x-cbr",
            "application/x-cb7",
            "application/epub+zip",
        )

    sealed interface ImportResult {
        data class Success(
            val seriesName: String,
            val fileName: String,
        ) : ImportResult

        data class Failure(
            val reason: String,
        ) : ImportResult
    }

    fun isSupportedArchiveName(fileName: String?): Boolean {
        if (fileName.isNullOrBlank() || '\u0000' in fileName) return false
        val baseName = extractBaseName(fileName)
        val ext = extensionOf(baseName)
        return ext in SUPPORTED_EXTENSIONS
    }

    fun isSupportedArchiveMimeType(mimeType: String?): Boolean {
        val normalized = normalizeMimeType(mimeType) ?: return false
        return normalized in SUPPORTED_MIME_TYPES
    }

    fun canAcceptDragDescription(description: ClipDescription): Boolean {
        val mimeTypes = List(description.mimeTypeCount) { index -> description.getMimeType(index) }
        return canAcceptDragMimeTypes(mimeTypes)
    }

    fun canAcceptDragMimeTypes(mimeTypes: List<String>): Boolean {
        if (mimeTypes.isEmpty()) return true
        return mimeTypes.any { raw ->
            val mime = normalizeMimeType(raw) ?: return@any false
            isSupportedArchiveMimeType(mime) ||
                mime == "application/octet-stream" ||
                mime == "application/zip" ||
                mime == "application/x-rar-compressed" ||
                mime == "application/vnd.rar" ||
                mime == "application/x-7z-compressed" ||
                mime == "text/uri-list" ||
                mime == "*/*" ||
                mime == "application/*"
        }
    }

    fun canImportIntent(
        context: Context,
        uri: Uri,
        mimeType: String?,
    ): Boolean {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT && uri.scheme != ContentResolver.SCHEME_FILE) {
            return false
        }
        if (isSupportedArchiveMimeType(mimeType)) return true
        val resolvedMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (isSupportedArchiveMimeType(resolvedMime)) return true
        return isSupportedArchiveName(resolveDisplayName(context, uri)) ||
            isSupportedArchiveName(uri.lastPathSegment)
    }

    fun deriveSeriesFolderName(fileName: String): String {
        val baseName = extractBaseName(fileName)
        val stem =
            if (isSupportedArchiveName(baseName)) {
                baseName.substringBeforeLast('.')
            } else {
                baseName.substringBeforeLast('.', missingDelimiterValue = baseName)
            }
        val sanitized = DiskUtil.buildValidFilename(stem)
        return if (sanitized == "(invalid)") DEFAULT_SERIES_NAME else sanitized
    }

    fun sanitizeArchiveFileName(fileName: String): String {
        val baseName = extractBaseName(fileName)
        val ext = extensionOf(baseName)
        val stem =
            if (ext.isNotEmpty()) {
                baseName.substringBeforeLast('.')
            } else {
                baseName
            }
        val safeStem = DiskUtil.buildValidFilename(stem).let { if (it == "(invalid)") DEFAULT_SERIES_NAME else it }
        return if (ext.isNotEmpty()) "$safeStem.$ext" else safeStem
    }

    suspend fun importArchive(
        context: Context,
        uri: Uri,
    ): ImportResult =
        withContext(Dispatchers.IO) {
            val rawName = resolveDisplayName(context, uri)
            val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            val effectiveName =
                resolveEffectiveFileName(rawName, mimeType)
                    ?: return@withContext ImportResult.Failure("Unsupported archive format")

            val inputStream =
                runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
                    ?: return@withContext ImportResult.Failure("Unable to read archive")

            inputStream.use { input ->
                val unifiedUniDir =
                    runCatching {
                        AppGraph.get().storageManager.getLocalSourceDirectory()
                    }.getOrNull()

                if (unifiedUniDir != null) {
                    val directDir =
                        unifiedUniDir.filePath
                            ?.let(::File)
                            ?.takeIf { it.exists() || it.mkdirs() }
                    if (directDir != null) {
                        copyStreamToLocalDir(directDir, effectiveName, input)
                    } else {
                        copyStreamToUniDir(unifiedUniDir, effectiveName, input)
                    }
                } else {
                    val legacyDir = LocalSource.getLegacyBaseDirectories(context).firstOrNull()
                    if (legacyDir == null || (!legacyDir.exists() && !legacyDir.mkdirs())) {
                        ImportResult.Failure("Local source directory is not available")
                    } else {
                        copyStreamToLocalDir(legacyDir, effectiveName, input)
                    }
                }
            }
        }

    internal fun resolveEffectiveFileName(
        rawName: String?,
        mimeType: String?,
    ): String? {
        if (rawName != null && isSupportedArchiveName(rawName)) {
            return rawName
        }
        val mimeExt = extensionForMimeType(mimeType) ?: return null
        if (rawName.isNullOrBlank()) {
            return "$DEFAULT_SERIES_NAME.$mimeExt"
        }
        val baseName = extractBaseName(rawName)
        if (baseName.isEmpty()) {
            return "$DEFAULT_SERIES_NAME.$mimeExt"
        }
        return if (isSupportedArchiveMimeType(mimeType) || extensionOf(baseName).isEmpty()) {
            "$baseName.$mimeExt"
        } else {
            null
        }
    }

    internal fun copyStreamToLocalDir(
        localDir: File,
        fileName: String,
        input: InputStream,
    ): ImportResult {
        if (!isSupportedArchiveName(fileName)) {
            return ImportResult.Failure("Unsupported archive format")
        }
        val seriesName = deriveSeriesFolderName(fileName)
        val safeFileName = sanitizeArchiveFileName(fileName)
        val seriesDir =
            LocalSource.resolveSafeChild(localDir, seriesName)
                ?: return ImportResult.Failure("Invalid series folder path")
        if (!seriesDir.exists() && !seriesDir.mkdirs()) {
            return ImportResult.Failure("Unable to create local source folder")
        }
        val destFile =
            LocalSource.resolveSafeChild(seriesDir, safeFileName)
                ?: return ImportResult.Failure("Invalid archive path")
        val tempFile =
            try {
                File.createTempFile(".import_", ".tmp", seriesDir)
            } catch (e: Exception) {
                return ImportResult.Failure(e.message ?: "Unable to create temporary file")
            }
        return try {
            tempFile.outputStream().use { out ->
                input.copyTo(out)
            }
            if (destFile.exists()) {
                destFile.delete()
            }
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
            ImportResult.Success(seriesName = seriesName, fileName = safeFileName)
        } catch (e: Exception) {
            tempFile.delete()
            ImportResult.Failure(e.message ?: "Failed to import archive")
        }
    }

    private fun copyStreamToUniDir(
        localDir: UniFile,
        fileName: String,
        input: InputStream,
    ): ImportResult {
        val seriesName = deriveSeriesFolderName(fileName)
        val safeFileName = sanitizeArchiveFileName(fileName)
        val seriesDir =
            localDir.createDirectory(seriesName)
                ?: return ImportResult.Failure("Unable to create local source folder")
        val tempFile =
            seriesDir.createFile(".import_${System.nanoTime()}.tmp")
                ?: return ImportResult.Failure("Unable to create temporary file")
        return try {
            tempFile.openOutputStream().use { out ->
                input.copyTo(out)
            }
            seriesDir.findFile(safeFileName)?.delete()
            if (!tempFile.renameTo(safeFileName)) {
                tempFile.delete()
                ImportResult.Failure("Unable to finalize imported archive")
            } else {
                ImportResult.Success(seriesName = seriesName, fileName = safeFileName)
            }
        } catch (e: Exception) {
            tempFile.delete()
            ImportResult.Failure(e.message ?: "Failed to import archive")
        }
    }

    private fun resolveDisplayName(
        context: Context,
        uri: Uri,
    ): String? {
        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            runCatching {
                context.contentResolver
                    .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0 && cursor.moveToFirst()) {
                            cursor.getString(index)?.takeIf { it.isNotBlank() }
                        } else {
                            null
                        }
                    }
            }.getOrNull()?.let { return it }
        }
        return uri.lastPathSegment?.takeIf { it.isNotBlank() }
    }

    private fun extractBaseName(fileName: String): String =
        fileName
            .replace("\u0000", "")
            .trim()
            .substringAfterLast('/')
            .substringAfterLast('\\')

    private fun extensionOf(baseName: String): String {
        val lastDot = baseName.lastIndexOf('.')
        if (lastDot <= 0 || lastDot == baseName.lastIndex) return ""
        return baseName.substring(lastDot + 1).lowercase(Locale.ROOT)
    }

    private fun normalizeMimeType(mimeType: String?): String? =
        mimeType
            ?.lowercase(Locale.ROOT)
            ?.substringBefore(';')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun extensionForMimeType(mimeType: String?): String? =
        when (normalizeMimeType(mimeType)) {
            "application/vnd.comicbook+zip", "application/x-cbz" -> "cbz"
            "application/vnd.comicbook-rar", "application/x-cbr" -> "cbr"
            "application/x-cb7" -> "cb7"
            "application/epub+zip" -> "epub"
            "application/zip" -> "zip"
            else -> null
        }
}
