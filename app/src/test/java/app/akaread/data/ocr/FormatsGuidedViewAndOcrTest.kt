package app.akaread.data.ocr

import app.akaread.data.database.models.Chapter
import app.akaread.ui.reader.loader.PdfPageLoader
import app.akaread.ui.reader.viewer.GuidedViewConfig
import app.akaread.ui.reader.viewer.GuidedViewPanelDetector
import app.akaread.ui.reader.viewer.PanelReadingDirection
import app.akaread.ui.reader.viewer.PanelRect
import app.akaread.ui.reader.viewer.SmartGutterSplitter
import app.akaread.ui.reader.viewer.webtoon.createSmartStripPlan
import app.akaread.util.chapter.VolumeGroupingEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FormatsGuidedViewAndOcrTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parsesVolumesGroupsIntoOrderedSectionsAndComputesCompletedVolumeCount() {
        assertEquals(1, VolumeGroupingEngine.parseVolumeNumber("Vol. 1 Ch. 3"))
        assertEquals(2, VolumeGroupingEngine.parseVolumeNumber("Series v02 - Ch. 10"))
        assertEquals(12, VolumeGroupingEngine.parseVolumeNumber("Volume 12"))
        assertEquals(3, VolumeGroupingEngine.parseVolumeNumber("Tome 3 - Episode 9"))
        assertEquals(1, VolumeGroupingEngine.parseVolumeNumber("第1巻 第5話"))
        assertEquals(2, VolumeGroupingEngine.parseVolumeNumber("第２巻"))
        assertNull(VolumeGroupingEngine.parseVolumeNumber("Ch. 10 - The Beginning"))
        assertNull(VolumeGroupingEngine.parseVolumeNumber("Chapter 42"))
        assertEquals(7, VolumeGroupingEngine.parseVolumeNumber("Chapter 42", explicitVolume = 7))

        val chapters =
            listOf(
                chapter("Vol. 2 Ch. 4", read = true),
                chapter("Vol. 1 Ch. 1", read = true),
                chapter("Vol. 1 Ch. 2", read = true),
                chapter("Vol. 2 Ch. 5", read = true),
                chapter("Vol. 3 Ch. 6", read = true),
                chapter("Vol. 3 Ch. 7", read = false),
                chapter("Ch. 99 Extra", read = false),
            )

        val sections = VolumeGroupingEngine.groupChapters(chapters, ascending = true)
        assertEquals(listOf(1, 2, 3, null), sections.map { it.volumeNumber })
        assertEquals(2, sections[0].totalCount)
        assertTrue(sections[0].isFullyRead)
        assertTrue(sections[1].isFullyRead)
        assertFalse(sections[2].isFullyRead)
        assertEquals(1, sections[2].unreadCount)
        assertEquals("Ungrouped", sections[3].label)

        val progress = VolumeGroupingEngine.computeTrackerProgress(chapters)
        assertEquals(2, progress.highestCompletedVolume)
        assertEquals(listOf(1, 2), progress.completedVolumes)
        assertEquals(3, progress.totalVolumes)
        assertEquals(2, VolumeGroupingEngine.computeHighestCompletedVolume(chapters))
    }

    @Test
    fun computesPdfRenderDimensionsWithinScaleAndMaxDimensionCap() {
        assertEquals(1224 to 1584, PdfPageLoader.computeRenderDimensions(612, 792, scale = 2.0f, maxDimensionPx = 2560))
        assertEquals(1978 to 2560, PdfPageLoader.computeRenderDimensions(612, 792, scale = 4.0f, maxDimensionPx = 2560))
        assertEquals(2048 to 1024, PdfPageLoader.computeRenderDimensions(2000, 1000, scale = 2.0f, maxDimensionPx = 2048))
    }

    @Test
    fun detectsFourPanelsInSyntheticPageSortsRtlVsLtrAndBuildsEinkMask() {
        val width = 200
        val height = 240
        val white = 0xFFFFFFFF.toInt()
        val darkPanel = 0xFF202020.toInt()
        val pixels = IntArray(width * height) { white }

        val topLeft = PanelRect(10, 10, 90, 110)
        val topRight = PanelRect(110, 10, 190, 110)
        val bottomLeft = PanelRect(10, 130, 90, 230)
        val bottomRight = PanelRect(110, 130, 190, 230)
        listOf(topLeft, topRight, bottomLeft, bottomRight).forEach { rect ->
            fillRect(pixels, width, rect, darkPanel)
        }
        fillRect(pixels, width, PanelRect(98, 2, 101, 4), darkPanel)

        val rtlPanels =
            GuidedViewPanelDetector.detectPanels(
                argbPixels = pixels,
                width = width,
                height = height,
                config = GuidedViewConfig(readingDirection = PanelReadingDirection.RTL),
            )
        assertEquals(listOf(topRight, topLeft, bottomRight, bottomLeft), rtlPanels)

        val ltrPanels =
            GuidedViewPanelDetector.detectPanels(
                argbPixels = pixels,
                width = width,
                height = height,
                config = GuidedViewConfig(readingDirection = PanelReadingDirection.LTR),
            )
        assertEquals(listOf(topLeft, topRight, bottomLeft, bottomRight), ltrPanels)

        val mask = GuidedViewPanelDetector.buildEinkPanelMask(topRight, pageWidth = width, pageHeight = height)
        assertEquals(topRight, mask.activePanel)
        assertEquals(4, mask.maskRegions.size)
        val coveredArea = mask.activePanel.area + mask.maskRegions.sumOf { it.area }
        assertEquals(width.toLong() * height.toLong(), coveredArea)
    }

    @Test
    fun smartGutterSplitterPicksLowVarianceWhitespaceGutterOverArtwork() {
        val width = 60
        val height = 600
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val isGutter = y in 260..289
            for (x in 0 until width) {
                pixels[y * width + x] =
                    if (isGutter) {
                        0xFFFFFFFF.toInt()
                    } else if ((x + y) % 2 == 0) {
                        0xFF101010.toInt()
                    } else {
                        0xFFE0E0E0.toInt()
                    }
            }
        }

        val energies = SmartGutterSplitter.computeRowEnergies(pixels, width, height)
        assertEquals(0f, energies[275], 0.001f)
        assertTrue(energies[200] > 1000f)

        val plan =
            createSmartStripPlan(
                width = width,
                height = height,
                targetWidth = width,
                rowEnergies = energies,
                maxStripHeight = 320,
                searchWindowPx = 100,
            )
        assertEquals(2, plan.slices.size)
        assertTrue("Expected split inside whitespace gutter 260..289, got ${plan.slices[0].bottom}", plan.slices[0].bottom in 261..288)
        assertEquals(plan.slices[0].bottom, plan.slices[1].top)
        assertEquals(height, plan.slices.last().bottom)
    }

    @Test
    fun parsesMokuroSidecarHitTestsCoordinatesAndSearchesAcrossChapter() =
        runBlocking {
            val mokuroJson =
                """
                {
                  "version": "0.1.6",
                  "title": "Demo Manga",
                  "volume": "Vol. 1",
                  "pages": [
                    {
                      "img_path": "001.jpg",
                      "img_width": 1000,
                      "img_height": 1000,
                      "blocks": [
                        {
                          "box": [100, 100, 500, 500],
                          "lines": ["大きい", "吹き出し"],
                          "vertical": true,
                          "font_size": 24
                        },
                        {
                          "box": [200, 200, 300, 300],
                          "lines": ["冒険", "開始"],
                          "vertical": true,
                          "font_size": 20
                        }
                      ]
                    }
                  ]
                }
                """.trimIndent()

            val parser = MokuroSidecarParser()
            val document = parser.parse(mokuroJson)
            assertEquals("Demo Manga", document.title)
            assertEquals(1, document.pages.size)

            val innerHit = parser.hitTest(document.pages[0], normalizedX = 0.25f, normalizedY = 0.25f)
            assertNotNull(innerHit)
            assertEquals("冒険開始", innerHit!!.joinedText)

            val outerHit = parser.hitTest(document.pages[0], normalizedX = 0.45f, normalizedY = 0.45f)
            assertNotNull(outerHit)
            assertEquals("大きい吹き出し", outerHit!!.joinedText)

            assertNull(parser.hitTest(document.pages[0], normalizedX = 0.9f, normalizedY = 0.9f))

            val owOcrParsed =
                OwOcrHttpBackend.parseResponse(
                    pageIndex = 1,
                    responseBody =
                        """
                        {
                          "img_width": 800,
                          "img_height": 1200,
                          "blocks": [
                            { "text": "次の冒険へ", "box": [80, 120, 400, 360], "vertical": true }
                          ]
                        }
                        """.trimIndent(),
                )
            assertEquals(OwOcrHttpBackend.BACKEND_NAME, owOcrParsed.backendName)
            assertEquals(1, owOcrParsed.blocks.size)
            assertEquals("次の冒険へ", owOcrParsed.blocks[0].text)
            assertEquals(0.1f, owOcrParsed.blocks[0].bounds.left, 0.001f)

            val engine = BubbleOcrEngine(listOf(MokuroOcrBackend(document)))
            val page0Result = engine.recognizePage(pageIndex = 0, pageKey = "001.jpg")
            assertEquals(MokuroOcrBackend.BACKEND_NAME, page0Result.backendName)
            assertEquals(2, page0Result.blocks.size)

            val searchIndex = ChapterOcrSearchIndex()
            searchIndex.indexPage(page0Result)
            searchIndex.indexPage(owOcrParsed)
            assertEquals(2, searchIndex.indexedPageCount)

            val matches = searchIndex.search("冒険")
            assertEquals(2, matches.size)
            assertEquals(0, matches[0].pageIndex)
            assertEquals(1, matches[1].pageIndex)
            assertEquals(2, matches[1].matchStart)
        }

    @Test
    fun importsYomitanZipLooksUpInflectedTermsAndAvoidsWordRectForPopup() {
        val zipBytes =
            buildZipBytes(
                mapOf(
                    "index.json" to """{"title":"JMdict Mini","format":3,"revision":"2026-01"}""",
                    "term_bank_1.json" to
                        """
                        [
                          ["食べる", "たべる", "v1 vt", "v1", 100, ["to eat"], 1, ""],
                          ["走る", "はしる", "v5r", "v5", 90, ["to run"], 2, ""],
                          ["図書館", "としょかん", "n", "", 95, ["library"], 3, ""]
                        ]
                        """.trimIndent(),
                ),
            )

        val store = YomitanDictionaryStore()
        val meta = store.importZipStream(ByteArrayInputStream(zipBytes))
        assertEquals("JMdict Mini", meta.title)
        assertEquals(3, store.termCount)

        store.importZipStream(ByteArrayInputStream(zipBytes))
        assertEquals(1, store.loadedDictionaries.size)
        assertEquals(3, store.termCount)

        val direct = store.lookupLongestPrefix("図書館に行く")
        assertNotNull(direct)
        assertEquals("図書館", direct!!.matchedSurface)
        assertEquals("図書館", direct.dictionaryForm)
        assertEquals(listOf("library"), direct.entries.first().glossary)

        val inflectedIchidan = store.lookupLongestPrefix("食べていたパン")
        assertNotNull(inflectedIchidan)
        assertEquals("食べていた", inflectedIchidan!!.matchedSurface)
        assertEquals("食べる", inflectedIchidan.dictionaryForm)

        val inflectedGodan = store.lookupLongestPrefix("走った！")
        assertNotNull(inflectedGodan)
        assertEquals("走った", inflectedGodan!!.matchedSurface)
        assertEquals("走る", inflectedGodan.dictionaryForm)

        val wordNearTop = PopupRect(left = 200f, top = 40f, right = 360f, bottom = 90f)
        val belowPopup =
            YomitanDictionaryStore.computePopupRect(
                wordRect = wordNearTop,
                popupWidth = 300f,
                popupHeight = 160f,
                viewportWidth = 800f,
                viewportHeight = 1200f,
            )
        assertFalse(belowPopup.overlaps(wordNearTop))
        assertTrue(belowPopup.top >= wordNearTop.bottom)

        val wordNearBottom = PopupRect(left = 200f, top = 1100f, right = 360f, bottom = 1160f)
        val abovePopup =
            YomitanDictionaryStore.computePopupRect(
                wordRect = wordNearBottom,
                popupWidth = 300f,
                popupHeight = 160f,
                viewportWidth = 800f,
                viewportHeight = 1200f,
            )
        assertFalse(abovePopup.overlaps(wordNearBottom))
        assertTrue(abovePopup.bottom <= wordNearBottom.top)
    }

    @Test
    fun schedulesSm2SrsReviewsAndExportsAnkiTsvAndCsv() {
        val baseTime = 1_700_000_000_000L
        val card0 =
            SrsCard(
                id = "c1",
                term = "冒険",
                reading = "ぼうけん",
                meaning = "adventure, quest",
                sentence = "新しい\t冒険が始まる\n今日",
                seriesTitle = "One Piece",
                chapterName = "Vol. 1 Ch. 1",
                createdAtMs = baseTime,
                nextReviewAtMs = baseTime,
            )

        val afterGood1 = SrsVocabBuilder.scheduleReview(card0, SrsRating.GOOD, nowMs = baseTime)
        assertEquals(1, afterGood1.repetitions)
        assertEquals(1, afterGood1.intervalDays)
        assertEquals(baseTime + SrsVocabBuilder.MILLIS_PER_DAY, afterGood1.nextReviewAtMs)

        val afterGood2 = SrsVocabBuilder.scheduleReview(afterGood1, SrsRating.GOOD, nowMs = baseTime)
        assertEquals(2, afterGood2.repetitions)
        assertEquals(6, afterGood2.intervalDays)

        val afterEasy3 = SrsVocabBuilder.scheduleReview(afterGood2, SrsRating.EASY, nowMs = baseTime)
        assertEquals(3, afterEasy3.repetitions)
        assertTrue(afterEasy3.intervalDays > 15)
        assertEquals(2.65, afterEasy3.easeFactor, 0.001)

        val afterAgain = SrsVocabBuilder.scheduleReview(afterEasy3, SrsRating.AGAIN, nowMs = baseTime)
        assertEquals(0, afterAgain.repetitions)
        assertEquals(1, afterAgain.intervalDays)
        assertEquals(2.45, afterAgain.easeFactor, 0.001)

        var floored = card0.copy(easeFactor = 1.35)
        floored = SrsVocabBuilder.scheduleReview(floored, SrsRating.AGAIN, nowMs = baseTime)
        assertEquals(SrsCard.MIN_EASE_FACTOR, floored.easeFactor, 0.001)

        val tsv = SrsVocabBuilder.exportAnkiTsv(listOf(afterGood2))
        val cols = tsv.split("\t")
        assertEquals(7, cols.size)
        assertEquals("冒険", cols[0])
        assertEquals("ぼうけん", cols[1])
        assertEquals("新しい 冒険が始まる 今日", cols[3])
        assertEquals("akaread One_Piece", cols[6])

        val csv = SrsVocabBuilder.exportCsv(listOf(afterGood2))
        assertTrue(csv.startsWith("term,reading,meaning,sentence,series,chapter,interval_days,ease_factor,repetitions,next_review_ms\n"))
        assertTrue(csv.contains("\"adventure, quest\""))
        assertTrue(csv.contains("\"新しい\t冒険が始まる\n今日\""))
    }

    private fun chapter(
        name: String,
        read: Boolean,
    ): Chapter =
        Chapter.create().apply {
            this.name = name
            this.read = read
        }

    private fun fillRect(
        pixels: IntArray,
        stride: Int,
        rect: PanelRect,
        color: Int,
    ) {
        for (y in rect.top until rect.bottom) {
            val row = y * stride
            for (x in rect.left until rect.right) {
                pixels[row + x] = color
            }
        }
    }

    private fun buildZipBytes(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
