package app.akaread.source.selfhosted

import app.akaread.data.metadata.COMIC_INFO_FILE
import app.akaread.data.metadata.ComicInfo
import app.akaread.data.metadata.copyFromComicInfo
import app.akaread.data.readinglist.MetronInfoParser
import app.akaread.di.AppGraph
import app.akaread.source.LocalSource
import app.akaread.util.lang.compareToCaseInsensitiveNaturalOrder
import app.akaread.util.storage.EpubFile
import app.akaread.util.storage.archive.ArchiveFormat
import app.akaread.util.storage.archive.archiveReader
import app.akaread.util.system.ImageUtil
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Headers
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class WebDavBuiltInSource(
    config: SelfHostedServerConfig,
    customClient: OkHttpClient? = null,
    private val customProvider: WebDavRemoteLibraryProvider? = null,
    json: Json = DEFAULT_JSON,
) : BaseSelfHostedHttpSource(config, customClient, json) {
    private val hasCustomClient: Boolean = customClient != null

    private val provider: WebDavRemoteLibraryProvider by lazy {
        customProvider
            ?: if (!hasCustomClient) {
                runCatching { AppGraph.get().webDavRemoteLibraryProvider }.getOrNull()
            } else {
                null
            }
            ?: WebDavRemoteLibraryProvider(
                client = client,
                archiveCache = WebDavArchiveLruCache(defaultCacheDir(config.id)),
            )
    }

    override suspend fun getPopularManga(page: Int): MangasPage {
        if (page > 1) return MangasPage(emptyList(), hasNextPage = false)
        return withContext(Dispatchers.IO) {
            val resources = collectBrowseResources()
            val mangas =
                parseSeriesFromResources(resources, config)
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            MangasPage(mangas, hasNextPage = false)
        }
    }

    override suspend fun getLatestUpdates(page: Int): MangasPage {
        if (page > 1) return MangasPage(emptyList(), hasNextPage = false)
        return withContext(Dispatchers.IO) {
            val resources = collectBrowseResources()
            val mangas = parseSeriesFromResources(resources, config, sortByLatest = true)
            MangasPage(mangas, hasNextPage = false)
        }
    }

    override suspend fun getSearchManga(
        page: Int,
        query: String,
        filters: FilterList,
    ): MangasPage {
        if (page > 1) return MangasPage(emptyList(), hasNextPage = false)
        return withContext(Dispatchers.IO) {
            val resources = collectBrowseResources()
            val trimmed = query.trim()
            val mangas =
                parseSeriesFromResources(resources, config)
                    .filter { manga ->
                        trimmed.isEmpty() ||
                            manga.title.contains(trimmed, ignoreCase = true) ||
                            manga.url.contains(trimmed, ignoreCase = true) ||
                            manga.author?.contains(trimmed, ignoreCase = true) == true
                    }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            MangasPage(mangas, hasNextPage = false)
        }
    }

    private suspend fun collectBrowseResources(): List<WebDavResource> {
        val collected = mutableListOf<WebDavResource>()
        val visited = hashSetOf<String>()
        scanBrowseDirectory(
            dirPath = "",
            depth = 0,
            visited = visited,
            collected = collected,
        )
        return collected
    }

    private suspend fun scanBrowseDirectory(
        dirPath: String,
        depth: Int,
        visited: MutableSet<String>,
        collected: MutableList<WebDavResource>,
    ) {
        currentCoroutineContext().ensureActive()
        val normalizedKey = dirPath.lowercase(Locale.ROOT)
        if (!visited.add(normalizedKey)) return

        val resources =
            if (depth == 0) {
                provider.listDirectory(config, relativePath = "", depth = "1")
            } else {
                try {
                    provider.listDirectory(config, relativePath = encodePathSegments(dirPath), depth = "1")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return
                }
            }

        val childDirs = mutableListOf<String>()
        var hasDirectChapterFile = false

        for (resource in resources) {
            collected += resource
            val relPath = extractRelativePath(resource.href, config) ?: continue
            if (relPath.isEmpty() || relPath.equals(dirPath, ignoreCase = true) || isIgnoredPath(relPath)) continue

            if (resource.isCollection) {
                if (depth < MAX_SUBDIR_DEPTH) {
                    childDirs += relPath
                }
            } else {
                val parsed = MasterFolderHierarchyParser.parseRelativePath(relPath)
                if (parsed != null && isSupportedChapterFile(parsed.relativePath)) {
                    hasDirectChapterFile = true
                }
            }
        }

        if (depth > 0 && hasDirectChapterFile) {
            return
        }

        for (childDir in childDirs) {
            scanBrowseDirectory(
                dirPath = childDir,
                depth = depth + 1,
                visited = visited,
                collected = collected,
            )
        }
    }

    override suspend fun getMangaDetails(manga: SManga): SManga =
        withContext(Dispatchers.IO) {
            val updated = manga.copy().apply { initialized = true }
            val dirPath = manga.url.trim('/')
            val resources =
                try {
                    provider.listDirectory(config, relativePath = encodePathSegments(dirPath), depth = "1")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return@withContext updated
                }

            var coverRelPath: String? = null
            var comicInfoRelPath: String? = null
            var metronInfoRelPath: String? = null

            for (resource in resources) {
                if (resource.isCollection) continue
                val relPath = extractRelativePath(resource.href, config) ?: continue
                if (relPath == dirPath || isIgnoredPath(relPath)) continue
                val fileName = relPath.substringAfterLast('/')
                when {
                    fileName.equals(COMIC_INFO_FILE, ignoreCase = true) && resource.contentLength <= MAX_METADATA_BYTES ->
                        comicInfoRelPath = relPath
                    fileName.equals(MetronInfoParser.METRON_INFO_FILE, ignoreCase = true) && resource.contentLength <= MAX_METADATA_BYTES ->
                        metronInfoRelPath = relPath
                    coverRelPath == null && isCoverFileName(fileName) ->
                        coverRelPath = relPath
                }
            }

            if (coverRelPath != null) {
                updated.thumbnail_url = buildResourceUrl(config, coverRelPath)
            }

            val comicInfo =
                comicInfoRelPath
                    ?.let { fetchSmallFile(it) }
                    ?.let { bytes -> runCatching { ComicInfo.parse(bytes.inputStream()) }.getOrNull() }
            if (comicInfo != null) {
                updated.copyFromComicInfo(comicInfo)
            }

            val metronBytes = metronInfoRelPath?.let { fetchSmallFile(it) }
            if (metronBytes != null) {
                LocalSource.applyMetronInfoBytes(updated, metronBytes, overwriteExisting = comicInfo == null)
            }

            updated
        }

    override suspend fun getChapterList(manga: SManga): List<SChapter> =
        withContext(Dispatchers.IO) {
            val rootDir = manga.url.trim('/')
            val chapters = mutableListOf<SChapter>()
            val visited = hashSetOf<String>()

            fun scanDirectory(
                dirPath: String,
                depth: Int,
                dirTimestamp: Long,
            ) {
                val normalizedKey = dirPath.lowercase(Locale.ROOT)
                if (!visited.add(normalizedKey)) return

                val resources = provider.listDirectory(config, relativePath = encodePathSegments(dirPath), depth = "1")
                val childDirs = mutableListOf<Pair<String, Long>>()
                var hasArchiveInDir = false
                var hasLooseImagesInDir = false

                for (resource in resources) {
                    val relPath = extractRelativePath(resource.href, config) ?: continue
                    if (relPath.equals(dirPath, ignoreCase = true) || isIgnoredPath(relPath)) continue
                    val timestamp = parseWebDavTimestamp(resource.lastModified)

                    if (resource.isCollection) {
                        if (depth < MAX_SUBDIR_DEPTH) {
                            childDirs += relPath to timestamp
                        }
                        continue
                    }

                    val parsedEntry = MasterFolderHierarchyParser.parseRelativePath(relPath)
                    if (parsedEntry != null && isSupportedChapterFile(parsedEntry.relativePath)) {
                        hasArchiveInDir = true
                        chapters += entryToChapter(parsedEntry, timestamp)
                    } else if (parsedEntry == null) {
                        val fileName = relPath.substringAfterLast('/')
                        if (isImageFileName(fileName) && !isCoverFileName(fileName)) {
                            hasLooseImagesInDir = true
                        }
                    }
                }

                if (hasLooseImagesInDir && !hasArchiveInDir && childDirs.isEmpty()) {
                    val chapterName =
                        if (dirPath == rootDir) {
                            manga.title.ifBlank { dirPath.substringAfterLast('/') }
                        } else {
                            dirPath.removePrefix("$rootDir/").ifBlank { dirPath.substringAfterLast('/') }
                        }
                    chapters +=
                        SChapter.create().apply {
                            url = "${dirPath.trimEnd('/')}/"
                            name = chapterName
                            chapter_number = extractNumberFromName(chapterName) ?: if (dirPath == rootDir) 1f else -1f
                            date_upload = dirTimestamp
                        }
                }

                for ((childPath, childTimestamp) in childDirs) {
                    scanDirectory(childPath, depth + 1, childTimestamp)
                }
            }

            scanDirectory(rootDir, depth = 0, dirTimestamp = 0L)
            sortChapters(chapters)
        }

    override suspend fun getPageList(chapter: SChapter): List<Page> =
        withContext(Dispatchers.IO) {
            if (isDirectoryChapter(chapter.url)) {
                val dirPath = chapter.url.trim('/')
                val resources = provider.listDirectory(config, relativePath = encodePathSegments(dirPath), depth = "1")
                val imagePaths =
                    resources
                        .asSequence()
                        .filterNot { it.isCollection }
                        .mapNotNull { extractRelativePath(it.href, config) }
                        .filter { it != dirPath && !isIgnoredPath(it) && isImageFileName(it.substringAfterLast('/')) }
                        .sortedWith { a, b -> a.compareToCaseInsensitiveNaturalOrder(b) }
                        .toList()

                return@withContext imagePaths.mapIndexed { index, relPath ->
                    Page(
                        index = index,
                        url = chapter.url,
                        imageUrl = buildResourceUrl(config, relPath),
                    )
                }
            }

            if (ArchiveFormat.isEpubExtension(ArchiveFormat.extensionOf(chapter.url))) {
                val archiveFile = provider.getOrFetchArchive(config, encodePathSegments(chapter.url))
                return@withContext EpubFile(archiveFile).use { epub ->
                    epub
                        .getImagesFromPages()
                        .filterNot { ArchiveFormat.isHiddenEntry(it) }
                        .mapIndexed { index, entryName ->
                            Page(
                                index = index,
                                url = chapter.url,
                                imageUrl = buildArchivePageUrl(config, chapter.url, entryName),
                            )
                        }
                }
            }

            if (!ArchiveFormat.isSupportedArchiveFile(chapter.url)) {
                throw IOException("Unsupported WebDAV chapter archive format: ${chapter.url}")
            }
            val archiveFile = provider.getOrFetchArchive(config, encodePathSegments(chapter.url))
            archiveFile.archiveReader().use { reader ->
                val imageEntryNames =
                    reader.useEntries { entries ->
                        entries
                            .filter { entry ->
                                entry.isFile &&
                                    !ArchiveFormat.isHiddenEntry(entry.name) &&
                                    (
                                        isImageFileName(entry.name) ||
                                            ImageUtil.isImage(entry.name) {
                                                reader.getInputStream(entry.name)
                                                    ?: throw IOException("Archive entry not found: ${entry.name}")
                                            }
                                    )
                            }.map { it.name }
                            .sortedWith { a, b -> a.compareToCaseInsensitiveNaturalOrder(b) }
                            .toList()
                    }

                imageEntryNames.mapIndexed { index, entryName ->
                    Page(
                        index = index,
                        url = chapter.url,
                        imageUrl = buildArchivePageUrl(config, chapter.url, entryName),
                    )
                }
            }
        }

    override suspend fun getImage(page: Page): Response {
        val imageUrl = page.imageUrl ?: throw IOException("Missing imageUrl for WebDAV page ${page.index}")
        val entryName = extractArchiveEntryName(imageUrl) ?: return super.getImage(page)

        return withContext(Dispatchers.IO) {
            val archiveRelPath =
                page.url.trim().takeIf { it.isNotEmpty() }
                    ?: extractRelativePath(imageUrl.substringBefore('#'), config)
                    ?: throw IOException("Missing WebDAV archive path for page ${page.index}")
            val archiveFile = provider.getOrFetchArchive(config, encodePathSegments(archiveRelPath))
            val bytes =
                if (ArchiveFormat.isEpubExtension(ArchiveFormat.extensionOf(archiveRelPath))) {
                    EpubFile(archiveFile).use { epub ->
                        epub.getEntry(entryName)?.let { entry ->
                            epub.getInputStream(entry).use { it.readBytes() }
                        }
                    }
                } else {
                    archiveFile.archiveReader().use { reader ->
                        reader.getInputStream(entryName)?.use { it.readBytes() }
                    }
                } ?: throw IOException("Archive entry not found: $entryName")

            Response
                .Builder()
                .request(imageRequest(page))
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(bytes.toResponseBody(mediaTypeForExtension(ArchiveFormat.extensionOf(entryName))))
                .build()
        }
    }

    override fun popularMangaRequest(page: Int): Request = buildPropfindRequest(config, "", headers)

    override fun popularMangaParse(response: Response): MangasPage =
        MangasPage(parseSeriesFromPropfind(response.body.string(), config), hasNextPage = false)

    override fun latestUpdatesRequest(page: Int): Request = buildPropfindRequest(config, "", headers)

    override fun latestUpdatesParse(response: Response): MangasPage =
        MangasPage(parseSeriesFromPropfind(response.body.string(), config, sortByLatest = true), hasNextPage = false)

    override fun searchMangaRequest(
        page: Int,
        query: String,
        filters: FilterList,
    ): Request = buildPropfindRequest(config, "", headers)

    override fun searchMangaParse(response: Response): MangasPage =
        MangasPage(parseSeriesFromPropfind(response.body.string(), config), hasNextPage = false)

    override fun mangaDetailsRequest(manga: SManga): Request = buildPropfindRequest(config, manga.url, headers)

    override fun mangaDetailsParse(response: Response): SManga =
        parseSeriesFromPropfind(response.body.string(), config).firstOrNull() ?: SManga.create()

    override fun chapterListRequest(manga: SManga): Request = buildPropfindRequest(config, manga.url, headers)

    override fun chapterListParse(response: Response): List<SChapter> =
        parseChaptersFromPropfind(response.body.string(), config)

    override fun pageListRequest(chapter: SChapter): Request {
        val target = buildResourceUrl(config, chapter.url)
        return GET(target, headersForUrl(target))
    }

    override fun pageListParse(response: Response): List<Page> = emptyList()

    override fun imageRequest(page: Page): Request {
        val target = page.imageUrl!!
        return GET(target, headersForUrl(target))
    }

    override fun imageUrlParse(response: Response): String = ""

    override fun getMangaUrl(manga: SManga): String = buildResourceUrl(config, manga.url)

    override fun getChapterUrl(chapter: SChapter): String = buildResourceUrl(config, chapter.url)

    private fun fetchSmallFile(relativePath: String): ByteArray? {
        val url = buildResourceUrl(config, relativePath)
        val request = GET(url, headersForUrl(url))
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val bytes = response.body.bytes()
                bytes.takeIf { it.size <= MAX_METADATA_BYTES }
            }
        }.getOrNull()
    }

    companion object {
        private const val MAX_SUBDIR_DEPTH = 3
        private const val MAX_METADATA_BYTES = 1024 * 1024
        private const val ARCHIVE_ENTRY_FRAGMENT = "entry"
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

        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "avif", "heif", "heic", "jxl")
        private val IGNORED_SEGMENTS = setOf(".ds_store", "@eadir", "thumbs.db", "__macosx")
        private val NUMBER_REGEX = Regex("""(\d+(?:\.\d+)?)""")

        private val DEFAULT_JSON =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        fun parseSeriesFromPropfind(
            xml: String,
            config: SelfHostedServerConfig,
            sortByLatest: Boolean = false,
        ): List<SManga> =
            parseSeriesFromResources(
                resources = WebDavRemoteLibraryProvider.parsePropfindResponse(xml),
                config = config,
                sortByLatest = sortByLatest,
            )

        fun parseSeriesFromResources(
            resources: List<WebDavResource>,
            config: SelfHostedServerConfig,
            sortByLatest: Boolean = false,
        ): List<SManga> {
            val seriesByPath = linkedMapOf<String, Pair<SManga, Long>>()
            val coversByDir = mutableMapOf<String, String>()
            val looseImageDirs = linkedMapOf<String, Long>()

            for (resource in resources) {
                val relPath = extractRelativePath(resource.href, config) ?: continue
                if (relPath.isEmpty() || isIgnoredPath(relPath)) continue
                val timestamp = parseWebDavTimestamp(resource.lastModified)

                if (!resource.isCollection) {
                    val fileName = relPath.substringAfterLast('/')
                    val parentDir = relPath.substringBeforeLast('/', "")
                    if (parentDir.isNotEmpty() && isCoverFileName(fileName)) {
                        coversByDir.putIfAbsent(parentDir, relPath)
                        continue
                    }

                    val entry = MasterFolderHierarchyParser.parseRelativePath(relPath)
                    if (entry != null && isSupportedChapterFile(entry.relativePath)) {
                        val seriesPath =
                            if (entry.publisher != null) {
                                "${entry.publisher}/${entry.series}"
                            } else {
                                entry.series
                            }
                        val existing = seriesByPath[seriesPath]
                        if (existing == null) {
                            val manga =
                                SManga.create().apply {
                                    url = seriesPath
                                    title = entry.series
                                    author = entry.publisher
                                }
                            seriesByPath[seriesPath] = manga to timestamp
                        } else if (timestamp > existing.second) {
                            seriesByPath[seriesPath] = existing.first to timestamp
                        }
                    } else if (parentDir.isNotEmpty() && isImageFileName(fileName)) {
                        val prevTs = looseImageDirs[parentDir]
                        if (prevTs == null || timestamp > prevTs) {
                            looseImageDirs[parentDir] = timestamp
                        }
                    }
                }
            }

            for ((dirPath, timestamp) in looseImageDirs) {
                if (seriesByPath.containsKey(dirPath)) continue
                if (seriesByPath.keys.any { dirPath.startsWith("$it/") }) continue
                val segments = dirPath.split('/')
                val seriesPath =
                    if (segments.size >= 3) {
                        segments.take(2).joinToString("/")
                    } else {
                        dirPath
                    }
                val existing = seriesByPath[seriesPath]
                if (existing == null) {
                    val seriesSegments = seriesPath.split('/')
                    val displayTitle = seriesSegments.last()
                    val publisher = if (seriesSegments.size >= 2) seriesSegments.first() else null
                    seriesByPath[seriesPath] =
                        SManga.create().apply {
                            url = seriesPath
                            title = displayTitle
                            author = publisher
                        } to timestamp
                } else if (timestamp > existing.second) {
                    seriesByPath[seriesPath] = existing.first to timestamp
                }
            }

            if (seriesByPath.isEmpty()) {
                val collectionPaths =
                    resources
                        .asSequence()
                        .filter { it.isCollection }
                        .mapNotNull { extractRelativePath(it.href, config) }
                        .filter { it.isNotEmpty() && !isIgnoredPath(it) }
                        .toSet()
                for (resource in resources) {
                    if (!resource.isCollection) continue
                    val relPath = extractRelativePath(resource.href, config) ?: continue
                    if (relPath.isEmpty() || isIgnoredPath(relPath)) continue
                    if (collectionPaths.any { it.startsWith("$relPath/") }) continue
                    val timestamp = parseWebDavTimestamp(resource.lastModified)
                    val segments = relPath.split('/')
                    val displayTitle = resource.displayName.trim().ifEmpty { segments.last() }
                    val publisher = if (segments.size >= 2) segments.first() else null
                    seriesByPath.putIfAbsent(
                        relPath,
                        SManga.create().apply {
                            url = relPath
                            title = displayTitle
                            author = publisher
                        } to timestamp,
                    )
                }
            }

            for ((seriesPath, pair) in seriesByPath) {
                val coverRelPath = coversByDir[seriesPath]
                if (coverRelPath != null) {
                    pair.first.thumbnail_url = buildResourceUrl(config, coverRelPath)
                }
            }

            val ordered =
                if (sortByLatest) {
                    seriesByPath.values.sortedWith(
                        compareByDescending<Pair<SManga, Long>> { it.second }
                            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.first.title },
                    )
                } else {
                    seriesByPath.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.first.title })
                }
            return ordered.map { it.first }
        }

        fun parseChaptersFromPropfind(
            xml: String,
            config: SelfHostedServerConfig,
        ): List<SChapter> {
            val resources = WebDavRemoteLibraryProvider.parsePropfindResponse(xml)
            val chapters =
                resources.mapNotNull { resource ->
                    if (resource.isCollection) return@mapNotNull null
                    val relPath = extractRelativePath(resource.href, config) ?: return@mapNotNull null
                    if (relPath.isEmpty() || isIgnoredPath(relPath)) return@mapNotNull null
                    val entry = MasterFolderHierarchyParser.parseRelativePath(relPath) ?: return@mapNotNull null
                    if (!isSupportedChapterFile(entry.relativePath)) return@mapNotNull null
                    entryToChapter(entry, parseWebDavTimestamp(resource.lastModified))
                }
            return sortChapters(chapters)
        }

        internal fun extractRelativePath(
            href: String,
            config: SelfHostedServerConfig,
        ): String? {
            val rawHrefPath =
                if (href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true)) {
                    runCatching { URI(href).rawPath }.getOrNull().orEmpty()
                } else {
                    href.substringBefore('?').substringBefore('#')
                }
            val decodedHref = decodePath(rawHrefPath)
            val rawBasePath =
                runCatching { URI(config.normalizedBaseUrl()).rawPath }.getOrNull().orEmpty()
            val decodedBase = decodePath(rawBasePath).trimEnd('/')

            val stripped =
                when {
                    decodedBase.isEmpty() -> decodedHref
                    decodedHref.equals(decodedBase, ignoreCase = false) -> ""
                    decodedHref.startsWith("$decodedBase/") -> decodedHref.substring(decodedBase.length)
                    else -> decodedHref
                }

            val segments = stripped.trim('/').split('/').filter { it.isNotEmpty() }
            if (segments.any { it == "." || it == ".." || '\u0000' in it }) {
                return null
            }
            return segments.joinToString("/")
        }

        internal fun encodePathSegments(relativePath: String): String =
            relativePath
                .trim('/')
                .split('/')
                .filter { it.isNotEmpty() }
                .joinToString("/") { segment ->
                    URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
                }

        internal fun buildResourceUrl(
            config: SelfHostedServerConfig,
            relativePath: String,
        ): String {
            val base = config.normalizedBaseUrl()
            val encoded = encodePathSegments(relativePath)
            return if (encoded.isEmpty()) "$base/" else config.remapUrl("$base/$encoded")
        }

        internal fun buildArchivePageUrl(
            config: SelfHostedServerConfig,
            archiveRelativePath: String,
            entryName: String,
        ): String {
            val encodedEntry = URLEncoder.encode(entryName, "UTF-8").replace("+", "%20")
            return "${buildResourceUrl(config, archiveRelativePath)}#$ARCHIVE_ENTRY_FRAGMENT=$encodedEntry"
        }

        internal fun extractArchiveEntryName(imageUrl: String): String? {
            val marker = "#$ARCHIVE_ENTRY_FRAGMENT="
            val idx = imageUrl.indexOf(marker)
            if (idx < 0) return null
            val raw = imageUrl.substring(idx + marker.length)
            if (raw.isEmpty()) return null
            return decodePath(raw)
        }

        private fun buildPropfindRequest(
            config: SelfHostedServerConfig,
            relativePath: String,
            headers: Headers,
        ): Request {
            val url = buildResourceUrl(config, relativePath)
            val reqHeaders = headers.newBuilder().set("Depth", "1").build()
            return Request
                .Builder()
                .url(url)
                .headers(reqHeaders)
                .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE))
                .build()
        }

        private fun entryToChapter(
            entry: MasterFolderEntry,
            dateUpload: Long,
        ): SChapter {
            val stem = entry.fileName.substringBeforeLast('.')
            val chapterTitle =
                if (!entry.arc.isNullOrBlank()) {
                    "${entry.arc} - $stem"
                } else {
                    stem
                }
            return SChapter.create().apply {
                url = entry.relativePath
                name = chapterTitle
                chapter_number = entry.chapterNumber ?: entry.volumeNumber ?: -1f
                scanlator = entry.publisher
                date_upload = dateUpload
            }
        }

        private fun sortChapters(chapters: List<SChapter>): List<SChapter> =
            chapters.sortedWith { c1, c2 ->
                val byNum = c2.chapter_number.compareTo(c1.chapter_number)
                if (byNum != 0) byNum else c2.name.compareToCaseInsensitiveNaturalOrder(c1.name)
            }

        internal fun isSupportedChapterFile(pathOrFileName: String): Boolean {
            val ext = ArchiveFormat.extensionOf(pathOrFileName)
            return ArchiveFormat.isSupportedArchiveExtension(ext) || ArchiveFormat.isEpubExtension(ext)
        }

        private fun isDirectoryChapter(chapterUrl: String): Boolean = chapterUrl.endsWith("/")

        private fun isImageFileName(name: String): Boolean =
            ArchiveFormat.extensionOf(name) in IMAGE_EXTENSIONS

        private fun isCoverFileName(fileName: String): Boolean {
            if (!isImageFileName(fileName)) return false
            val stem = fileName.substringBeforeLast('.')
            return stem.equals("cover", ignoreCase = true) || stem.equals("folder", ignoreCase = true)
        }

        private fun isIgnoredPath(relativePath: String): Boolean =
            relativePath.split('/').any { segment ->
                segment.startsWith(".") || segment.lowercase(Locale.ROOT) in IGNORED_SEGMENTS
            }

        private fun extractNumberFromName(name: String): Float? =
            NUMBER_REGEX.find(name)?.groupValues?.getOrNull(1)?.toFloatOrNull()

        private fun parseWebDavTimestamp(raw: String?): Long {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return 0L
            return runCatching {
                ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            }.recoverCatching {
                Instant.parse(trimmed).toEpochMilli()
            }.getOrDefault(0L)
        }

        private fun mediaTypeForExtension(ext: String): MediaType =
            when (ext.lowercase(Locale.ROOT)) {
                "jpg", "jpeg" -> "image/jpeg".toMediaType()
                "png" -> "image/png".toMediaType()
                "webp" -> "image/webp".toMediaType()
                "gif" -> "image/gif".toMediaType()
                "avif" -> "image/avif".toMediaType()
                "heif", "heic" -> "image/heif".toMediaType()
                "jxl" -> "image/jxl".toMediaType()
                else -> "application/octet-stream".toMediaType()
            }

        private fun decodePath(path: String): String =
            runCatching { URLDecoder.decode(path, "UTF-8") }.getOrDefault(path)

        private fun defaultCacheDir(serverId: String): File {
            val safeName = serverId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            return File(System.getProperty("java.io.tmpdir", "."), "akaread_webdav_$safeName")
        }
    }
}
