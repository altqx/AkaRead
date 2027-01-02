package app.akaread.source.selfhosted

import app.akaread.data.metadata.COMIC_INFO_FILE
import app.akaread.data.metadata.ComicInfo
import app.akaread.data.preference.InMemoryPreferenceStore
import app.akaread.data.readinglist.MetronInfoParser
import app.akaread.source.LocalSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WebDavBuiltInSourceTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun selfHostedServerStoreCreatesWebDavBuiltInSourceAndFiltersDisabledServers() {
        val store = SelfHostedServerStore(InMemoryPreferenceStore())
        val client = OkHttpClient()

        val webDavConfig =
            SelfHostedServerConfig(
                id = "nas-webdav-1",
                type = SelfHostedServerType.WEBDAV,
                name = "NAS WebDAV",
                baseUrl = "https://nas.local/manga/",
                username = "reader",
                password = "secret",
            )
        val disabledWebDav =
            SelfHostedServerConfig(
                id = "nas-webdav-disabled",
                type = SelfHostedServerType.WEBDAV,
                name = "Disabled DAV",
                baseUrl = "https://disabled.local/manga",
                enabled = false,
            )
        val komgaConfig =
            SelfHostedServerConfig(
                id = "home-komga-1",
                type = SelfHostedServerType.KOMGA,
                name = "Home Komga",
                baseUrl = "https://komga.local",
                authToken = "tok-1",
            )

        val directSource = SelfHostedServerStore.createBuiltInSource(webDavConfig, client)
        assertTrue(directSource is WebDavBuiltInSource)
        assertEquals("NAS WebDAV", directSource!!.name)
        assertEquals("https://nas.local/manga", directSource.baseUrl)
        assertNotNull(directSource.headers["Authorization"])

        store.upsertServer(webDavConfig)
        store.upsertServer(disabledWebDav)
        store.upsertServer(komgaConfig)

        val enabledSources = store.getEnabledSources(client)
        assertEquals(2, enabledSources.size)
        assertEquals(1, enabledSources.count { it is WebDavBuiltInSource })
        assertEquals(1, enabledSources.count { it is KomgaBuiltInSource })
        assertEquals(2, enabledSources.map { it.id }.distinct().size)

        store.removeServer(webDavConfig.id)
        assertEquals(2, store.serversFlow.value.size)
        assertEquals(0, store.getEnabledSources(client).count { it is WebDavBuiltInSource })
    }

    @Test
    fun selfHostedQrParserAndStoreUpsertRoundtripSupportsWebDavAndUpdatesExistingId() {
        val store = SelfHostedServerStore(InMemoryPreferenceStore())
        val client = OkHttpClient()

        val uriParsed =
            SelfHostedQrParser.parse(
                "akaread://selfhosted?id=dav-qr-1&type=webdav&name=Home+NAS&url=https%3A%2F%2Fdav.example.com%2Fmanga&username=alice&password=pw1",
            )
        assertNotNull(uriParsed)
        assertEquals(SelfHostedServerType.WEBDAV, uriParsed!!.type)
        assertEquals("Home NAS", uriParsed.name)
        assertEquals("https://dav.example.com/manga", uriParsed.baseUrl)
        assertEquals("alice", uriParsed.username)

        store.upsertServer(uriParsed)
        assertEquals(1, store.getServers().size)
        assertTrue(store.getEnabledSources(client).single() is WebDavBuiltInSource)

        val jsonUpdated =
            SelfHostedQrParser.parse(
                """{"id":"dav-qr-1","type":"dav","name":"Home NAS Updated","url":"https://dav.example.com/comics/","token":"dav-tok","cfClientId":"cf-id","cfClientSecret":"cf-sec"}""",
            )
        assertNotNull(jsonUpdated)
        assertEquals(SelfHostedServerType.WEBDAV, jsonUpdated!!.type)
        store.upsertServer(jsonUpdated)

        assertEquals(1, store.getServers().size)
        val stored = store.getServers().single()
        assertEquals("Home NAS Updated", stored.name)
        assertEquals("https://dav.example.com/comics", stored.baseUrl)
        assertEquals("dav-tok", stored.authToken)
        assertEquals("cf-id", stored.cfAccessClientId)
        assertEquals("cf-sec", stored.cfAccessClientSecret)

        val kavitaParsed = SelfHostedQrParser.parse("https://kavita.example.com/api/opds/opds-key-42")
        assertNotNull(kavitaParsed)
        store.upsertServer(kavitaParsed!!)
        assertEquals(2, store.getEnabledSources(client).size)

        assertNull(SelfHostedQrParser.parse(""))
        assertNull(SelfHostedQrParser.parse("not-a-valid-payload"))
    }

    @Test
    fun webDavBuiltInSourceBrowsesPropfindListsNestedChaptersAndServesCachedArchivePages() =
        runBlocking {
            val page1Bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
            val page2Bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 4, 5)
            val archiveBytes =
                buildZipBytes(
                    mapOf(
                        "02.jpg" to page2Bytes,
                        "._01.png" to byteArrayOf(0),
                        "01.png" to page1Bytes,
                    ),
                )

            val rootPropfindXml =
                """
                <?xml version="1.0" encoding="utf-8"?>
                <d:multistatus xmlns:d="DAV:">
                  <d:response>
                    <d:href>/manga/</d:href>
                    <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
                  </d:response>
                  <d:response>
                    <d:href>/manga/.DS_Store</d:href>
                    <d:propstat><d:prop><d:resourcetype/></d:prop></d:propstat>
                  </d:response>
                  <d:response>
                    <d:href>/manga/Kodansha/Vinland%20Saga/Farm%20Arc/Vol.%2008.cbz</d:href>
                    <d:propstat>
                      <d:prop>
                        <d:displayname>Vol. 08.cbz</d:displayname>
                        <d:resourcetype/>
                        <d:getlastmodified>Mon, 12 Jan 2026 10:00:00 GMT</d:getlastmodified>
                      </d:prop>
                    </d:propstat>
                  </d:response>
                  <d:response>
                    <d:href>/manga/Kodansha/Vinland%20Saga/cover.jpg</d:href>
                    <d:propstat><d:prop><d:resourcetype/></d:prop></d:propstat>
                  </d:response>
                </d:multistatus>
                """.trimIndent()

            val seriesPropfindXml =
                """
                <?xml version="1.0" encoding="utf-8"?>
                <d:multistatus xmlns:d="DAV:">
                  <d:response>
                    <d:href>/manga/Kodansha/Vinland%20Saga/</d:href>
                    <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
                  </d:response>
                  <d:response>
                    <d:href>/manga/Kodansha/Vinland%20Saga/Farm%20Arc/</d:href>
                    <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
                  </d:response>
                  <d:response>
                    <d:href>/manga/Kodansha/Vinland%20Saga/cover.jpg</d:href>
                    <d:propstat><d:prop><d:resourcetype/></d:prop></d:propstat>
                  </d:response>
                </d:multistatus>
                """.trimIndent()

            val arcPropfindXml =
                """
                <?xml version="1.0" encoding="utf-8"?>
                <d:multistatus xmlns:d="DAV:">
                  <d:response>
                    <d:href>/manga/Kodansha/Vinland%20Saga/Farm%20Arc/</d:href>
                    <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
                  </d:response>
                  <d:response>
                    <d:href>/manga/Kodansha/Vinland%20Saga/Farm%20Arc/Vol.%2008.cbz</d:href>
                    <d:propstat>
                      <d:prop>
                        <d:displayname>Vol. 08.cbz</d:displayname>
                        <d:resourcetype/>
                        <d:getlastmodified>Mon, 12 Jan 2026 10:00:00 GMT</d:getlastmodified>
                      </d:prop>
                    </d:propstat>
                  </d:response>
                </d:multistatus>
                """.trimIndent()

            val archiveDownloadCount = AtomicInteger(0)
            val mockClient =
                OkHttpClient
                    .Builder()
                    .addInterceptor { chain ->
                        val req = chain.request()
                        val path = req.url.encodedPath
                        val responseBody =
                            when {
                                req.method == "PROPFIND" && (path == "/manga/" || path == "/manga") ->
                                    rootPropfindXml.toResponseBody("application/xml".toMediaType())
                                req.method == "PROPFIND" && path == "/manga/Kodansha/Vinland%20Saga" ->
                                    seriesPropfindXml.toResponseBody("application/xml".toMediaType())
                                req.method == "PROPFIND" && path == "/manga/Kodansha/Vinland%20Saga/Farm%20Arc" ->
                                    arcPropfindXml.toResponseBody("application/xml".toMediaType())
                                req.method == "GET" && path == "/manga/Kodansha/Vinland%20Saga/Farm%20Arc/Vol.%2008.cbz" -> {
                                    archiveDownloadCount.incrementAndGet()
                                    archiveBytes.toResponseBody("application/vnd.comicbook+zip".toMediaType())
                                }
                                else ->
                                    return@addInterceptor Response
                                        .Builder()
                                        .request(req)
                                        .protocol(Protocol.HTTP_1_1)
                                        .code(404)
                                        .message("Not Found: ${req.method} $path")
                                        .body(ByteArray(0).toResponseBody())
                                        .build()
                            }
                        Response
                            .Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(if (req.method == "PROPFIND") 207 else 200)
                            .message("OK")
                            .body(responseBody)
                            .build()
                    }.build()

            val config =
                SelfHostedServerConfig(
                    id = "nas-webdav-e2e",
                    type = SelfHostedServerType.WEBDAV,
                    name = "NAS WebDAV",
                    baseUrl = "https://nas.local/manga",
                    authToken = "dav-key",
                )
            val cache = WebDavArchiveLruCache(tempFolder.newFolder("webdav-source-cache"))
            val provider = WebDavRemoteLibraryProvider(client = mockClient, archiveCache = cache)
            val source = WebDavBuiltInSource(config = config, customClient = mockClient, customProvider = provider)

            assertNull(WebDavBuiltInSource.extractRelativePath("/manga/../../etc/passwd", config))

            val popular = source.getPopularManga(1)
            assertFalse(popular.hasNextPage)
            assertEquals(1, popular.mangas.size)
            val series = popular.mangas.single()
            assertEquals("Vinland Saga", series.title)
            assertEquals("Kodansha/Vinland Saga", series.url)
            assertEquals("Kodansha", series.author)
            assertEquals("https://nas.local/manga/Kodansha/Vinland%20Saga/cover.jpg", series.thumbnail_url)

            val searchMatch = source.getSearchManga(1, "vinland", FilterList())
            assertEquals(1, searchMatch.mangas.size)
            val searchMiss = source.getSearchManga(1, "berserk", FilterList())
            assertEquals(0, searchMiss.mangas.size)

            val chapters = source.getChapterList(series)
            assertEquals(1, chapters.size)
            val chapter = chapters.single()
            assertEquals("Farm Arc - Vol. 08", chapter.name)
            assertEquals(8f, chapter.chapter_number, 0f)
            assertEquals("Kodansha", chapter.scanlator)
            assertEquals("Kodansha/Vinland Saga/Farm Arc/Vol. 08.cbz", chapter.url)

            val pages = source.getPageList(chapter)
            assertEquals(2, pages.size)
            assertEquals(1, archiveDownloadCount.get())
            assertEquals("01.png", WebDavBuiltInSource.extractArchiveEntryName(pages[0].imageUrl!!))
            assertEquals("02.jpg", WebDavBuiltInSource.extractArchiveEntryName(pages[1].imageUrl!!))

            val img1 = source.getImage(pages[0])
            val img2 = source.getImage(pages[1])
            assertEquals(1, archiveDownloadCount.get())
            assertArrayEquals(page1Bytes, img1.body.bytes())
            assertEquals("image/png", img1.body.contentType()?.toString())
            assertArrayEquals(page2Bytes, img2.body.bytes())
            assertEquals("image/jpeg", img2.body.contentType()?.toString())
        }

    @Test
    fun localSourceResolvesMetronInfoFromRootDirectoryArchiveAndAlongsideComicInfo() {
        val baseDir = tempFolder.newFolder("local-metron")

        val rootOnlyDir = File(baseDir, "FrierenDir").apply { mkdirs() }
        File(rootOnlyDir, LocalSource.NO_XML_FILE).createNewFile()
        val metronXml =
            """
            <?xml version="1.0" encoding="utf-8"?>
            <MetronInfo>
              <IDS>
                <ID source="MangaDex" primary="true">md-frieren</ID>
              </IDS>
              <Publisher><Name>Shogakukan</Name></Publisher>
              <Series>
                <Name>Frieren: Beyond Journey's End</Name>
                <Volume>1</Volume>
                <Language>ja</Language>
              </Series>
              <Summary>An elf mage reflects on mortality after defeating the Demon King.</Summary>
              <Genres>
                <Genre>Fantasy</Genre>
                <Genre>Adventure</Genre>
              </Genres>
              <Tags>
                <Tag>Magic</Tag>
              </Tags>
              <Credits>
                <Credit>
                  <Creator>Kanehito Yamada</Creator>
                  <Roles><Role>Writer</Role></Roles>
                </Credit>
                <Credit>
                  <Creator>Tsukasa Abe</Creator>
                  <Roles><Role>Artist</Role><Role>Penciller</Role></Roles>
                </Credit>
              </Credits>
              <Status>Ongoing</Status>
            </MetronInfo>
            """.trimIndent()
        File(rootOnlyDir, MetronInfoParser.METRON_INFO_FILE).writeText(metronXml)

        var resolvedLang: String? = null
        val rootResolved =
            LocalSource.resolveMangaMetadata(
                baseDirs = listOf(baseDir),
                manga =
                    SManga.create().apply {
                        title = "FrierenDir"
                        url = "FrierenDir"
                    },
                onLanguage = { resolvedLang = it },
            )
        assertEquals("Frieren: Beyond Journey's End", rootResolved.title)
        assertEquals("An elf mage reflects on mortality after defeating the Demon King.", rootResolved.description)
        assertEquals("Fantasy, Adventure, Magic", rootResolved.genre)
        assertEquals("Kanehito Yamada", rootResolved.author)
        assertEquals("Tsukasa Abe", rootResolved.artist)
        assertEquals(SManga.ONGOING, rootResolved.status)
        assertEquals("ja", resolvedLang)
        assertEquals("ja", LocalSource.resolveMangaLang(listOf(baseDir), "FrierenDir"))
        assertFalse(File(rootOnlyDir, LocalSource.NO_XML_FILE).exists())

        val archiveDir = File(baseDir, "ArchiveMetron").apply { mkdirs() }
        val cbzFile = File(archiveDir, "Ch 01.cbz")
        ZipOutputStream(FileOutputStream(cbzFile)).use { zos ->
            writeStoredEntry(zos, "001.jpg", byteArrayOf(1, 2, 3))
            writeStoredEntry(zos, MetronInfoParser.METRON_INFO_FILE, metronXml.toByteArray(Charsets.UTF_8))
        }
        val archiveResolved =
            LocalSource.resolveMangaMetadata(
                baseDirs = listOf(baseDir),
                manga =
                    SManga.create().apply {
                        title = "ArchiveMetron"
                        url = "ArchiveMetron"
                    },
            )
        assertEquals("Frieren: Beyond Journey's End", archiveResolved.title)
        assertEquals("Kanehito Yamada", archiveResolved.author)
        assertEquals("Tsukasa Abe", archiveResolved.artist)
        assertEquals(SManga.ONGOING, archiveResolved.status)
        assertTrue(File(archiveDir, MetronInfoParser.METRON_INFO_FILE).isFile)

        val mergedDir = File(baseDir, "AlongsideDir").apply { mkdirs() }
        File(mergedDir, COMIC_INFO_FILE).writeText(
            ComicInfo(
                writer = "ComicInfo Author",
                genre = "Action",
            ).toXml(),
        )
        File(mergedDir, MetronInfoParser.METRON_INFO_FILE).writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <MetronInfo>
              <Series><Name>Dungeon Meshi</Name></Series>
              <Summary>Cooking monsters in a dungeon.</Summary>
              <Genres><Genre>Comedy</Genre></Genres>
              <Tags><Tag>Cooking</Tag></Tags>
              <Credits>
                <Credit>
                  <Creator>Ryoko Kui</Creator>
                  <Roles><Role>Writer</Role><Role>Artist</Role></Roles>
                </Credit>
              </Credits>
              <Status>Completed</Status>
            </MetronInfo>
            """.trimIndent(),
        )
        val mergedResolved =
            LocalSource.resolveMangaMetadata(
                baseDirs = listOf(baseDir),
                manga =
                    SManga.create().apply {
                        title = "AlongsideDir"
                        url = "AlongsideDir"
                    },
            )
        assertEquals("Dungeon Meshi", mergedResolved.title)
        assertEquals("ComicInfo Author", mergedResolved.author)
        assertEquals("Ryoko Kui", mergedResolved.artist)
        assertEquals("Cooking monsters in a dungeon.", mergedResolved.description)
        assertEquals("Action, Comedy, Cooking", mergedResolved.genre)
        assertEquals(SManga.COMPLETED, mergedResolved.status)
    }

    private fun buildZipBytes(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (name, bytes) ->
                writeStoredEntry(zos, name, bytes)
            }
        }
        return baos.toByteArray()
    }

    private fun writeStoredEntry(
        zos: ZipOutputStream,
        name: String,
        bytes: ByteArray,
    ) {
        val entry =
            ZipEntry(name).apply {
                method = ZipEntry.STORED
                size = bytes.size.toLong()
                compressedSize = bytes.size.toLong()
                crc = CRC32().apply { update(bytes) }.value
            }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }
}
