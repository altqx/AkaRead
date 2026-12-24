package app.akaread.source.selfhosted

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

data class WebDavResource(
    val href: String,
    val displayName: String,
    val isCollection: Boolean,
    val contentLength: Long = 0L,
    val lastModified: String? = null,
    val etag: String? = null,
    val contentType: String? = null,
)

data class MasterFolderEntry(
    val publisher: String?,
    val series: String,
    val arc: String?,
    val fileName: String,
    val volumeNumber: Float?,
    val chapterNumber: Float?,
    val extension: String,
    val relativePath: String,
)

class WebDavArchiveLruCache(
    private val cacheDir: File,
    val maxBytes: Long = DEFAULT_MAX_BYTES,
) {
    private val lock = Any()
    private val entries = LinkedHashMap<String, Long>(16, 0.75f, true)
    private var totalBytes: Long = 0L

    init {
        cacheDir.mkdirs()
        rebuildIndex()
    }

    fun get(cacheKey: String): File? =
        synchronized(lock) {
            val hashed = hashKey(cacheKey)
            val file = File(cacheDir, hashed)
            if (!file.exists()) {
                val removed = entries.remove(hashed)
                if (removed != null) totalBytes -= removed
                return null
            }
            entries[hashed] = file.length()
            file.setLastModified(System.currentTimeMillis())
            file
        }

    fun put(
        cacheKey: String,
        bytes: ByteArray,
    ): File =
        synchronized(lock) {
            val hashed = hashKey(cacheKey)
            val target = File(cacheDir, hashed)
            val tmp = File(cacheDir, "$hashed.tmp")
            tmp.writeBytes(bytes)
            if (target.exists()) {
                totalBytes -= entries.remove(hashed) ?: target.length()
                target.delete()
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            val size = target.length()
            entries[hashed] = size
            totalBytes += size
            evictIfNeeded(protectedKey = hashed)
            target
        }

    fun currentBytes(): Long = synchronized(lock) { totalBytes }

    fun entryCount(): Int = synchronized(lock) { entries.size }

    private fun rebuildIndex() {
        val files =
            cacheDir
                .listFiles()
                .orEmpty()
                .filter { it.isFile && !it.name.endsWith(".tmp") }
                .sortedBy { it.lastModified() }
        entries.clear()
        totalBytes = 0L
        for (file in files) {
            val len = file.length()
            entries[file.name] = len
            totalBytes += len
        }
        evictIfNeeded(protectedKey = null)
    }

    private fun evictIfNeeded(protectedKey: String?) {
        val iterator = entries.entries.iterator()
        while (totalBytes > maxBytes && iterator.hasNext()) {
            val oldest = iterator.next()
            if (oldest.key == protectedKey) continue
            File(cacheDir, oldest.key).delete()
            totalBytes -= oldest.value
            iterator.remove()
        }
    }

    private fun hashKey(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) } + ".cbz"
    }

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 256L * 1024L * 1024L
    }
}

object MasterFolderHierarchyParser {
    private val SUPPORTED_EXTENSIONS = setOf("cbz", "cbr", "cb7", "zip", "pdf", "epub")
    private val IGNORED_SEGMENTS = setOf(".ds_store", "@eadir", "thumbs.db", "__macosx")
    private val VOLUME_REGEX = Regex("""(?i)\b(?:vol(?:ume)?\.?\s*|v)(\d+(?:\.\d+)?)""")
    private val CHAPTER_REGEX = Regex("""(?i)\b(?:ch(?:apter)?\.?\s*|c|#)(\d+(?:\.\d+)?)""")
    private val FALLBACK_NUMBER_REGEX = Regex("""(\d+(?:\.\d+)?)""")

    fun parseRelativePath(rawRelativePath: String): MasterFolderEntry? {
        val decoded = decodePath(rawRelativePath).trim('/')
        if (decoded.isEmpty()) return null
        val segments = decoded.split('/').filter { it.isNotBlank() }
        if (segments.size < 2) return null
        if (segments.any { it.lowercase(Locale.ROOT) in IGNORED_SEGMENTS || it.startsWith(".") }) {
            return null
        }

        val fileName = segments.last()
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext !in SUPPORTED_EXTENSIONS) return null
        val stem = fileName.substringBeforeLast('.')

        val (publisher, series, arc) =
            when (segments.size) {
                2 -> Triple(null, segments[0], null)
                3 -> Triple(segments[0], segments[1], null)
                else -> Triple(segments[0], segments[1], segments.subList(2, segments.size - 1).joinToString(" / "))
            }

        val volumeNumber = VOLUME_REGEX.find(stem)?.groupValues?.get(1)?.toFloatOrNull()
        val chapterNumber =
            CHAPTER_REGEX.find(stem)?.groupValues?.get(1)?.toFloatOrNull()
                ?: if (volumeNumber == null) FALLBACK_NUMBER_REGEX.find(stem)?.groupValues?.get(1)?.toFloatOrNull() else null

