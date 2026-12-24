package app.akaread.data.readinglist

import app.akaread.data.download.InMemoryCbzBuilder
import app.akaread.data.download.SharedCbzMemoryBudget
import app.akaread.data.metadata.COMIC_INFO_FILE
import app.akaread.data.preference.InMemoryPreferenceStore
import app.akaread.source.selfhosted.BaseUrlRemapRule
import app.akaread.source.selfhosted.KavitaBuiltInSource
import app.akaread.source.selfhosted.KomgaBuiltInSource
import app.akaread.source.selfhosted.MasterFolderHierarchyParser
import app.akaread.source.selfhosted.OpdsBuiltInSource
import app.akaread.source.selfhosted.SelfHostedQrParser
import app.akaread.source.selfhosted.SelfHostedServerConfig
import app.akaread.source.selfhosted.SelfHostedServerStore
import app.akaread.source.selfhosted.SelfHostedServerType
import app.akaread.source.selfhosted.SuwayomiBuiltInSource
import app.akaread.source.selfhosted.WebDavArchiveLruCache
import app.akaread.source.selfhosted.WebDavRemoteLibraryProvider
import app.akaread.ui.migration.ChapterMatchCandidate
import app.akaread.ui.migration.DownloadMigrationHelper
import eu.kanade.tachiyomi.source.model.SManga
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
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
import java.io.File
import java.util.zip.ZipFile

class ReadingListsSelfHostedAndMigrationTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun cblXmlAndJsonCblRoundtripCoreFilterGhostRelinkAndCrossSeriesNavigation() {
        val sampleXml =
            """
            <?xml version="1.0" encoding="utf-8"?>
            <ReadingList>
              <Name>Toaru Sisters Arc</Name>
              <Summary>Cross-series Index &amp; Railgun sequence</Summary>
              <Publisher>Kadokawa</Publisher>
              <StartYear>2007</StartYear>
              <EndYear>2011</EndYear>
              <Books>
                <Book Series="A Certain Magical Index" Number="12" Volume="3" Year="2008">
                  <Database Name="mangadex" Series="md-index-1" />
                </Book>
                <Book Series="A Certain Scientific Railgun" Number="18.5" IssueType="tie-in">
                  <Notes>Optional side chapter</Notes>
                </Book>
                <Book Series="A Certain Scientific Railgun" Number="19" Volume="4" Year="2009" />
                <Book Series="A Certain Scientific Accelerator" Number="1" />
              </Books>
            </ReadingList>
            """.trimIndent()

        val parsedXml = CblReadingListParser.parse(sampleXml, formatHint = "sisters.cbl")
        assertEquals("Toaru Sisters Arc", parsedXml.name)
        assertEquals("Cross-series Index & Railgun sequence", parsedXml.summary)
        assertEquals(4, parsedXml.entries.size)
        assertEquals(3, parsedXml.filteredEntries(coreOnly = true).size)
        assertEquals(CblIssueType.TIE_IN, parsedXml.entries[1].issueType)
        assertEquals("md-index-1", parsedXml.entries[0].databaseIds["mangadex:series"])

        val xmlRoundtrip = CblReadingListParser.parseXml(CblReadingListParser.exportXml(parsedXml))
        assertEquals(parsedXml.name, xmlRoundtrip.name)
        assertEquals(parsedXml.entries.size, xmlRoundtrip.entries.size)
        assertEquals(CblIssueType.TIE_IN, xmlRoundtrip.entries[1].issueType)
        assertEquals("md-index-1", xmlRoundtrip.entries[0].databaseIds["mangadex:series"])

        val jsonExport = CblReadingListParser.exportJsonCbl(parsedXml)
        assertTrue(jsonExport.contains("\"version\""))
        assertTrue(jsonExport.contains("\"issueList\""))
        val jsonRoundtrip = CblReadingListParser.parse(jsonExport, formatHint = "sisters.json")
        assertEquals(parsedXml.name, jsonRoundtrip.name)
        assertEquals(parsedXml.entries.size, jsonRoundtrip.entries.size)
        assertEquals(CblIssueType.TIE_IN, jsonRoundtrip.entries[1].issueType)
        assertEquals(18.5f, jsonRoundtrip.entries[1].parsedNumber)

