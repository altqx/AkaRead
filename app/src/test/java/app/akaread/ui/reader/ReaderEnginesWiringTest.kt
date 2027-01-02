package app.akaread.ui.reader

import app.akaread.core.common.Clock
import app.akaread.data.ocr.NormalizedRect
import app.akaread.data.ocr.OcrBackend
import app.akaread.data.ocr.OcrPageResult
import app.akaread.data.ocr.OcrTextBlock
import app.akaread.data.ocr.PopupRect
import app.akaread.data.ocr.SrsRating
import app.akaread.data.ocr.SrsVocabBuilder
import app.akaread.data.ocr.YomitanDictionaryStore
import app.akaread.data.preference.InMemoryPreferenceStore
import app.akaread.ui.reader.ocr.ReaderOcrCoordinator
import app.akaread.ui.reader.viewer.GuidedViewConfig
import app.akaread.ui.reader.viewer.GuidedViewController
import app.akaread.ui.reader.viewer.PanelReadingDirection
import app.akaread.ui.reader.viewer.PanelRect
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
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ReaderEnginesWiringTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun guidedViewControllerDetectsStepsPanelsUpdatesMaskAndResets() {
        val width = 200
        val height = 240
        val pixels = IntArray(width * height) { 0xFFFFFFFF.toInt() }
        val topLeft = PanelRect(10, 10, 90, 110)
        val topRight = PanelRect(110, 10, 190, 110)
        val bottomLeft = PanelRect(10, 130, 90, 230)
        val bottomRight = PanelRect(110, 130, 190, 230)
        listOf(topLeft, topRight, bottomLeft, bottomRight).forEach { rect ->
            fillRect(pixels, width, rect, 0xFF181818.toInt())
        }

        val controller = GuidedViewController()
        val rtlState =
            controller.analyzePixels(
                pageIndex = 3,
                argbPixels = pixels,
                width = width,
                height = height,
                config = GuidedViewConfig(readingDirection = PanelReadingDirection.RTL),
            )

        assertEquals(3, rtlState.pageIndex)
        assertEquals(listOf(topRight, topLeft, bottomRight, bottomLeft), rtlState.panels)
        assertEquals(topRight, rtlState.activePanel)
        assertFalse(rtlState.hasPreviousPanel)
        assertTrue(rtlState.hasNextPanel)
        assertNull(controller.previousPanel())

        val firstMask = controller.currentMask()
        assertNotNull(firstMask)
        assertEquals(topRight, firstMask!!.activePanel)
        assertEquals(width.toLong() * height.toLong(), firstMask.activePanel.area + firstMask.maskRegions.sumOf { it.area })

        assertEquals(topLeft, controller.nextPanel())
        assertEquals(bottomRight, controller.nextPanel())
        assertEquals(bottomLeft, controller.nextPanel())
        assertNull(controller.nextPanel())
        assertEquals(bottomLeft, controller.current.activePanel)

        assertEquals(bottomRight, controller.previousPanel())
        assertEquals(bottomRight, controller.currentMask()?.activePanel)

        val ltrState = controller.setReadingDirection(PanelReadingDirection.LTR)
        assertEquals(listOf(topLeft, topRight, bottomLeft, bottomRight), ltrState.panels)
        assertEquals(0, ltrState.currentPanelIndex)
        assertEquals(topLeft, ltrState.activePanel)

        controller.reset()
        assertFalse(controller.current.hasPanels)
        assertNull(controller.currentMask())
        assertNull(controller.nextPanel())
    }

    @Test
    fun ocrCoordinatorLoadsMokuroSidecarLooksUpYomitanSearchesChapterAndExportsSrs() =
        runBlocking {
            val chapterDir = tempFolder.newFolder("chapter_01")
            val sidecarFile = File(chapterDir.parentFile, "chapter_01.mokuro")
            sidecarFile.writeText(
                """
                {
                  "version": "0.1.6",
                  "title": "Sample Manga",
                  "volume": "Vol. 1",
                  "pages": [
                    {
                      "img_path": "001.jpg",
                      "img_width": 1000,
                      "img_height": 1000,
                      "blocks": [
                        {
                          "box": [100, 100, 400, 300],
                          "lines": ["食べていた", "パン"],
                          "vertical": true,
                          "font_size": 24
                        }
                      ]
                    }
                  ]
                }
                """.trimIndent(),
                Charsets.UTF_8,
            )

            val dictionaryStore = YomitanDictionaryStore()
            val zipBytes =
                buildZipBytes(
                    mapOf(
                        "index.json" to """{"title":"JMdict Test","format":3,"revision":"2026-01"}""",
                        "term_bank_1.json" to
                            """
                            [
                              ["食べる", "たべる", "v1 vt", "v1", 100, ["to eat"], 1, ""],
                              ["冒険", "ぼうけん", "n", "", 95, ["adventure"], 2, ""]
                            ]
                            """.trimIndent(),
                    ),
                )
            dictionaryStore.importZipStream(ByteArrayInputStream(zipBytes))

            val fallbackBackend =
                object : OcrBackend {
                    override val name: String = "fake_owocr"

                    override suspend fun recognizePage(
                        pageIndex: Int,
                        imageBytes: ByteArray?,
                        pageKey: String?,
                    ): OcrPageResult =
                        if (pageIndex == 1) {
                            OcrPageResult(
                                pageIndex = 1,
                                blocks =
                                    listOf(
                                        OcrTextBlock(
                                            text = "冒険が始まる",
                                            lines = listOf("冒険が始まる"),
                                            bounds = NormalizedRect(0.2f, 0.2f, 0.6f, 0.4f),
                                        ),
                                    ),
                                backendName = name,
                            )
                        } else {
                            throw IOException("Simulated backend error")
                        }
                }

            val fixedClock = Clock { 1_700_000_000_000L }
            val srsBuilder = SrsVocabBuilder(preferenceStore = InMemoryPreferenceStore(), clock = fixedClock)
            val coordinator =
                ReaderOcrCoordinator(
                    yomitanDictionaryStore = dictionaryStore,
                    owOcrHttpBackend = fallbackBackend,
                    srsVocabBuilder = srsBuilder,
                )

            val doc = coordinator.loadLocalChapterSidecar(chapterDir)
            assertNotNull(doc)
            assertEquals("Sample Manga", doc!!.title)
            assertTrue(coordinator.state.value.hasMokuroSidecar)

            val hit =
                coordinator.hitTestAndLookup(
                    pageIndex = 0,
                    normalizedX = 0.25f,
                    normalizedY = 0.20f,
                    pageKey = "001.jpg",
                    viewportWidth = 1000f,
                    viewportHeight = 1400f,
                )
            assertNotNull(hit)
            assertEquals("食べていたパン", hit!!.matchedText)
            assertNotNull(hit.dictionaryLookup)
            assertEquals("食べていた", hit.dictionaryLookup!!.matchedSurface)
            assertEquals("食べる", hit.dictionaryLookup!!.dictionaryForm)
            assertTrue(hit.deinflectionCandidates.contains("食べる"))

            val wordRect = PopupRect(100f, 140f, 400f, 420f)
            assertNotNull(hit.popupRect)
            assertFalse(hit.popupRect!!.overlaps(wordRect))

            val fallbackPage = coordinator.recognizePage(pageIndex = 1, imageBytes = byteArrayOf(1, 2, 3))
            assertEquals(1, fallbackPage.blocks.size)
            assertEquals("fake_owocr", fallbackPage.backendName)

            val resilientPage = coordinator.recognizePage(pageIndex = 2, imageBytes = byteArrayOf(4, 5, 6))
            assertTrue(resilientPage.blocks.isEmpty())

            val matches = coordinator.searchChapter("冒険")
            assertEquals(1, matches.size)
            assertEquals(1, matches.first().pageIndex)

            val card = coordinator.addSrsCardFromLookup(hit, seriesTitle = "Sample Manga", chapterName = "Ch. 1")
            assertNotNull(card)
            assertEquals("食べる", card!!.term)
            assertEquals("たべる", card.reading)
            assertEquals("to eat", card.meaning)

            val reviewed = coordinator.reviewSrsCard(card.id, SrsRating.GOOD)
            assertNotNull(reviewed)
            assertEquals(1, reviewed!!.repetitions)
            assertEquals(1, reviewed.intervalDays)

            val ankiTsv = coordinator.exportAnkiTsv()
            val tsvColumns = ankiTsv.split("\t")
            assertEquals(7, tsvColumns.size)
            assertEquals("食べる", tsvColumns[0])
            assertEquals("たべる", tsvColumns[1])
            assertEquals("to eat", tsvColumns[2])
            assertEquals("akaread Sample_Manga", tsvColumns[6])

            val csv = coordinator.exportCsv()
            assertTrue(csv.startsWith("term,reading,meaning,sentence,series,chapter,interval_days,ease_factor,repetitions,next_review_ms\n"))
            assertTrue(csv.contains("食べる,たべる,to eat"))

            coordinator.destroy()
            assertFalse(coordinator.state.value.hasMokuroSidecar)
            assertEquals(0, coordinator.state.value.indexedPageCount)
            assertTrue(coordinator.searchChapter("冒険").isEmpty())
        }

    @Test
    fun guidedViewGenerationGateRejectsStaleAndCancelledCompletionsAndComputesAspectFitBounds() {
        val width = 200
        val height = 240
        val page1Pixels = IntArray(width * height) { 0xFFFFFFFF.toInt() }
        val page1TopLeft = PanelRect(10, 10, 90, 110)
        val page1TopRight = PanelRect(110, 10, 190, 110)
        listOf(page1TopLeft, page1TopRight).forEach { rect ->
            fillRect(page1Pixels, width, rect, 0xFF181818.toInt())
        }

        val page2Pixels = IntArray(width * height) { 0xFFFFFFFF.toInt() }
        val page2Top = PanelRect(20, 10, 180, 100)
        val page2Bottom = PanelRect(20, 130, 180, 220)
        listOf(page2Top, page2Bottom).forEach { rect ->
            fillRect(page2Pixels, width, rect, 0xFF181818.toInt())
        }

        val gate = GuidedViewGenerationGate()
        val gen1 = gate.beginGeneration()
        val candidate1 = GuidedViewController()
        val state1 =
            candidate1.analyzePixels(
                pageIndex = 1,
                argbPixels = page1Pixels,
                width = width,
                height = height,
                config = GuidedViewConfig(readingDirection = PanelReadingDirection.RTL),
            )

        assertTrue(gate.publishIfCurrent(gen1, isCoroutineActive = true, candidate1, state1))
        assertEquals(1, gate.state.value.pageIndex)
        assertEquals(page1TopRight, gate.state.value.activePanel)
        assertNotNull(gate.state.value.activeMask)

        val gen2 = gate.beginGeneration()
        assertTrue(gen2 > gen1)
        assertEquals(-1, gate.state.value.pageIndex)
        assertFalse(gate.state.value.hasPanels)
        assertNull(gate.state.value.activeMask)
        assertNull(gate.nextPanel())

        assertFalse(gate.publishIfCurrent(gen1, isCoroutineActive = true, candidate1, state1))
        assertFalse(gate.state.value.hasPanels)
        assertNull(gate.state.value.activeMask)

        val candidate2 = GuidedViewController()
        val state2 =
            candidate2.analyzePixels(
                pageIndex = 2,
                argbPixels = page2Pixels,
                width = width,
                height = height,
                config = GuidedViewConfig(readingDirection = PanelReadingDirection.RTL),
            )
        assertFalse(gate.publishIfCurrent(gen2, isCoroutineActive = false, candidate2, state2))
        assertFalse(gate.state.value.hasPanels)
        assertNull(gate.state.value.activeMask)

        assertTrue(gate.publishIfCurrent(gen2, isCoroutineActive = true, candidate2, state2))
        assertEquals(2, gate.state.value.pageIndex)
        assertEquals(page2Top, gate.state.value.activePanel)
        assertEquals(page2Bottom, gate.nextPanel())
        assertEquals(page2Bottom, gate.state.value.activePanel)
        assertEquals(page2Top, gate.previousPanel())

        val genAfterReset = gate.reset()
        assertTrue(genAfterReset > gen2)
        assertFalse(gate.state.value.hasPanels)
        assertNull(gate.state.value.activeMask)
        assertFalse(gate.publishIfCurrent(gen2, isCoroutineActive = true, candidate2, state2))

        val portraitFit = computeAspectFitContentRect(viewWidth = 1000f, viewHeight = 2000f, pageWidth = 800, pageHeight = 1000)
        assertNotNull(portraitFit)
        assertEquals(0f, portraitFit!!.left, 0.01f)
        assertEquals(375f, portraitFit.top, 0.01f)
        assertEquals(1000f, portraitFit.right, 0.01f)
        assertEquals(1625f, portraitFit.bottom, 0.01f)

        val landscapeFit = computeAspectFitContentRect(viewWidth = 2000f, viewHeight = 1000f, pageWidth = 800, pageHeight = 1000)
        assertNotNull(landscapeFit)
        assertEquals(600f, landscapeFit!!.left, 0.01f)
        assertEquals(0f, landscapeFit.top, 0.01f)
        assertEquals(1400f, landscapeFit.right, 0.01f)
        assertEquals(1000f, landscapeFit.bottom, 0.01f)
    }

    @Test
    fun persistedYomitanDictionariesReloadAcrossFreshStoreAndDeleteOnClear() {
        val dictDir = tempFolder.newFolder(ReaderOcrCoordinator.YOMITAN_DICTIONARIES_DIR)
        val zipBytes =
            buildZipBytes(
                mapOf(
                    "index.json" to """{"title":"JMdict Persistent","format":3,"revision":"2026-02"}""",
                    "term_bank_1.json" to
                        """
                        [
                          ["食べる", "たべる", "v1 vt", "v1", 100, ["to eat"], 1, ""]
                        ]
                        """.trimIndent(),
                ),
            )

        val initialStore = YomitanDictionaryStore()
        val importedMeta =
            ReaderOcrCoordinator.persistAndImportZip(
                directory = dictDir,
                store = initialStore,
                input = ByteArrayInputStream(zipBytes),
            )
        assertEquals("JMdict Persistent", importedMeta.title)
        assertEquals(1, initialStore.loadedDictionaries.size)
        val persistedFiles = dictDir.listFiles { file -> file.isFile && file.extension == "zip" }.orEmpty()
        assertEquals(1, persistedFiles.size)

        val restartedStore = YomitanDictionaryStore()
        assertTrue(restartedStore.loadedDictionaries.isEmpty())
        val restartedCoordinator =
            ReaderOcrCoordinator(
                yomitanDictionaryStore = restartedStore,
                owOcrHttpBackend = null,
                srsVocabBuilder = SrsVocabBuilder(preferenceStore = InMemoryPreferenceStore()),
                persistedDictionariesDir = dictDir,
            )
        assertEquals(1, restartedStore.loadedDictionaries.size)
        assertEquals(1, restartedCoordinator.state.value.loadedDictionaryCount)

        val lookup =
            restartedCoordinator.lookupText(
                pageIndex = 0,
                text = "食べていた",
                blockBounds = NormalizedRect(0.1f, 0.1f, 0.4f, 0.3f),
            )
        assertNotNull(lookup.dictionaryLookup)
        assertEquals("食べる", lookup.dictionaryLookup!!.dictionaryForm)

        restartedCoordinator.clearDictionaries(dictDir)
        assertTrue(restartedStore.loadedDictionaries.isEmpty())
        assertEquals(0, restartedCoordinator.state.value.loadedDictionaryCount)
        assertTrue(dictDir.listFiles { file -> file.isFile && file.extension == "zip" }.orEmpty().isEmpty())

        val postClearStore = YomitanDictionaryStore()
        val reloadedCount = ReaderOcrCoordinator.reloadPersistedDictionaries(dictDir, postClearStore)
        assertEquals(0, reloadedCount)
        assertTrue(postClearStore.loadedDictionaries.isEmpty())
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
