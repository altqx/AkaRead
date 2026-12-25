package app.akaread.data.calibre

import app.akaread.util.storage.DiskUtil
import java.io.File
import java.util.Locale

data class ConfinedCalibreTarget(
    val seriesDirName: String,
    val fileName: String,
    val relativePath: String,
    val targetFile: File,
)

object CalibrePathSanitizer {
    val ALLOWED_EXTENSIONS: Set<String> = CalibreWireCodec.ACCEPTED_EXTENSIONS.toSet()

    fun resolveTarget(
        localSourceRoot: File,
        rawLpath: String,
        seriesMetadata: String? = null,
        titleMetadata: String? = null,
    ): ConfinedCalibreTarget? {
        if (rawLpath.isBlank() || '\u0000' in rawLpath) return null
        val unified = rawLpath.replace('\\', '/')
        if (unified.startsWith("/")) return null
        if (unified.length >= 2 && unified[0].isLetter() && unified[1] == ':') return null

        val segments = unified.split('/')
        if (segments.any { it == ".." || it == "." || it.startsWith('.') }) return null
        val cleanSegments = segments.filter { it.isNotEmpty() }
        if (cleanSegments.isEmpty()) return null

        val rawFileName = cleanSegments.last()
        val dotIndex = rawFileName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex == rawFileName.lastIndex) return null
        val ext = rawFileName.substring(dotIndex + 1).lowercase(Locale.ROOT)
        if (ext !in ALLOWED_EXTENSIONS) return null

        val rawStem = rawFileName.substring(0, dotIndex)
        val rawSeries =
            seriesMetadata?.trim()?.takeIf { it.isNotEmpty() }
                ?: cleanSegments.dropLast(1).lastOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                ?: titleMetadata?.trim()?.takeIf { it.isNotEmpty() }
                ?: rawStem

        val safeSeries = sanitizeSegment(rawSeries) ?: return null
        val safeStem = sanitizeSegment(rawStem) ?: return null
        val safeFileName = "$safeStem.$ext"
        val relativePath = "$safeSeries/$safeFileName"

        val rootCanonical = runCatching { localSourceRoot.canonicalFile }.getOrNull() ?: return null
        val candidate = runCatching { File(rootCanonical, relativePath).canonicalFile }.getOrNull() ?: return null
        val rootPrefix =
            if (rootCanonical.path.endsWith(File.separator)) {
                rootCanonical.path
            } else {
                rootCanonical.path + File.separator
            }
        if (!candidate.path.startsWith(rootPrefix)) return null

        return ConfinedCalibreTarget(
            seriesDirName = safeSeries,
            fileName = safeFileName,
            relativePath = relativePath,
            targetFile = candidate,
        )
    }

    private fun sanitizeSegment(raw: String): String? {
        if ('\u0000' in raw) return null
        val stripped = raw.replace('/', ' ').replace('\\', ' ').trim()
        if (stripped.isEmpty() || stripped == "." || stripped == "..") return null
        val sanitized = DiskUtil.buildValidFilename(stripped).trim().trimStart('.')
        return sanitized.takeIf { it.isNotEmpty() && it != "." && it != ".." }
    }
}