        val manager = ReadingListManager(InMemoryPreferenceStore())
        val saved = manager.importList(sampleXml, formatHint = "sisters.cbl")
        assertEquals(4, saved.ghostCount)

        val seriesCatalog =
            listOf(
                LibrarySeriesRef(
                    mangaId = 10L,
                    title = "Toaru Majutsu no Index",
                    trackerIds = mapOf("mangadex" to "md-index-1"),
                ),
                LibrarySeriesRef(
                    mangaId = 20L,
                    title = "A Certain Scientific Railgun",
                ),
            )
        val chapters =
            listOf(
                LibraryChapterRef(chapterId = 101L, mangaId = 10L, chapterNumber = 12f),
                LibraryChapterRef(chapterId = 201L, mangaId = 20L, chapterNumber = 18.5f),
                LibraryChapterRef(chapterId = 202L, mangaId = 20L, chapterNumber = 19f),
            )

        val relink = manager.relinkGhosts(saved.id, seriesCatalog, chapters)
        assertNotNull(relink)
        assertEquals(3, relink!!.newlyLinkedCount)
        assertEquals(1, relink.remainingGhostCount)

        val nextAll = manager.resolveNextChapter(saved.id, currentMangaId = 10L, currentChapterId = 101L, coreOnly = false)
        assertEquals(20L, nextAll?.mangaId)
        assertEquals(201L, nextAll?.chapterId)

        val nextCoreOnly = manager.resolveNextChapter(saved.id, currentMangaId = 10L, currentChapterId = 101L, coreOnly = true)
        assertEquals(20L, nextCoreOnly?.mangaId)
        assertEquals(202L, nextCoreOnly?.chapterId)

        val prevCoreOnly = manager.resolvePreviousChapter(saved.id, currentMangaId = 20L, currentChapterId = 202L, coreOnly = true)
        assertEquals(10L, prevCoreOnly?.mangaId)
        assertEquals(101L, prevCoreOnly?.chapterId)

