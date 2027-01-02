package app.akaread.ui.reader.ocr

import android.content.Context
import app.akaread.data.ocr.BubbleOcrEngine
import app.akaread.data.ocr.ChapterOcrSearchIndex
import app.akaread.data.ocr.MokuroDocument
import app.akaread.data.ocr.MokuroOcrBackend
import app.akaread.data.ocr.MokuroPage
import app.akaread.data.ocr.MokuroSidecarParser
import app.akaread.data.ocr.NormalizedRect
import app.akaread.data.ocr.OcrBackend
import app.akaread.data.ocr.OcrPageResult
import app.akaread.data.ocr.OcrSearchMatch
import app.akaread.data.ocr.OcrTextBlock
import app.akaread.data.ocr.PopupRect
import app.akaread.data.ocr.SrsCard
import app.akaread.data.ocr.SrsRating
import app.akaread.data.ocr.SrsVocabBuilder
import app.akaread.data.ocr.YomitanDictionaryMeta
import app.akaread.data.ocr.YomitanDictionaryStore
import app.akaread.data.ocr.YomitanLookupResult
import app.akaread.di.AppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

data class OcrHitLookupResult(
    val pageIndex: Int,
    val matchedText: String,
    val blockBounds: NormalizedRect,
    val vertical: Boolean,
    val dictionaryLookup: YomitanLookupResult?,
    val deinflectionCandidates: List<String>,
    val popupRect: PopupRect?,
)

data class ReaderOcrState(
    val hasMokuroSidecar: Boolean = false,
    val mokuroTitle: String = "",
    val indexedPageCount: Int = 0,
    val activeLookup: OcrHitLookupResult? = null,
    val searchQuery: String = "",
    val searchMatches: List<OcrSearchMatch> = emptyList(),
    val loadedDictionaryCount: Int = 0,
    val srsCardCount: Int = 0,
)

