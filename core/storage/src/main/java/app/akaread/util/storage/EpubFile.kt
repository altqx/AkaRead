package app.akaread.util.storage

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.Closeable
import java.io.File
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
            if (path != null) {
                return path
            }
        }
        return resolveZipPath("OEBPS", "content.opf")
    }

    private fun getPackageDocument(ref: String): Document {
        val entry = zip.getEntry(ref)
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
            val entry = zip.getEntry(entryPath)
            val document = zip.getInputStream(entry).use { Jsoup.parse(it, null, "") }
            val imageBasePath = getParentDirectory(entryPath)

            document.allElements.forEach {
                if (it.tagName() == "img") {
                    result.add(resolveZipPath(imageBasePath, it.attr("src")))
                } else if (it.tagName() == "image") {
                    result.add(resolveZipPath(imageBasePath, it.attr("xlink:href")))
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
    ): String {
        if (relativePath.startsWith(pathSeparator)) {
            return relativePath
        }

        var fixedBasePath = basePath.replace(pathSeparator, File.separator)
        if (!fixedBasePath.startsWith(File.separator)) {
            fixedBasePath = "${File.separator}$fixedBasePath"
        }

        val fixedRelativePath = relativePath.replace(pathSeparator, File.separator)
        val resolvedPath = File(fixedBasePath, fixedRelativePath).canonicalPath
        return resolvedPath.replace(File.separator, pathSeparator).substring(1)
    }

    private fun getParentDirectory(path: String): String {
        val separatorIndex = path.lastIndexOf(pathSeparator)
        return if (separatorIndex >= 0) {
            path.substring(0, separatorIndex)
        } else {
            ""
        }
    }
}
