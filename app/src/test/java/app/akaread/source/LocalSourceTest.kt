package app.akaread.source

import app.akaread.data.metadata.COMIC_INFO_FILE
import app.akaread.data.metadata.ComicInfo
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.ui.reader.loader.DirectoryPageLoader
import app.akaread.util.storage.DiskUtil
import app.akaread.util.storage.archive.ArchiveEntry
import app.akaread.util.storage.archive.ArchiveFormat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalSourceTest {
    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun ignoresHiddenDotfilesAcrossDirectoriesChaptersAndPages() =
        runBlocking {
            val baseDir = tempFolder.newFolder("local")
            File(baseDir, ".nomedia").createNewFile()
            File(baseDir, ".trash").mkdirs()
            File(baseDir, "._Hidden").mkdirs()
            File(baseDir, "not-a-dir.cbz").createNewFile()
            val alphaDir = File(baseDir, "alpha").apply { mkdirs() }
            val betaDir = File(baseDir, "Beta").apply { mkdirs() }
            alphaDir.setLastModified(1_000L)
            betaDir.setLastModified(2_000L)

            val byTitle =
                LocalSource.listMangaDirectories(
                    listOf(baseDir),
                    query = "",
                    modifiedAfter = 0L,
                    sortByDate = false,
                    ascending = true,
                )
            assertEquals(listOf("alpha", "Beta"), byTitle.map { it.name })

            val byDateDesc =
                LocalSource.listMangaDirectories(
                    listOf(baseDir),
                    query = "",
                    modifiedAfter = 0L,
                    sortByDate = true,
                    ascending = false,
                )
            assertEquals(listOf("Beta", "alpha"), byDateDesc.map { it.name })

            File(alphaDir, ".DS_Store").createNewFile()
            File(alphaDir, ".noxml").createNewFile()
            File(alphaDir, "._ch1.cbz").createNewFile()
            File(alphaDir, ".trash").mkdirs()
            File(alphaDir, "notes.txt").createNewFile()
            File(alphaDir, "Ch 2.cbz").createNewFile()
            File(alphaDir, "Ch 10.epub").createNewFile()
            val chDir = File(alphaDir, "Ch 1").apply { mkdirs() }

            val chapters = LocalSource.listChapterFiles(listOf(baseDir), "alpha").map { it.name }.toSet()
            assertEquals(setOf("Ch 1", "Ch 2.cbz", "Ch 10.epub"), chapters)

            assertTrue(ArchiveFormat.isHiddenEntry(".DS_Store"))
            assertTrue(ArchiveFormat.isHiddenEntry("._01.jpg"))
            assertTrue(ArchiveFormat.isHiddenEntry("ch1/.DS_Store"))
            assertTrue(ArchiveFormat.isHiddenEntry("ch1/._01.jpg"))
            assertTrue(ArchiveFormat.isHiddenEntry(".trash/01.jpg"))
            assertTrue(ArchiveFormat.isHiddenEntry("ch1\\._01.jpg"))
            assertFalse(ArchiveFormat.isHiddenEntry("ch.1/01.jpg"))
            assertFalse(ArchiveFormat.isHiddenEntry("vol.1/page.01.webp"))
            assertNull(
                ArchiveFormat.findComicInfoEntry(
                    sequenceOf(ArchiveEntry("._ComicInfo.xml", true), ArchiveEntry(".trash/ComicInfo.xml", true)),
                ),
            )
            assertEquals(
                "ch1/ComicInfo.xml",
                ArchiveFormat
                    .findComicInfoEntry(
                        sequenceOf(ArchiveEntry("._ComicInfo.xml", true), ArchiveEntry("ch1/ComicInfo.xml", true)),
                    )?.name,
            )

            File(chDir, ".nomedia").createNewFile()
            File(chDir, ".DS_Store").createNewFile()
            File(chDir, "._01.jpg").writeText("appledouble")
            File(chDir, ".hidden.png").writeText("hidden")
            File(chDir, "readme.txt").writeText("text")
            File(chDir, "10.png").writeText("page-10")
            File(chDir, "2.jpg").writeText("page-2")

            val pages = DirectoryPageLoader(chDir).getPages()
            assertEquals(
                listOf("page-2", "page-10"),
                pages.map { page -> page.stream!!.invoke().use { it.readBytes().decodeToString() } },
            )
        }

    @Test
    fun matchesCoverFilesCaseInsensitivelyAndSkipsNonImages() {
        val cases = listOf("cover.jpg", "Cover.PNG", "COVER.webp", "cover.avif")
        cases.forEachIndexed { index, fileName ->
            val seriesDir = tempFolder.newFolder("series-$index")
            File(seriesDir, ".cover.jpg").createNewFile()
            File(seriesDir, "cover.txt").writeText("not an image")
            val expected = File(seriesDir, fileName).apply { writeBytes(byteArrayOf(1, 2, 3)) }

            val found = LocalSource.findCoverFile(seriesDir)
            assertEquals(expected.absolutePath, found?.absolutePath)
        }

        val onlyInvalid = tempFolder.newFolder("series-invalid")
        File(onlyInvalid, ".cover.png").createNewFile()
        File(onlyInvalid, "cover.txt").writeText("not an image")
        assertNull(LocalSource.findCoverFile(onlyInvalid))
    }

    @Test
    fun browseUsesExistingCoversWithoutScanningChaptersAndExtractsFirstChapterWhenMissing() =
        runBlocking {
            val baseDir = tempFolder.newFolder("browse-local")
            val seriesWithCovers = (1..6).map { "Series $it" }
            seriesWithCovers.forEachIndexed { index, name ->
                val dir = File(baseDir, name).apply { mkdirs() }
                val coverName = if (index % 2 == 0) "cover.jpg" else "Cover.PNG"
                File(dir, coverName).writeBytes(byteArrayOf(1))
                File(dir, "Ch 1.cbz").createNewFile()
            }

            val extractCalls = AtomicInteger(0)
            val coveredResults =
                LocalSource.browseLocalManga(
                    baseDirs = listOf(baseDir),
                    query = "",
                    modifiedAfter = 0L,
                    sortByDate = false,
                    ascending = true,
                    extractCoverFromChapter = { _, _ ->
                        extractCalls.incrementAndGet()
                        null
                    },
                )
            assertEquals(seriesWithCovers, coveredResults.map { it.title })
            assertEquals(0, extractCalls.get())
            assertTrue(coveredResults.all { !it.thumbnail_url.isNullOrBlank() })

            val missingCoverDir = File(baseDir, "Z Missing").apply { mkdirs() }
            File(missingCoverDir, "._Ch 1.cbz").createNewFile()
            File(missingCoverDir, "Ch 10.cbz").createNewFile()
            File(missingCoverDir, "Ch 2.cbz").createNewFile()

            val extractedFor = mutableListOf<String>()
            val active = AtomicInteger(0)
            val maxActive = AtomicInteger(0)
            val mixedResults =
                LocalSource.browseLocalManga(
                    baseDirs = listOf(baseDir),
                    query = "",
                    modifiedAfter = 0L,
                    sortByDate = false,
                    ascending = true,
                    concurrency = 2,
                    extractCoverFromChapter = { chapterFile, manga ->
                        val current = active.incrementAndGet()
                        maxActive.accumulateAndGet(current, ::maxOf)
                        try {
                            synchronized(extractedFor) {
                                extractedFor += "${manga.url}:${chapterFile.name}"
                            }
                            LocalSource.writeCoverFile(baseDir, manga.url, byteArrayOf(9).inputStream())
                        } finally {
                            active.decrementAndGet()
                        }
                    },
                )
            assertEquals(listOf("Z Missing:Ch 2.cbz"), extractedFor)
            assertTrue(maxActive.get() <= 2)
            assertEquals(
                File(missingCoverDir, LocalSource.DEFAULT_COVER_NAME).absolutePath,
                mixedResults.last().thumbnail_url,
            )
        }

    @Test
    fun respectsNoXmlMarkerWhileStillReadingExplicitRootComicInfo() {
        val baseDir = tempFolder.newFolder("noxml-local")
        val skippedDir = File(baseDir, "Skipped").apply { mkdirs() }
        File(skippedDir, LocalSource.NO_XML_FILE).createNewFile()
        File(skippedDir, "Ch 1.cbz").createNewFile()

        val skippedReads = AtomicInteger(0)
        val original =
            SManga.create().apply {
                title = "Skipped"
                url = "Skipped"
            }
        val skippedResult =
            LocalSource.resolveMangaMetadata(
                baseDirs = listOf(baseDir),
                manga = original,
                readChapterComicInfo = {
                    skippedReads.incrementAndGet()
                    ComicInfo(series = "Should Not Load").toXml().toByteArray()
                },
            )
        assertEquals(0, skippedReads.get())
        assertEquals("Skipped", skippedResult.title)

        val explicitXml = ComicInfo(series = "Explicit Title", writer = "Root Author", language = "ja").toXml()
        File(skippedDir, COMIC_INFO_FILE).writeText(explicitXml)
        var capturedLang: String? = null
        val rootResult =
            LocalSource.resolveMangaMetadata(
                baseDirs = listOf(baseDir),
                manga = original,
                readChapterComicInfo = {
                    skippedReads.incrementAndGet()
                    null
                },
                onLanguage = { capturedLang = it },
            )
        assertEquals(0, skippedReads.get())
        assertEquals("Explicit Title", rootResult.title)
        assertEquals("Root Author", rootResult.author)
        assertEquals("ja", capturedLang)
        assertFalse(File(skippedDir, LocalSource.NO_XML_FILE).exists())

        val emptyMetaDir = File(baseDir, "NoMeta").apply { mkdirs() }
        File(emptyMetaDir, "Ch 1.cbz").createNewFile()
        val emptyMetaReads = AtomicInteger(0)
        val noMetaManga =
            SManga.create().apply {
                title = "NoMeta"
                url = "NoMeta"
            }
        LocalSource.resolveMangaMetadata(
            baseDirs = listOf(baseDir),
            manga = noMetaManga,
            readChapterComicInfo = {
                emptyMetaReads.incrementAndGet()
                null
            },
        )
        assertEquals(1, emptyMetaReads.get())
        assertTrue(File(emptyMetaDir, LocalSource.NO_XML_FILE).isFile)

        LocalSource.resolveMangaMetadata(
            baseDirs = listOf(baseDir),
            manga = noMetaManga,
            readChapterComicInfo = {
                emptyMetaReads.incrementAndGet()
                null
            },
        )
        assertEquals(1, emptyMetaReads.get())

        val archiveMetaDir = File(baseDir, "FromArchive").apply { mkdirs() }
        File(archiveMetaDir, "Ch 1.cbz").createNewFile()
        val archiveReads = AtomicInteger(0)
        val fromArchiveManga =
            SManga.create().apply {
                title = "FromArchive"
                url = "FromArchive"
            }
        val extracted =
            LocalSource.resolveMangaMetadata(
                baseDirs = listOf(baseDir),
                manga = fromArchiveManga,
                readChapterComicInfo = {
                    archiveReads.incrementAndGet()
                    ComicInfo(series = "Archive Series", language = "fr").toXml().toByteArray()
                },
            )
        assertEquals("Archive Series", extracted.title)
        assertTrue(File(archiveMetaDir, COMIC_INFO_FILE).isFile)
        assertEquals(1, archiveReads.get())

        val cached =
            LocalSource.resolveMangaMetadata(
                baseDirs = listOf(baseDir),
                manga = fromArchiveManga,
                readChapterComicInfo = {
                    archiveReads.incrementAndGet()
                    null
                },
            )
        assertEquals("Archive Series", cached.title)
        assertEquals(1, archiveReads.get())
    }

    @Test
    fun migratesLegacyJsonToComicInfoXmlAndRoundtrips() {
        val baseDir = tempFolder.newFolder("json-local")
        val seriesDir = File(baseDir, "LegacySeries").apply { mkdirs() }
        File(seriesDir, LocalSource.NO_XML_FILE).createNewFile()
        val legacyJson = File(seriesDir, "details.json")
        legacyJson.writeText(
            """
            {
              "title": "Berserk",
              "author": "Kentaro Miura",
              "artist": "Kentaro Miura",
              "description": "Dark fantasy",
              "genre": ["Action", "Adventure"],
              "status": 1,
              "lang": "en"
            }
            """.trimIndent(),
        )

        var firstLang: String? = null
        val inputManga =
            SManga.create().apply {
                title = "LegacySeries"
                url = "LegacySeries"
                thumbnail_url = "/tmp/cover.jpg"
            }
        val migrated =
            LocalSource.resolveMangaMetadata(
                baseDirs = listOf(baseDir),
                manga = inputManga,
                onLanguage = { firstLang = it },
            )
        assertEquals("Berserk", migrated.title)
        assertEquals("Kentaro Miura", migrated.author)
        assertEquals("Kentaro Miura", migrated.artist)
        assertEquals("Dark fantasy", migrated.description)
        assertEquals("Action, Adventure", migrated.genre)
        assertEquals(SManga.ONGOING, migrated.status)
        assertEquals("/tmp/cover.jpg", migrated.thumbnail_url)
        assertEquals("en", firstLang)

        val comicInfoFile = File(seriesDir, COMIC_INFO_FILE)
        assertTrue(comicInfoFile.isFile)
        assertFalse(legacyJson.exists())
        assertFalse(File(seriesDir, LocalSource.NO_XML_FILE).exists())

        val parsed = comicInfoFile.inputStream().use { ComicInfo.parse(it) }
        assertNotNull(parsed)
        assertEquals("Berserk", parsed!!.series)
        assertEquals("Kentaro Miura", parsed.writer)
        assertEquals("Kentaro Miura", parsed.penciller)
        assertEquals("Dark fantasy", parsed.summary)
        assertEquals("Action, Adventure", parsed.genre)
        assertEquals("Ongoing", parsed.publishingStatus)
        assertEquals("en", parsed.language)

        var secondLang: String? = null
        val secondRead =
            LocalSource.resolveMangaMetadata(
                baseDirs = listOf(baseDir),
                manga = inputManga,
                onLanguage = { secondLang = it },
            )
        assertEquals("Berserk", secondRead.title)
        assertEquals("Kentaro Miura", secondRead.author)
        assertEquals("Action, Adventure", secondRead.genre)
        assertEquals(SManga.ONGOING, secondRead.status)
        assertEquals("en", secondLang)
        assertEquals("en", LocalSource.resolveMangaLang(listOf(baseDir), "LegacySeries"))

        val corruptDir = File(baseDir, "Corrupt").apply { mkdirs() }
        val corruptJson = File(corruptDir, "details.json").apply { writeText("{not-json") }
        LocalSource.resolveMangaMetadata(
            baseDirs = listOf(baseDir),
            manga =
                SManga.create().apply {
                    title = "Corrupt"
                    url = "Corrupt"
                },
        )
        assertTrue(corruptJson.isFile)
        assertFalse(File(corruptDir, COMIC_INFO_FILE).exists())

        val bothDir = File(baseDir, "Both").apply { mkdirs() }
        File(bothDir, "details.json").writeText("""{"lang": "es"}""")
        File(bothDir, COMIC_INFO_FILE).writeText(ComicInfo(language = "de").toXml())
        assertEquals("de", LocalSource.resolveMangaLang(listOf(baseDir), "Both"))
    }

    @Test
    fun createsNoMediaFilesAndReusesExistingCoverName() {
        val baseDir = tempFolder.newFolder("nomedia-local")
        val notified = mutableListOf<File>()
        val cover =
            LocalSource.writeCoverFile(
                baseDir = baseDir,
                mangaDirName = "My Series",
                input = byteArrayOf(1, 2, 3).inputStream(),
                onNoMediaCreated = { notified += it },
            )
        val mangaDir = File(baseDir, "My Series")
        assertEquals(File(mangaDir, LocalSource.DEFAULT_COVER_NAME).absolutePath, cover.absolutePath)
        assertTrue(File(baseDir, DiskUtil.NOMEDIA_FILE).isFile)
        assertTrue(File(mangaDir, DiskUtil.NOMEDIA_FILE).isFile)
        assertEquals(setOf(baseDir.canonicalFile, mangaDir.canonicalFile), notified.map { it.canonicalFile }.toSet())

        val customDir = File(baseDir, "Custom Cover").apply { mkdirs() }
        val existing = File(customDir, "Cover.PNG").apply { writeBytes(byteArrayOf(0)) }
        notified.clear()
        val updated =
            LocalSource.writeCoverFile(
                baseDir = baseDir,
                mangaDirName = "Custom Cover",
                input = byteArrayOf(7, 8).inputStream(),
                onNoMediaCreated = { notified += it },
            )
        assertEquals(existing.canonicalFile, updated.canonicalFile)
        assertEquals(listOf(7.toByte(), 8.toByte()), existing.readBytes().toList())
        assertFalse(File(customDir, LocalSource.DEFAULT_COVER_NAME).exists())
        assertEquals(listOf(customDir.canonicalFile), notified.map { it.canonicalFile })
    }

    @Test
    fun writeComicInfoMetadataMergesExistingFieldsAndRemovesLegacyFiles() {
        val seriesDir = tempFolder.newFolder("update-series")
        File(seriesDir, COMIC_INFO_FILE).writeText(
            ComicInfo(
                series = "Old",
                language = "en",
                ageRating = "Teen",
                categories = "Reading",
                manga = "YesAndRightToLeft",
            ).toXml(),
        )
        File(seriesDir, LocalSource.NO_XML_FILE).createNewFile()
        File(seriesDir, "info.json").writeText("""{"title":"Old"}""")

        val updatedManga =
            SManga.create().apply {
                title = "New Title"
                author = "Author"
                artist = "Artist"
                description = "Summary"
                genre = "Action,  Comedy"
                status = SManga.COMPLETED
            }
        LocalSource.writeComicInfoMetadata(seriesDir, updatedManga, lang = "ja")

        assertFalse(File(seriesDir, LocalSource.NO_XML_FILE).exists())
        assertFalse(File(seriesDir, "info.json").exists())
        val parsed = File(seriesDir, COMIC_INFO_FILE).inputStream().use { ComicInfo.parse(it) }!!
        assertEquals("New Title", parsed.series)
        assertEquals("Author", parsed.writer)
        assertEquals("Artist", parsed.penciller)
        assertEquals("Summary", parsed.summary)
        assertEquals("Action, Comedy", parsed.genre)
        assertEquals("Completed", parsed.publishingStatus)
        assertEquals("ja", parsed.language)
        assertEquals("Teen", parsed.ageRating)
        assertEquals("Reading", parsed.categories)
        assertEquals("YesAndRightToLeft", parsed.manga)

        LocalSource.writeComicInfoMetadata(seriesDir, updatedManga, lang = "other")
        val clearedLang = File(seriesDir, COMIC_INFO_FILE).inputStream().use { ComicInfo.parse(it) }!!
        assertNull(clearedLang.language)
    }

    @Test
    fun rejectsPathTraversalAndPreventsZeroByteCoversOnWriteFailure() {
        val root = tempFolder.newFolder("traversal-root")
        val baseDir = File(root, "local").apply { mkdirs() }
        val outsideDir = File(root, "outside").apply { mkdirs() }
        File(outsideDir, "cover.jpg").writeBytes(byteArrayOf(1, 2, 3))
        File(outsideDir, "Ch 1.cbz").createNewFile()

        assertNull(LocalSource.resolveSafeChild(baseDir, ""))
        assertNull(LocalSource.resolveSafeChild(baseDir, "   "))
        assertNull(LocalSource.resolveSafeChild(baseDir, "."))
        assertNull(LocalSource.resolveSafeChild(baseDir, ".."))
        assertNull(LocalSource.resolveSafeChild(baseDir, "../outside"))
        assertNull(LocalSource.resolveSafeChild(baseDir, "series/../../outside"))
        assertNull(LocalSource.resolveSafeChild(baseDir, "series\u0000bad"))
        assertEquals(File(baseDir, "Series/Ch 1.cbz").canonicalFile, LocalSource.resolveSafeChild(baseDir, "Series/Ch 1.cbz"))

        assertNull(LocalSource.findCoverFile(listOf(baseDir), "../outside"))
        assertEquals(emptyList<File>(), LocalSource.listChapterFiles(listOf(baseDir), "../outside"))

        try {
            LocalSource.writeCoverFile(baseDir, "../outside", byteArrayOf(1).inputStream())
            fail("Expected IOException for traversal cover write")
        } catch (_: IOException) {
        }

        val seriesDir = File(baseDir, "SafeSeries").apply { mkdirs() }
        val failingStream =
            object : InputStream() {
                override fun read(): Int = throw IOException("Read interrupted")
            }
        try {
            LocalSource.writeCoverFile(baseDir, "SafeSeries", failingStream)
            fail("Expected IOException for failing cover stream")
        } catch (_: IOException) {
        }
        assertFalse(File(seriesDir, LocalSource.DEFAULT_COVER_NAME).exists())
        assertTrue(seriesDir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })

        try {
            LocalSource.writeCoverFile(baseDir, "SafeSeries", ByteArray(0).inputStream())
            fail("Expected IOException for empty cover stream")
        } catch (_: IOException) {
        }
        assertFalse(File(seriesDir, LocalSource.DEFAULT_COVER_NAME).exists())
    }

    @Test
    fun loadsChaptersInSinglePassAcrossSingleAndSplitArchivesWithBoundedConcurrency() =
        runBlocking {
            val seriesDir = tempFolder.newFolder("parallel-chapters")
            val ch1 = File(seriesDir, "Vol 01.cbz")
            ZipOutputStream(FileOutputStream(ch1)).use { zos ->
                writeStoredZipEntry(zos, "Ch 001/001.jpg", byteArrayOf(1, 2, 3))
                writeStoredZipEntry(zos, "Ch 002/001.avif", byteArrayOf(4, 5, 6))
                writeStoredZipEntry(
                    zos,
                    COMIC_INFO_FILE,
                    ComicInfo(translator = "Volume Group", year = 2024, month = 6, day = 1).toXml().toByteArray(),
                )
            }
            val singleArchives =
                (3..12).map { num ->
                    File(seriesDir, "Chapter %02d.cbz".format(num)).also { file ->
                        ZipOutputStream(FileOutputStream(file)).use { zos ->
                            writeStoredZipEntry(zos, "001.jxl", byteArrayOf(7, 8))
                            writeStoredZipEntry(
                                zos,
                                COMIC_INFO_FILE,
                                ComicInfo(title = "Ep $num", number = num.toString(), translator = "Team $num").toXml().toByteArray(),
                            )
                        }
                    }
                }

            val manga =
                SManga.create().apply {
                    title = "Parallel Series"
                    url = "Parallel Series"
                }
            val orderedFiles = (listOf(ch1) + singleArchives).sortedByDescending { it.name }
            val chapters =
                LocalSource.loadChaptersFromFiles(
                    manga = manga,
                    orderedFiles = orderedFiles,
                    splitTankobon = true,
                    concurrency = 4,
                    passphrasesFor = { emptyList() },
                )

            assertEquals(12, chapters.size)
            val splitCh1 = chapters.first { it.url == "Parallel Series/Vol 01.cbz/Ch 001" }
            val splitCh2 = chapters.first { it.url == "Parallel Series/Vol 01.cbz/Ch 002" }
            assertEquals("Ch 001", splitCh1.name)
            assertEquals("Volume Group", splitCh1.scanlator)
            assertEquals("Ch 002", splitCh2.name)
            assertEquals("Volume Group", splitCh2.scanlator)

            val ep12 = chapters.first { it.url == "Parallel Series/Chapter 12.cbz" }
            assertEquals("Ep 12", ep12.name)
            assertEquals(12f, ep12.chapter_number, 0f)
            assertEquals("Team 12", ep12.scanlator)
        }

    private fun writeStoredZipEntry(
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