class ReaderOcrCoordinator(
    private val yomitanDictionaryStore: YomitanDictionaryStore = AppGraph.get().yomitanDictionaryStore,
    private val owOcrHttpBackend: OcrBackend? = AppGraph.get().owOcrHttpBackend,
    private val srsVocabBuilder: SrsVocabBuilder = AppGraph.get().srsVocabBuilder,
    private val mokuroParser: MokuroSidecarParser = MokuroSidecarParser(),
    private val searchIndex: ChapterOcrSearchIndex = ChapterOcrSearchIndex(),
    persistedDictionariesDir: File? = null,
) {
    private val indexLock = Any()

    @Volatile
    private var mokuroDocument: MokuroDocument? = null

    private val pageResults = ConcurrentHashMap<Int, OcrPageResult>()
    private val _state = MutableStateFlow(buildState(activeLookup = null, searchQuery = "", searchMatches = emptyList()))
    val state: StateFlow<ReaderOcrState> = _state.asStateFlow()

    init {
        if (persistedDictionariesDir != null) {
            reloadPersistedDictionaries(persistedDictionariesDir)
        }
    }

    fun reloadPersistedDictionaries(
        context: Context,
        forceReload: Boolean = false,
    ): Int = reloadPersistedDictionaries(yomitanDictionariesDir(context), forceReload)

    fun reloadPersistedDictionaries(
        directory: File,
        forceReload: Boolean = false,
    ): Int {
        val loaded = reloadPersistedDictionaries(directory, yomitanDictionaryStore, forceReload)
        refreshState()
        return loaded
    }

    fun clearDictionaries(context: Context) {
        clearDictionaries(yomitanDictionariesDir(context))
    }

    fun clearDictionaries(directory: File) {
        clearPersistedDictionaries(directory, yomitanDictionaryStore)
        refreshState(activeLookup = null)
    }

    fun loadMokuroJson(rawJson: String): MokuroDocument {
        val document = mokuroParser.parse(rawJson)
        mokuroDocument = document
        pageResults.clear()
        synchronized(indexLock) {
            searchIndex.clear()
            searchIndex.indexMokuroDocument(document)
        }
        document.pages.forEachIndexed { pageIndex, page ->
            val blocks =
                page.blocks.mapNotNull { block ->
                    val bounds = block.normalizedBounds(page.imgWidth, page.imgHeight) ?: return@mapNotNull null
                    OcrTextBlock(
                        text = block.joinedText,
                        lines = block.lines,
                        bounds = bounds,
                        vertical = block.vertical,
                    )
                }
            pageResults[pageIndex] =
                OcrPageResult(
                    pageIndex = pageIndex,
                    blocks = blocks,
                    backendName = MokuroOcrBackend.BACKEND_NAME,
                )
        }
        refreshState(activeLookup = null, searchQuery = "", searchMatches = emptyList())
        return document
    }

    fun loadMokuroFile(sidecarFile: File): MokuroDocument? {
        if (!sidecarFile.isFile || !sidecarFile.canRead()) return null
        return runCatching { loadMokuroJson(sidecarFile.readText(Charsets.UTF_8)) }.getOrNull()
    }

    fun findMokuroSidecarForLocalChapter(chapterFile: File): File? {
        if (chapterFile.isDirectory) {
            val siblingByName = chapterFile.parentFile?.let { File(it, "${chapterFile.name}.mokuro") }
            if (siblingByName != null && siblingByName.isFile) return siblingByName
            val insideByName = File(chapterFile, "${chapterFile.name}.mokuro")
            if (insideByName.isFile) return insideByName
            return chapterFile
                .listFiles()
                ?.firstOrNull { it.isFile && it.extension.equals("mokuro", ignoreCase = true) }
        }
        val parent = chapterFile.parentFile ?: return null
        val siblingByStem = File(parent, "${chapterFile.nameWithoutExtension}.mokuro")
        if (siblingByStem.isFile) return siblingByStem
        val siblingByFullName = File(parent, "${chapterFile.name}.mokuro")
        if (siblingByFullName.isFile) return siblingByFullName
        return null
    }

    fun loadLocalChapterSidecar(chapterFile: File): MokuroDocument? {
        val sidecar = findMokuroSidecarForLocalChapter(chapterFile) ?: return null
        return loadMokuroFile(sidecar)
    }

    suspend fun recognizePage(
        pageIndex: Int,
        imageBytes: ByteArray? = null,
        pageKey: String? = null,
    ): OcrPageResult {
        val backends =
            buildList<OcrBackend> {
                mokuroDocument?.let { add(MokuroOcrBackend(it)) }
                if (owOcrHttpBackend != null && imageBytes != null) {
                    add(ResilientOcrBackend(owOcrHttpBackend))
                }
            }
        if (backends.isEmpty()) {
            return pageResults[pageIndex] ?: OcrPageResult(pageIndex = pageIndex, blocks = emptyList(), backendName = "none")
        }
        val result =
            BubbleOcrEngine(backends).recognizePage(
                pageIndex = pageIndex,
                imageBytes = imageBytes,
                pageKey = pageKey,
            )
        if (result.blocks.isNotEmpty()) {
            indexPageResult(result)
        }
        return result
    }

    fun indexPageResult(result: OcrPageResult) {
        pageResults[result.pageIndex] = result
        synchronized(indexLock) {
            searchIndex.indexPage(result)
        }
        refreshState()
    }

    fun hitTestAndLookup(
        pageIndex: Int,
        normalizedX: Float,
        normalizedY: Float,
        pageKey: String? = null,
        viewportWidth: Float = 0f,
        viewportHeight: Float = 0f,
        popupWidth: Float = DEFAULT_POPUP_WIDTH_PX,
        popupHeight: Float = DEFAULT_POPUP_HEIGHT_PX,
        startOffset: Int = 0,
    ): OcrHitLookupResult? {
        val hit =
            hitTestMokuro(pageIndex, normalizedX, normalizedY, pageKey)
                ?: hitTestCachedPage(pageIndex, normalizedX, normalizedY)
        if (hit == null || hit.text.isBlank()) {
            refreshState(activeLookup = null)
            return null
        }
        return lookupText(
            pageIndex = pageIndex,
            text = hit.text,
            blockBounds = hit.bounds,
            vertical = hit.vertical,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            popupWidth = popupWidth,
            popupHeight = popupHeight,
            startOffset = startOffset,
        )
    }

    fun lookupText(
        pageIndex: Int,
        text: String,
        blockBounds: NormalizedRect,
        vertical: Boolean = true,
        viewportWidth: Float = 0f,
        viewportHeight: Float = 0f,
        popupWidth: Float = DEFAULT_POPUP_WIDTH_PX,
        popupHeight: Float = DEFAULT_POPUP_HEIGHT_PX,
        startOffset: Int = 0,
    ): OcrHitLookupResult {
        val safeOffset = startOffset.coerceIn(0, (text.length - 1).coerceAtLeast(0))
        val lookup =
            if (text.isNotEmpty()) {
                yomitanDictionaryStore.lookupLongestPrefix(text, startIndex = safeOffset)
            } else {
                null
            }
        val surface = lookup?.matchedSurface ?: text.substring(safeOffset)
        val deinflections = YomitanDictionaryStore.deinflectJapanese(surface)
        val popupRect =
            if (viewportWidth > 0f && viewportHeight > 0f) {
                val wordRect =
                    PopupRect(
                        left = blockBounds.left * viewportWidth,
                        top = blockBounds.top * viewportHeight,
                        right = blockBounds.right * viewportWidth,
                        bottom = blockBounds.bottom * viewportHeight,
                    )
                YomitanDictionaryStore.computePopupRect(
                    wordRect = wordRect,
                    popupWidth = popupWidth,
                    popupHeight = popupHeight,
                    viewportWidth = viewportWidth,
                    viewportHeight = viewportHeight,
                )
            } else {
                null
            }
        val result =
            OcrHitLookupResult(
                pageIndex = pageIndex,
                matchedText = text,
                blockBounds = blockBounds,
                vertical = vertical,
                dictionaryLookup = lookup,
                deinflectionCandidates = deinflections,
                popupRect = popupRect,
            )
        refreshState(activeLookup = result)
        return result
    }

    fun clearActiveLookup() {
        refreshState(activeLookup = null)
    }

    fun searchChapter(
        query: String,
        ignoreCase: Boolean = true,
    ): List<OcrSearchMatch> {
        val matches =
            synchronized(indexLock) {
                searchIndex.search(query, ignoreCase = ignoreCase)
            }
        refreshState(searchQuery = query, searchMatches = matches)
        return matches
    }

    fun addSrsCard(
        term: String,
        meaning: String,
        reading: String = "",
        sentence: String = "",
        seriesTitle: String = "",
        chapterName: String = "",
    ): SrsCard {
        val card =
            srsVocabBuilder.addCard(
                term = term,
                meaning = meaning,
                reading = reading,
                sentence = sentence,
                seriesTitle = seriesTitle,
                chapterName = chapterName,
            )
        refreshState()
        return card
    }

    fun addSrsCardFromLookup(
        lookup: OcrHitLookupResult,
        seriesTitle: String = "",
        chapterName: String = "",
    ): SrsCard? {
        val primaryEntry = lookup.dictionaryLookup?.entries?.firstOrNull()
        val term =
            primaryEntry?.expression?.takeIf { it.isNotBlank() }
                ?: lookup.dictionaryLookup?.dictionaryForm?.takeIf { it.isNotBlank() }
                ?: lookup.matchedText.trim()
        if (term.isBlank()) return null
        val reading = primaryEntry?.reading.orEmpty()
        val meaning =
            primaryEntry?.glossary?.joinToString("; ")?.takeIf { it.isNotBlank() }
                ?: lookup.matchedText.trim()
        return addSrsCard(
            term = term,
            meaning = meaning,
            reading = reading,
            sentence = lookup.matchedText,
            seriesTitle = seriesTitle,
            chapterName = chapterName,
        )
    }

    fun reviewSrsCard(
        cardId: String,
        rating: SrsRating,
    ): SrsCard? {
        val updated = srsVocabBuilder.review(cardId, rating)
        refreshState()
        return updated
    }

    fun getSrsCards(): List<SrsCard> = srsVocabBuilder.getCards()

    fun getDueSrsCards(): List<SrsCard> = srsVocabBuilder.getDueCards()

    fun exportAnkiTsv(cards: List<SrsCard> = srsVocabBuilder.getCards()): String =
        SrsVocabBuilder.exportAnkiTsv(cards)

    fun exportCsv(cards: List<SrsCard> = srsVocabBuilder.getCards()): String =
        SrsVocabBuilder.exportCsv(cards)

    fun resetChapter() {
        mokuroDocument = null
        pageResults.clear()
        synchronized(indexLock) {
            searchIndex.clear()
        }
        refreshState(activeLookup = null, searchQuery = "", searchMatches = emptyList())
    }

    fun destroy() {
        resetChapter()
    }

    private fun hitTestMokuro(
        pageIndex: Int,
        normalizedX: Float,
        normalizedY: Float,
        pageKey: String?,
    ): OcrTextBlock? {
        val doc = mokuroDocument ?: return null
        val page = findMokuroPage(doc, pageIndex, pageKey) ?: return null
        val block = mokuroParser.hitTest(page, normalizedX, normalizedY) ?: return null
        val bounds = block.normalizedBounds(page.imgWidth, page.imgHeight) ?: return null
        return OcrTextBlock(
            text = block.joinedText,
            lines = block.lines,
            bounds = bounds,
            vertical = block.vertical,
        )
    }

    private fun hitTestCachedPage(
        pageIndex: Int,
        normalizedX: Float,
        normalizedY: Float,
    ): OcrTextBlock? {
        if (normalizedX !in 0f..1f || normalizedY !in 0f..1f) return null
        val result = pageResults[pageIndex] ?: return null
        var best: OcrTextBlock? = null
        var bestArea = Float.POSITIVE_INFINITY
        for (block in result.blocks) {
            if (block.bounds.contains(normalizedX, normalizedY) && block.bounds.area < bestArea) {
                bestArea = block.bounds.area
                best = block
            }
        }
        return best
    }

    private fun findMokuroPage(
        document: MokuroDocument,
        pageIndex: Int,
        pageKey: String?,
    ): MokuroPage? {
        if (!pageKey.isNullOrBlank()) {
            val normalizedKey = pageKey.substringAfterLast('/').substringAfterLast('\\')
            document.pages
                .firstOrNull { page ->
                    val pageFile = page.imgPath.substringAfterLast('/').substringAfterLast('\\')
                    page.imgPath.equals(pageKey, ignoreCase = true) || pageFile.equals(normalizedKey, ignoreCase = true)
                }?.let { return it }
        }
        return document.pages.getOrNull(pageIndex)
    }

    private fun refreshState(
        activeLookup: OcrHitLookupResult? = _state.value.activeLookup,
        searchQuery: String = _state.value.searchQuery,
        searchMatches: List<OcrSearchMatch> = _state.value.searchMatches,
    ) {
        _state.value = buildState(activeLookup, searchQuery, searchMatches)
    }

    private fun buildState(
        activeLookup: OcrHitLookupResult?,
        searchQuery: String,
        searchMatches: List<OcrSearchMatch>,
    ): ReaderOcrState {
        val doc = mokuroDocument
        val indexedCount = synchronized(indexLock) { searchIndex.indexedPageCount }
        return ReaderOcrState(
            hasMokuroSidecar = doc != null,
            mokuroTitle = doc?.title.orEmpty(),
            indexedPageCount = indexedCount,
            activeLookup = activeLookup,
            searchQuery = searchQuery,
            searchMatches = searchMatches,
            loadedDictionaryCount = yomitanDictionaryStore.loadedDictionaries.size,
            srsCardCount = srsVocabBuilder.getCards().size,
        )
    }

    private class ResilientOcrBackend(
        private val delegate: OcrBackend,
    ) : OcrBackend {
        override val name: String = delegate.name

        override suspend fun recognizePage(
            pageIndex: Int,
            imageBytes: ByteArray?,
            pageKey: String?,
        ): OcrPageResult =
            try {
                delegate.recognizePage(pageIndex = pageIndex, imageBytes = imageBytes, pageKey = pageKey)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                OcrPageResult(pageIndex = pageIndex, blocks = emptyList(), backendName = name)
            }
    }

    companion object {
        const val DEFAULT_POPUP_WIDTH_PX = 320f
        const val DEFAULT_POPUP_HEIGHT_PX = 180f
        const val YOMITAN_DICTIONARIES_DIR = "yomitan_dictionaries"

        private val reloadLock = Any()

        fun yomitanDictionariesDir(context: Context): File = File(context.filesDir, YOMITAN_DICTIONARIES_DIR)

        fun persistAndImportZip(
            context: Context,
            store: YomitanDictionaryStore,
            input: InputStream,
        ): YomitanDictionaryMeta = persistAndImportZip(yomitanDictionariesDir(context), store, input)

        fun persistAndImportZip(
            directory: File,
            store: YomitanDictionaryStore,
            input: InputStream,
        ): YomitanDictionaryMeta {
            if (!directory.exists() && !directory.mkdirs()) {
                throw IOException("Unable to create Yomitan dictionary directory: ${directory.absolutePath}")
            }
            val tempFile = File.createTempFile("yomitan_import_", ".zip.tmp", directory)
            try {
                tempFile.outputStream().buffered().use { out ->
                    input.copyTo(out)
                }
                return synchronized(reloadLock) {
                    val meta = store.importZip(tempFile)
                    val targetFile = persistedDictionaryFile(directory, meta.title)
                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }
                    meta
                }
            } catch (e: Throwable) {
                tempFile.delete()
                throw e
            }
        }

        fun reloadPersistedDictionaries(
            context: Context,
            store: YomitanDictionaryStore,
            forceReload: Boolean = false,
        ): Int = reloadPersistedDictionaries(yomitanDictionariesDir(context), store, forceReload)

        fun reloadPersistedDictionaries(
            directory: File,
            store: YomitanDictionaryStore,
            forceReload: Boolean = false,
        ): Int =
            synchronized(reloadLock) {
                if (!forceReload && store.loadedDictionaries.isNotEmpty()) {
                    return store.loadedDictionaries.size
                }
                if (!directory.isDirectory) {
                    return store.loadedDictionaries.size
                }
                val zipFiles =
                    directory
                        .listFiles { file -> file.isFile && file.extension.equals("zip", ignoreCase = true) }
                        ?.sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name })
                        .orEmpty()
                for (zipFile in zipFiles) {
                    runCatching { store.importZip(zipFile) }
                }
                store.loadedDictionaries.size
            }

        fun clearPersistedDictionaries(
            context: Context,
            store: YomitanDictionaryStore,
        ) {
            clearPersistedDictionaries(yomitanDictionariesDir(context), store)
        }

        fun clearPersistedDictionaries(
            directory: File,
            store: YomitanDictionaryStore,
        ) {
            synchronized(reloadLock) {
                store.clear()
                directory
                    .listFiles { file ->
                        file.isFile &&
                            (
                                file.extension.equals("zip", ignoreCase = true) ||
                                    file.name.endsWith(".zip.tmp", ignoreCase = true)
                            )
                    }?.forEach { it.delete() }
            }
        }

        private fun persistedDictionaryFile(
            directory: File,
            dictionaryTitle: String,
        ): File {
            val sanitized =
                dictionaryTitle
                    .trim()
                    .replace(Regex("[^A-Za-z0-9._-]+"), "_")
                    .trim('_')
                    .take(64)
                    .ifBlank { "dictionary" }
            val hash = Integer.toHexString(dictionaryTitle.hashCode())
            return File(directory, "${sanitized}_$hash.zip")
        }
    }
}