        return MasterFolderEntry(
            publisher = publisher,
            series = series,
            arc = arc,
            fileName = fileName,
            volumeNumber = volumeNumber,
            chapterNumber = chapterNumber,
            extension = ext,
            relativePath = segments.joinToString("/"),
        )
    }

    private fun decodePath(path: String): String =
        runCatching { URLDecoder.decode(path, "UTF-8") }.getOrDefault(path)
}

class WebDavRemoteLibraryProvider(
    private val client: OkHttpClient,
    private val archiveCache: WebDavArchiveLruCache,
) {
    fun listDirectory(
        config: SelfHostedServerConfig,
        relativePath: String = "",
        depth: String = "1",
    ): List<WebDavResource> {
        val url = buildResourceUrl(config, relativePath)
        val request =
            Request
                .Builder()
                .url(url)
                .headers(config.buildHeaders(mapOf("Depth" to depth)))
                .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE))
                .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("WebDAV PROPFIND failed with HTTP ${response.code}")
            }
            return parsePropfindResponse(response.body.string())
        }
    }

    fun fetchRange(
        config: SelfHostedServerConfig,
        relativePath: String,
        startByte: Long,
        endByteInclusive: Long,
    ): ByteArray {
        val url = buildResourceUrl(config, relativePath)
        val rangeHeader = "bytes=$startByte-$endByteInclusive"
        val request =
            Request
                .Builder()
                .url(url)
                .headers(config.buildHeaders(mapOf("Range" to rangeHeader)))
                .get()
                .build()
        client.newCall(request).execute().use { response ->
            if (response.code != 206 && !response.isSuccessful) {
                throw IOException("WebDAV Range GET failed with HTTP ${response.code}")
            }
            return response.body.bytes()
        }
    }

    fun getOrFetchArchive(
        config: SelfHostedServerConfig,
        relativePath: String,
    ): File {
        val url = buildResourceUrl(config, relativePath)
        val cacheKey = "${config.id}:$url"
        archiveCache.get(cacheKey)?.let { return it }

        val request =
            Request
                .Builder()
                .url(url)
                .headers(config.buildHeaders())
                .get()
                .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("WebDAV GET failed with HTTP ${response.code}")
            }
            val bytes = response.body.bytes()
            return archiveCache.put(cacheKey, bytes)
        }
    }

    private fun buildResourceUrl(
        config: SelfHostedServerConfig,
        relativePath: String,
    ): String {
        val base = config.normalizedBaseUrl()
        val clean = relativePath.trimStart('/')
        return if (clean.isEmpty()) "$base/" else config.remapUrl("$base/$clean")
    }

    companion object {
        private val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
        private const val PROPFIND_BODY =
            """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:">
  <d:prop>
    <d:displayname/>
    <d:resourcetype/>
    <d:getcontentlength/>
    <d:getlastmodified/>
    <d:getetag/>
    <d:getcontenttype/>
  </d:prop>
</d:propfind>"""

        fun parsePropfindResponse(xml: String): List<WebDavResource> {
            val factory =
                DocumentBuilderFactory.newInstance().apply {
                    isNamespaceAware = true
                    isExpandEntityReferences = false
                    runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                }
            val root =
                factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8))).documentElement

            return root.childElements("response").mapNotNull { responseElem ->
                val href = responseElem.firstChildText("href") ?: return@mapNotNull null
                val propstat = responseElem.firstChildElement("propstat")
                val prop = propstat?.firstChildElement("prop")
                val resourceType = prop?.firstChildElement("resourcetype")
                val isCollection = resourceType?.firstChildElement("collection") != null
                val decodedHref = runCatching { URLDecoder.decode(href, "UTF-8") }.getOrDefault(href)
                val fallbackName = decodedHref.trimEnd('/').substringAfterLast('/')
                val displayName = prop?.firstChildText("displayname")?.takeIf { it.isNotBlank() } ?: fallbackName
                val contentLength = prop?.firstChildText("getcontentlength")?.toLongOrNull() ?: 0L
                val lastModified = prop?.firstChildText("getlastmodified")
                val etag = prop?.firstChildText("getetag")?.trim('"')
                val contentType = prop?.firstChildText("getcontenttype")

                WebDavResource(
                    href = href,
                    displayName = displayName,
                    isCollection = isCollection,
                    contentLength = contentLength,
                    lastModified = lastModified,
                    etag = etag,
                    contentType = contentType,
                )
            }
        }

        private fun Element.firstChildElement(localTag: String): Element? =
            childElements(localTag).firstOrNull()

        private fun Element.childElements(localTag: String): List<Element> {
            val result = mutableListOf<Element>()
            val children = childNodes
            for (i in 0 until children.length) {
                val node = children.item(i)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                val elem = node as Element
                val name = elem.localName ?: elem.tagName.substringAfter(':')
                if (name.equals(localTag, ignoreCase = true)) result += elem
            }
            return result
        }

        private fun Element.firstChildText(localTag: String): String? =
            firstChildElement(localTag)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
    }
}
