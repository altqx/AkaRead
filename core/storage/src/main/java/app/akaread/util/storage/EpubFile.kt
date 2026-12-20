package app.akaread.util.storage

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Wrapper over [ZipFile] to load files in epub format.
 */
class EpubFile(
    file: File,
) : Closeable {
    private val zip = ZipFile(file)
    private val pathSeparator = getPathSeparator()

    override fun close() {
        zip.close()
    }

    fun getInputStream(entry: ZipEntry): InputStream = zip.getInputStream(entry)

    fun getEntry(name: String): ZipEntry? = zip.getEntry(name)

    fun fillMangaMetadata(manga: SManga) {
        val ref = getPackageHref()
        val doc = getPackageDocument(ref)

        val creator = doc.getElementsByTag("dc:creator").first()
        val description = doc.getElementsByTag("dc:description").first()

        manga.author = creator?.text()
        manga.description = description?.text()
    }

    fun fillChapterMetadata(chapter: SChapter) {
        val ref = getPackageHref()
        val doc = getPackageDocument(ref)

        val title = doc.getElementsByTag("dc:title").first()
        val publisher = doc.getElementsByTag("dc:publisher").first()
        val creator = doc.getElementsByTag("dc:creator").first()
        var date = doc.getElementsByTag("dc:date").first()
        if (date == null) {
            date = doc.select("meta[property=dcterms:modified]").first()
        }

        if (title != null) {
            chapter.name = title.text()
        }

        if (publisher != null) {
            chapter.scanlator = publisher.text()
        } else if (creator != null) {
            chapter.scanlator = creator.text()
        }

        if (date != null) {
            val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.getDefault())
            try {
                val parsedDate = dateFormat.parse(date.text())
                if (parsedDate != null) {
                    chapter.date_upload = parsedDate.time
                }
            } catch (_: ParseException) {
            }
        }
    }

    fun getImagesFromPages(): List<String> {
        val ref = getPackageHref()
        val doc = getPackageDocument(ref)
        val pages = getPagesFromDocument(doc)
        return getImagesFromPages(pages, ref)
    }

    private fun getPackageHref(): String {
        val meta = zip.getEntry(resolveZipPath("META-INF", "container.xml"))
        if (meta != null) {
            val metaDoc = zip.getInputStream(meta).use { Jsoup.parse(it, null, "") }
            val path = metaDoc.getElementsByTag("rootfile").first()?.attr("full-path")
            if (!path.isNullOrBlank()) {
                return resolveZipPath("", path)
            }
        }
        return resolveZipPath("OEBPS", "content.opf")
    }

    private fun getPackageDocument(ref: String): Document {
        val entry =
            zip.getEntry(ref)
                ?: throw IOException("EPUB package document not found: $ref")
        return zip.getInputStream(entry).use { Jsoup.parse(it, null, "") }
    }

    private fun getPagesFromDocument(document: Document): List<String> {
        val pages =
            document
                .select("manifest > item")
                .filter { node -> "application/xhtml+xml" == node.attr("media-type") }
                .associateBy { it.attr("id") }

        val spine = document.select("spine > itemref").map { it.attr("idref") }
        return spine.mapNotNull { pages[it] }.map { it.attr("href") }
    }

    private fun getImagesFromPages(
        pages: List<String>,
        packageHref: String,
    ): List<String> {
        val result = mutableListOf<String>()
        val basePath = getParentDirectory(packageHref)
        pages.forEach { page ->
            val entryPath = resolveZipPath(basePath, page)
            val entry = zip.getEntry(entryPath) ?: return@forEach
            val document = zip.getInputStream(entry).use { Jsoup.parse(it, null, "") }
            val imageBasePath = getParentDirectory(entryPath)

            document.allElements.forEach { element ->
                val rawHref =
                    when (element.tagName()) {
                        "img" -> element.attr("src")
                        "image" -> element.attr("xlink:href").ifBlank { element.attr("href") }
                        else -> null
                    }?.trim()
                if (rawHref.isNullOrBlank() || isExternalOrDataUri(rawHref)) return@forEach
                val resolved = resolveZipPath(imageBasePath, rawHref)
                if (resolved.isNotEmpty() && zip.getEntry(resolved) != null) {
                    result.add(resolved)
                }
            }
        }

        return result
    }

    private fun getPathSeparator(): String {
        val meta = zip.getEntry("META-INF\\container.xml")
        return if (meta != null) {
            "\\"
        } else {
            "/"
        }
    }

    private fun resolveZipPath(
        basePath: String,
        relativePath: String,
    ): String =
        resolveZipPath(
            basePath = basePath,
            relativePath = relativePath,
            pathSeparator = pathSeparator,
            entryExists = { zip.getEntry(it) != null },
        )

    private fun getParentDirectory(path: String): String {
        val separatorIndex = path.lastIndexOf(pathSeparator)
        return if (separatorIndex >= 0) {
            path.substring(0, separatorIndex)
        } else {
            ""
        }
    }

    companion object {
        internal fun isExternalOrDataUri(href: String): Boolean {
            val lower = href.trim().lowercase(Locale.ROOT)
            return lower.startsWith("http://") ||
                lower.startsWith("https://") ||
                lower.startsWith("data:")
        }

        internal fun resolveZipPath(
            basePath: String,
            relativePath: String,
            pathSeparator: String = "/",
            entryExists: ((String) -> Boolean)? = null,
        ): String {
            val cleanedRelative = relativePath.substringBefore('#').substringBefore('?')
            val normalized = normalizeZipPath(basePath, cleanedRelative, pathSeparator)
            if (entryExists == null || entryExists(normalized)) {
                return normalized
            }
            val decodedRelative = decodePercentEncoded(cleanedRelative)
            if (decodedRelative != cleanedRelative) {
                val decodedNormalized = normalizeZipPath(basePath, decodedRelative, pathSeparator)
                if (entryExists(decodedNormalized)) {
                    return decodedNormalized
                }
            }
            val decodedFull = decodePercentEncoded(normalized)
            if (decodedFull != normalized && entryExists(decodedFull)) {
                return decodedFull
            }
            return normalized
        }

        private fun normalizeZipPath(
            basePath: String,
            relativePath: String,
            pathSeparator: String,
        ): String {
            val relUnified = relativePath.replace('\\', '/')
            val baseUnified = basePath.replace('\\', '/')
            val combined =
                if (relUnified.startsWith('/')) {
                    relUnified
                } else if (baseUnified.isEmpty()) {
                    relUnified
                } else {
                    "$baseUnified/$relUnified"
                }

            val segments = ArrayList<String>()
            for (segment in combined.split('/')) {
                when (segment) {
                    "", "." -> continue
                    ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                    else -> segments.add(segment)
                }
            }
            return segments.joinToString(pathSeparator)
        }

        internal fun decodePercentEncoded(input: String): String {
            if ('%' !in input) return input
            val bytes = ByteArrayOutputStream(input.length)
            var i = 0
            while (i < input.length) {
                val ch = input[i]
                if (ch == '%' && i + 2 < input.length) {
                    val hi = Character.digit(input[i + 1], 16)
                    val lo = Character.digit(input[i + 2], 16)
                    if (hi >= 0 && lo >= 0) {
                        bytes.write((hi shl 4) or lo)
                        i += 3
                        continue
                    }
                }
                if (Character.isHighSurrogate(ch) && i + 1 < input.length && Character.isLowSurrogate(input[i + 1])) {
                    bytes.write(String(charArrayOf(ch, input[i + 1])).toByteArray(Charsets.UTF_8))
                    i += 2
                } else {
                    bytes.write(ch.toString().toByteArray(Charsets.UTF_8))
                    i++
                }
            }
            return bytes.toString(Charsets.UTF_8.name())
        }
    }
}