        val afterLastLinked = manager.resolveNextChapter(saved.id, currentMangaId = 20L, currentChapterId = 202L, coreOnly = false)
        assertNull(afterLastLinked)
    }

    @Test
    fun parsesMetronInfoV12ArcsAndExternalIds() {
        val metronXml =
            """
            <?xml version="1.0" encoding="utf-8"?>
            <MetronInfo xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
              <IDS>
                <ID source="MangaDex" primary="true">a96676e5-8ae2-425e-b549-7f15dd34a6d8</ID>
                <ID source="AniList">118586</ID>
                <ID source="MyAnimeList">126287</ID>
                <ID source="ComicVine">139042</ID>
              </IDS>
              <Publisher>
                <Name>Shogakukan</Name>
              </Publisher>
              <Series>
                <Name>Frieren: Beyond Journey's End</Name>
                <Volume>4</Volume>
              </Series>
              <Number>31</Number>
              <Arcs>
                <Arc id="arc-1">
                  <Name>Aura the Guillotine</Name>
                  <Number>1</Number>
                </Arc>
                <Arc id="arc-2">
                  <Name>First-Class Mage Exam</Name>
                  <Number>2</Number>
                </Arc>
              </Arcs>
            </MetronInfo>
            """.trimIndent()

        val info = MetronInfoParser.parse(metronXml)
        assertNotNull(info)
        assertEquals("Frieren: Beyond Journey's End", info!!.seriesName)
        assertEquals(4, info.volume)
        assertEquals("31", info.number)
        assertEquals("Shogakukan", info.publisher)
        assertEquals("a96676e5-8ae2-425e-b549-7f15dd34a6d8", info.mangaDexId)
        assertEquals("118586", info.aniListId)
        assertEquals("126287", info.myAnimeListId)
        assertEquals("139042", info.comicVineId)
        assertEquals(2, info.arcs.size)
        assertEquals("Aura the Guillotine", info.arcs[0].name)
        assertEquals(1, info.arcs[0].number)
        assertEquals("arc-2", info.arcs[1].id)

        assertNull(MetronInfoParser.parse("<ComicInfo><Series>NotMetron</Series></ComicInfo>"))
    }

    @Test
    fun selfHostedHeadersBaseUrlRemappingQrOnboardingAndBuiltInSourceParsers() {
        val config =
            SelfHostedServerConfig(
                id = "home-komga",
                type = SelfHostedServerType.KOMGA,
                name = "Home Komga",
                baseUrl = "https://komga.internal:8080/",
                authToken = "tok-secret-123",
                cfAccessClientId = "cf-id-abc.access",
                cfAccessClientSecret = "cf-secret-xyz",
                baseUrlRemaps =
                    listOf(
                        BaseUrlRemapRule(
                            fromPrefix = "http://192.168.1.50:25600",
                            toPrefix = "https://komga.example.com",
                        ),
                    ),
            )

        val headers = config.buildHeaders()
        assertEquals("tok-secret-123", headers[SelfHostedServerConfig.HEADER_X_AUTH_TOKEN])
        assertEquals("cf-id-abc.access", headers[SelfHostedServerConfig.HEADER_CF_ACCESS_CLIENT_ID])
        assertEquals("cf-secret-xyz", headers[SelfHostedServerConfig.HEADER_CF_ACCESS_CLIENT_SECRET])
        assertEquals(
            "https://komga.example.com/api/v1/books/b1/pages/1",
            config.remapUrl("http://192.168.1.50:25600/api/v1/books/b1/pages/1"),
        )
        assertEquals(
            "https://komga.internal:8080/api/v1/series/s1/thumbnail",
            config.remapUrl("/api/v1/series/s1/thumbnail"),
        )

        val qrJson =
            SelfHostedQrParser.parse(
                """{"type":"komga","name":"NAS Komga","url":"https://nas.local:25600/","token":"k-tok","cfClientId":"cid","cfClientSecret":"csec","remapFrom":"http://lan:25600","remapTo":"https://nas.local:25600"}""",
            )
        assertNotNull(qrJson)
        assertEquals(SelfHostedServerType.KOMGA, qrJson!!.type)
        assertEquals("k-tok", qrJson.authToken)
        assertEquals("cid", qrJson.cfAccessClientId)
        assertEquals(1, qrJson.baseUrlRemaps.size)

        val qrUri =
            SelfHostedQrParser.parse(
                "akaread://selfhosted?type=suwayomi&name=Home+Suwayomi&url=https%3A%2F%2Fsuwayomi.lan&token=suw-key&cf_id=cf1&cf_secret=cf2",
            )
        assertNotNull(qrUri)
        assertEquals(SelfHostedServerType.SUWAYOMI, qrUri!!.type)
        assertEquals("Home Suwayomi", qrUri.name)
        assertEquals("https://suwayomi.lan", qrUri.baseUrl)
        assertEquals("suw-key", qrUri.authToken)

        val qrKavita = SelfHostedQrParser.parse("https://kavita.example.com/api/opds/api-key-999")
        assertNotNull(qrKavita)
        assertEquals(SelfHostedServerType.KAVITA, qrKavita!!.type)
        assertEquals("https://kavita.example.com", qrKavita.baseUrl)
        assertEquals("api-key-999", qrKavita.authToken)

        val komgaSeries =
            KomgaBuiltInSource.parseSeriesPage(
                """{"content":[{"id":"s1","name":"Berserk","metadata":{"title":"Berserk","summary":"Dark fantasy","status":"ONGOING","genres":["Action","Seinen"]}}],"last":false}""",
                config,
            )
        assertEquals(1, komgaSeries.mangas.size)
        assertTrue(komgaSeries.hasNextPage)
        assertEquals(SManga.ONGOING, komgaSeries.mangas[0].status)
        val komgaPages =
            KomgaBuiltInSource.parsePageList(
                """[{"number":1,"mediaType":"image/jpeg"},{"number":2,"mediaType":"image/webp"}]""",
                bookId = "book-42",
                config = config,
            )
        assertEquals(2, komgaPages.size)
        assertEquals("https://komga.internal:8080/api/v1/books/book-42/pages/2", komgaPages[1].imageUrl)

        val kavitaConfig =
            SelfHostedServerConfig(
                id = "home-kavita",
                type = SelfHostedServerType.KAVITA,
                name = "Kavita",
                baseUrl = "https://kavita.example.com",
                authToken = "kav-key",
            )
        val kavitaChapters =
            KavitaBuiltInSource.parseVolumesToChapters(
                """[{"id":1,"number":1,"chapters":[{"id":55,"number":"1.5","title":"Ch 1.5"}]}]""",
            )
        assertEquals(1, kavitaChapters.size)
        assertEquals(1.5f, kavitaChapters[0].chapter_number)
        val kavitaPages =
            KavitaBuiltInSource.parseChapterInfoPages(
                """{"chapterId":55,"pages":3}""",
                kavitaConfig,
            )
        assertEquals(3, kavitaPages.size)
        assertEquals("https://kavita.example.com/api/Reader/image?chapterId=55&page=2&apiKey=kav-key", kavitaPages[2].imageUrl)

        val suwayomiConfig =
            SelfHostedServerConfig(
                id = "home-suwayomi",
                type = SelfHostedServerType.SUWAYOMI,
                name = "Suwayomi",
                baseUrl = "https://suwayomi.lan",
            )
        val suwayomiMangas =
            SuwayomiBuiltInSource.parseMangaList(
                """[{"id":7,"title":"Vagabond","status":"ON_HIATUS","thumbnailUrl":"/api/v1/manga/7/thumbnail"}]""",
                suwayomiConfig,
            )
        assertEquals(SManga.ON_HIATUS, suwayomiMangas.mangas[0].status)
        val suwayomiPages =
            SuwayomiBuiltInSource.parsePageList(
                """{"mangaId":7,"index":2,"name":"Ch 2","chapterNumber":2.0,"pageCount":4}""",
                suwayomiConfig,
            )
        assertEquals(4, suwayomiPages.size)
        assertEquals("https://suwayomi.lan/api/v1/manga/7/chapter/2/page/3", suwayomiPages[3].imageUrl)

        val opdsConfig =
            SelfHostedServerConfig(
                id = "home-opds",
                type = SelfHostedServerType.OPDS,
                name = "OPDS",
                baseUrl = "https://opds.example.com",
            )
        val opds12Xml =
            """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom" xmlns:pse="http://vaemendis.net/ns/opds-pse/ns">
              <link rel="next" href="/opds?page=2"/>
              <entry>
                <title>Akira Vol. 1</title>
                <author><name>Katsuhiro Otomo</name></author>
                <link rel="http://opds-spec.org/image/thumbnail" href="/covers/akira.jpg"/>
                <link rel="http://vaemendis.net/opds-pse/stream" href="/stream/akira/{pageNumber}?w={maxWidth}" pse:count="3" pse:lastRead="1"/>
              </entry>
            </feed>
            """.trimIndent()
        val opds12Page = OpdsBuiltInSource.parseOpds12AtomFeed(opds12Xml, opdsConfig)
        assertTrue(opds12Page.hasNextPage)
        assertEquals("Akira Vol. 1", opds12Page.mangas[0].title)
        assertEquals("https://opds.example.com/covers/akira.jpg", opds12Page.mangas[0].thumbnail_url)
        val pseSpec = OpdsBuiltInSource.parseOpdsPseFromAtom(opds12Xml)
        assertNotNull(pseSpec)
        assertEquals(3, pseSpec!!.pageCount)
        assertEquals(1, pseSpec.lastRead)
        val psePages = OpdsBuiltInSource.expandOpdsPsePages(pseSpec, opdsConfig, maxWidth = 1440)
        assertEquals(3, psePages.size)
        assertEquals("https://opds.example.com/stream/akira/2?w=1440", psePages[2].imageUrl)

        val opds20Json =
            """
            {
              "links": [{"rel": "next", "href": "/opds2?page=2"}],
              "publications": [
                {
                  "metadata": {"title": "Monster Vol. 1", "author": [{"name": "Naoki Urasawa"}]},
                  "links": [{"rel": "http://opds-spec.org/acquisition", "href": "/books/monster-1.cbz"}],
                  "images": [{"href": "/images/monster-1.jpg"}]
                }
              ]
            }
            """.trimIndent()
        val opds20Page = OpdsBuiltInSource.parseOpds20Feed(opds20Json, opdsConfig)
        assertTrue(opds20Page.hasNextPage)
        assertEquals("Monster Vol. 1", opds20Page.mangas[0].title)
        assertEquals("Naoki Urasawa", opds20Page.mangas[0].author)
        assertEquals("https://opds.example.com/images/monster-1.jpg", opds20Page.mangas[0].thumbnail_url)

        val store = SelfHostedServerStore(InMemoryPreferenceStore())
        store.upsertServer(config)
        store.upsertServer(kavitaConfig)
        val builtInSources = store.getEnabledSources(client = OkHttpClient())
        assertEquals(2, builtInSources.size)
        assertEquals(2, builtInSources.map { it.id }.distinct().size)
        assertTrue(app.akaread.data.backup.BackupConst.isPrivatePreference(SelfHostedServerStore.KEY_SELF_HOSTED_SERVERS))

        val opdsAuthSource =
            OpdsBuiltInSource(
                opdsConfig.copy(
                    username = "alice",
                    password = "secret",
                    authToken = "tok-123",
                    cfAccessClientId = "cf-id",
                    cfAccessClientSecret = "cf-secret",
                ),
                customClient = OkHttpClient(),
            )
        val sameOriginHeaders = opdsAuthSource.headersForUrl(opdsAuthSource.remapUrl("/feed/ch1"))
        assertEquals("tok-123", sameOriginHeaders["X-Auth-Token"])
        assertEquals("cf-secret", sameOriginHeaders["CF-Access-Client-Secret"])
        val thirdPartyHeaders = opdsAuthSource.headersForUrl("https://evil.example.net/feed/ch1")
        assertNull(thirdPartyHeaders["Authorization"])
        assertNull(thirdPartyHeaders["X-Auth-Token"])
        assertNull(thirdPartyHeaders["CF-Access-Client-Id"])
        assertNull(thirdPartyHeaders["CF-Access-Client-Secret"])
    }

    @Test
    fun webDavPropfindParsingMasterFolderHierarchyAndLruCacheEviction() {
        val propfindXml =
            """
            <?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response>
                <d:href>/manga/Kodansha/Vinland%20Saga/Farm%20Arc/</d:href>
                <d:propstat>
                  <d:prop>
                    <d:displayname>Farm Arc</d:displayname>
                    <d:resourcetype><d:collection/></d:resourcetype>
                  </d:prop>
                </d:propstat>
              </d:response>
              <d:response>
                <d:href>/manga/Kodansha/Vinland%20Saga/Farm%20Arc/Vol.%2008.cbz</d:href>
                <d:propstat>
                  <d:prop>
                    <d:displayname>Vol. 08.cbz</d:displayname>
                    <d:resourcetype/>
                    <d:getcontentlength>48123000</d:getcontentlength>
                    <d:getetag>"abc-123"</d:getetag>
                    <d:getcontenttype>application/vnd.comicbook+zip</d:getcontenttype>
                  </d:prop>
                </d:propstat>
              </d:response>
            </d:multistatus>
            """.trimIndent()

        val resources = WebDavRemoteLibraryProvider.parsePropfindResponse(propfindXml)
        assertEquals(2, resources.size)
        assertTrue(resources[0].isCollection)
        assertEquals("Farm Arc", resources[0].displayName)
        assertFalse(resources[1].isCollection)
        assertEquals(48123000L, resources[1].contentLength)
        assertEquals("abc-123", resources[1].etag)

        val fourLevel = MasterFolderHierarchyParser.parseRelativePath("Kodansha/Vinland%20Saga/Farm%20Arc/Vol.%2008.cbz")
        assertNotNull(fourLevel)
        assertEquals("Kodansha", fourLevel!!.publisher)
        assertEquals("Vinland Saga", fourLevel.series)
        assertEquals("Farm Arc", fourLevel.arc)
        assertEquals(8f, fourLevel.volumeNumber)
        assertEquals("cbz", fourLevel.extension)

        val twoLevel = MasterFolderHierarchyParser.parseRelativePath("Dandadan/Ch. 12.5.cbz")
        assertNotNull(twoLevel)
        assertNull(twoLevel!!.publisher)
        assertEquals("Dandadan", twoLevel.series)
        assertEquals(12.5f, twoLevel.chapterNumber)

        assertNull(MasterFolderHierarchyParser.parseRelativePath("Kodansha/.DS_Store"))
        assertNull(MasterFolderHierarchyParser.parseRelativePath("Kodansha/Series/notes.txt"))

        val cacheDir = tempFolder.newFolder("webdav-cache")
        val cache = WebDavArchiveLruCache(cacheDir = cacheDir, maxBytes = 10L)
        var capturedRangeHeader: String? = null
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    capturedRangeHeader = req.header("Range")
                    val bodyBytes =
                        when (req.url.encodedPath) {
                            "/a.cbz" -> byteArrayOf(1, 2, 3, 4, 5, 6)
                            "/b.cbz" -> byteArrayOf(7, 8, 9, 10, 11, 12)
                            else -> byteArrayOf(42, 43)
                        }
                    Response
                        .Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(if (capturedRangeHeader != null) 206 else 200)
                        .message("OK")
                        .body(bodyBytes.toResponseBody("application/octet-stream".toMediaType()))
                        .build()
                }.build()

        val webDavConfig =
            SelfHostedServerConfig(
                id = "nas-dav",
                type = SelfHostedServerType.WEBDAV,
                name = "NAS WebDAV",
                baseUrl = "https://nas.local",
                authToken = "dav-tok",
            )
        val provider = WebDavRemoteLibraryProvider(client = client, archiveCache = cache)
        val rangeBytes = provider.fetchRange(webDavConfig, "a.cbz", startByte = 0, endByteInclusive = 1)
        assertEquals("bytes=0-1", capturedRangeHeader)
        assertEquals(6, rangeBytes.size)

        val fileA = provider.getOrFetchArchive(webDavConfig, "a.cbz")
        assertTrue(fileA.exists())
        assertEquals(6L, cache.currentBytes())

        val fileB = provider.getOrFetchArchive(webDavConfig, "b.cbz")
        assertTrue(fileB.exists())
        assertEquals(1, cache.entryCount())
        assertEquals(6L, cache.currentBytes())
        assertNull(cache.get("nas-dav:https://nas.local/a.cbz"))
    }

    @Test
    fun inMemoryCbzBuilderRoundtripsValidZipAndSpillsCleanlyWhenBudgetExceeded() {
        val spillDir = tempFolder.newFolder("cbz-spill")
        val smallBudget = SharedCbzMemoryBudget(maxBytes = 1024L)
        val targetInMemory = File(tempFolder.root, "chapter-in-mem.cbz")

        val page1 = ByteArray(128) { it.toByte() }
        val page2 = ByteArray(256) { (it * 3).toByte() }
        val comicInfoXml = "<ComicInfo><Series>Test</Series><Number>1</Number></ComicInfo>"

        val inMemResult =
            InMemoryCbzBuilder(spillDir = spillDir, budget = smallBudget).use { builder ->
                builder.addEntry("../001.jpg", page1)
                builder.addEntry("002.jpg", page2)
                builder.addComicInfo(comicInfoXml)
                builder.writeToFile(targetInMemory)
            }

        assertFalse(inMemResult.spilledToDisk)
        assertEquals(3, inMemResult.entryCount)
        assertEquals(0L, smallBudget.usedBytes)
        assertTrue(targetInMemory.exists())

        ZipFile(targetInMemory).use { zip ->
            assertNotNull(zip.getEntry("001.jpg"))
            assertNotNull(zip.getEntry("002.jpg"))
            assertNotNull(zip.getEntry(COMIC_INFO_FILE))
            assertArrayEquals(page1, zip.getInputStream(zip.getEntry("001.jpg")).readBytes())
            assertArrayEquals(page2, zip.getInputStream(zip.getEntry("002.jpg")).readBytes())
            assertEquals(comicInfoXml, zip.getInputStream(zip.getEntry(COMIC_INFO_FILE)).readBytes().toString(Charsets.UTF_8))
        }

        val targetSpilled = File(tempFolder.root, "chapter-spilled.cbz")
        val bigPage = ByteArray(900) { 0x5A }
        val spillResult =
            InMemoryCbzBuilder(spillDir = spillDir, budget = smallBudget).use { builder ->
                builder.addEntry("001.jpg", bigPage)
                builder.addEntry("002.jpg", bigPage)
                builder.writeToFile(targetSpilled)
            }

        assertTrue(spillResult.spilledToDisk)
        assertEquals(2, spillResult.entryCount)
        assertEquals(0L, smallBudget.usedBytes)
        assertEquals(0, spillDir.listFiles().orEmpty().size)

        ZipFile(targetSpilled).use { zip ->
            assertArrayEquals(bigPage, zip.getInputStream(zip.getEntry("001.jpg")).readBytes())
            assertArrayEquals(bigPage, zip.getInputStream(zip.getEntry("002.jpg")).readBytes())
        }
    }

    @Test
    fun inPlaceDownloadMigrationMatchesByChapterNumberPreservesHistoryAndComputesDeltaBadge() {
        val oldChapters =
            listOf(
                ChapterMatchCandidate(id = 1L, chapterNumber = 1f, name = "Ch. 1", read = true, lastPageRead = 20, bookmark = true),
                ChapterMatchCandidate(id = 2L, chapterNumber = 2.5f, name = "Ch. 2.5", read = false, lastPageRead = 4),
                ChapterMatchCandidate(id = 3L, chapterNumber = -1f, name = "Special Omake"),
            )
        val newChapters =
            listOf(
                ChapterMatchCandidate(id = 101L, chapterNumber = 1f, name = "Chapter 01"),
                ChapterMatchCandidate(id = 102L, chapterNumber = 2.5f, name = "Chapter 02.5"),
                ChapterMatchCandidate(id = 103L, chapterNumber = 3f, name = "Chapter 03"),
                ChapterMatchCandidate(id = 104L, chapterNumber = 4f, name = "Chapter 04"),
                ChapterMatchCandidate(id = 105L, chapterNumber = 5f, name = "Chapter 05"),
            )

        val plan = DownloadMigrationHelper.planMigration(oldChapters, newChapters)
        assertEquals(2, plan.matches.size)
        assertEquals(1, plan.unmatchedOld.size)
        assertEquals("+2", plan.deltaBadge.label)
        assertEquals(2, plan.deltaBadge.delta)
        assertEquals("-3", DownloadMigrationHelper.computeChapterDelta(10, 7).label)
        assertEquals("0", DownloadMigrationHelper.computeChapterDelta(5, 5).label)

        val hist1 = plan.historyMappings.first { it.oldChapterId == 1L }
        assertEquals(101L, hist1.newChapterId)
        assertTrue(hist1.read)
        assertEquals(20, hist1.lastPageRead)
        assertTrue(hist1.bookmark)

        val oldDir = tempFolder.newFolder("old-series")
        val newDir = tempFolder.newFolder("new-series")
        File(oldDir, "Ch. 1.cbz").writeBytes(byteArrayOf(1, 2, 3))
        val ch2Dir = File(oldDir, "Ch. 2.5").apply { mkdirs() }
        File(ch2Dir, "001.jpg").writeBytes(byteArrayOf(9, 8, 7))

        val migrationResult =
            DownloadMigrationHelper.migrateDirectoriesInPlace(
                oldSeriesDir = oldDir,
                newSeriesDir = newDir,
                plan = plan,
                oldArtifactNames = { listOf(it.name) },
                newArtifactName = { it.name },
            )

        assertEquals(2, migrationResult.movedCount)
        assertEquals(0, migrationResult.failedCount)
        assertFalse(File(oldDir, "Ch. 1.cbz").exists())
        assertTrue(File(newDir, "Chapter 01.cbz").exists())
        assertArrayEquals(byteArrayOf(1, 2, 3), File(newDir, "Chapter 01.cbz").readBytes())
        assertTrue(File(newDir, "Chapter 02.5/001.jpg").exists())
    }
}
