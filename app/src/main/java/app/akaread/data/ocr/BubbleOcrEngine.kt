package app.akaread.data.ocr

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

@Serializable
data class OcrTextBlock(
    val text: String,
    val lines: List<String>,
    val bounds: NormalizedRect,
    val vertical: Boolean = true,
    val confidence: Float = 1f,
)

@Serializable
data class OcrPageResult(
    val pageIndex: Int,
    val blocks: List<OcrTextBlock>,
    val backendName: String,
)

data class OcrSearchMatch(
    val pageIndex: Int,
    val blockIndex: Int,
    val block: OcrTextBlock,
    val matchStart: Int,
    val matchLength: Int,
)

interface OcrBackend {
    val name: String

    suspend fun recognizePage(
        pageIndex: Int,
        imageBytes: ByteArray? = null,
        pageKey: String? = null,
    ): OcrPageResult
}

class MokuroOcrBackend(
    private val document: MokuroDocument,
) : OcrBackend {
    override val name: String = BACKEND_NAME

    override suspend fun recognizePage(
        pageIndex: Int,
        imageBytes: ByteArray?,
        pageKey: String?,
    ): OcrPageResult {
        val page = findPage(pageIndex, pageKey)
            ?: return OcrPageResult(pageIndex = pageIndex, blocks = emptyList(), backendName = name)
        val blocks =
            page.blocks.mapNotNull { block ->
                val bounds = block.normalizedBounds(page.imgWidth, page.imgHeight) ?: return@mapNotNull null
                OcrTextBlock(
                    text = block.joinedText,
                    lines = block.lines,
                    bounds = bounds,
                    vertical = block.vertical,
                    confidence = 1f,
                )
            }
        return OcrPageResult(pageIndex = pageIndex, blocks = blocks, backendName = name)
    }

    private fun findPage(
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

    companion object {
        const val BACKEND_NAME = "mokuro"
    }
}

class OwOcrHttpBackend(
    private val client: OkHttpClient,
    private val endpointUrlProvider: () -> String,
    private val json: Json = defaultJson,
) : OcrBackend {
    override val name: String = BACKEND_NAME

    override suspend fun recognizePage(
        pageIndex: Int,
        imageBytes: ByteArray?,
        pageKey: String?,
    ): OcrPageResult {
        val endpoint = endpointUrlProvider().trim()
        require(endpoint.startsWith("http://") || endpoint.startsWith("https://")) {
            "OwOCR endpoint must start with http:// or https://"
        }
        val payload = imageBytes ?: throw IOException("Image bytes are required for OwOCR recognition")

        return withContext(Dispatchers.IO) {
            val request =
                Request
                    .Builder()
                    .url(endpoint)
                    .post(payload.toRequestBody(OCTET_STREAM))
                    .header("Accept", "application/json")
                    .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("OwOCR HTTP ${response.code}")
                }
                val body = response.body.string()
                parseResponse(pageIndex = pageIndex, responseBody = body, json = json)
            }
        }
    }

    companion object {
        const val BACKEND_NAME = "owocr"
        private val OCTET_STREAM = "application/octet-stream".toMediaType()
        private val defaultJson = Json { ignoreUnknownKeys = true }

        fun parseResponse(
            pageIndex: Int,
            responseBody: String,
            json: Json = defaultJson,
        ): OcrPageResult {
            val trimmed = responseBody.trim()
            if (trimmed.isEmpty()) {
                return OcrPageResult(pageIndex = pageIndex, blocks = emptyList(), backendName = BACKEND_NAME)
            }
            val root =
                runCatching { json.parseToJsonElement(trimmed) }.getOrNull()
                    ?: return OcrPageResult(
                        pageIndex = pageIndex,
                        blocks =
                            listOf(
                                OcrTextBlock(
                                    text = trimmed,
                                    lines = trimmed.lines(),
                                    bounds = FULL_PAGE_RECT,
                                ),
                            ),
                        backendName = BACKEND_NAME,
                    )

            val obj = root as? JsonObject ?: return OcrPageResult(pageIndex, emptyList(), BACKEND_NAME)
            val blocksElement = obj["blocks"] as? JsonArray
            if (blocksElement != null) {
                val imgWidth = (obj["img_width"] as? JsonPrimitive)?.floatOrNull ?: 1f
                val imgHeight = (obj["img_height"] as? JsonPrimitive)?.floatOrNull ?: 1f
                val parsedBlocks =
                    blocksElement.mapNotNull { elem ->
                        val blockObj = elem.jsonObject
                        val lines =
                            (blockObj["lines"] as? JsonArray)
                                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                                ?.filter { it.isNotEmpty() }
                                .orEmpty()
                        val text =
                            (blockObj["text"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                                ?: lines.joinToString("")
                        if (text.isBlank()) return@mapNotNull null

                        val box = (blockObj["box"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.floatOrNull }.orEmpty()
                        val bounds =
                            if (box.size >= 4 && imgWidth > 0f && imgHeight > 0f) {
                                val normalized = box.all { it in 0f..1f }
                                if (normalized) {
                                    NormalizedRect(box[0], box[1], box[2], box[3])
                                } else {
                                    NormalizedRect(
                                        left = (box[0] / imgWidth).coerceIn(0f, 1f),
                                        top = (box[1] / imgHeight).coerceIn(0f, 1f),
                                        right = (box[2] / imgWidth).coerceIn(0f, 1f),
                                        bottom = (box[3] / imgHeight).coerceIn(0f, 1f),
                                    )
                                }
                            } else {
                                FULL_PAGE_RECT
                            }

                        OcrTextBlock(
                            text = text,
                            lines = if (lines.isNotEmpty()) lines else text.lines(),
                            bounds = bounds,
                            vertical = (blockObj["vertical"] as? JsonPrimitive)?.booleanOrNull ?: true,
                            confidence = (blockObj["confidence"] as? JsonPrimitive)?.floatOrNull ?: 1f,
                        )
                    }
                return OcrPageResult(pageIndex = pageIndex, blocks = parsedBlocks, backendName = BACKEND_NAME)
            }

            val linesArray =
                (obj["lines"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?.filter { it.isNotBlank() }
                    .orEmpty()
            val plainText =
                (obj["text"] as? JsonPrimitive)?.contentOrNull?.trim()
                    ?: (obj["result"] as? JsonPrimitive)?.contentOrNull?.trim()
                    ?: linesArray.joinToString("\n")
            if (plainText.isBlank()) {
                return OcrPageResult(pageIndex = pageIndex, blocks = emptyList(), backendName = BACKEND_NAME)
            }

            return OcrPageResult(
                pageIndex = pageIndex,
                blocks =
                    listOf(
                        OcrTextBlock(
                            text = plainText,
                            lines = if (linesArray.isNotEmpty()) linesArray else plainText.lines(),
                            bounds = FULL_PAGE_RECT,
                        ),
                    ),
                backendName = BACKEND_NAME,
            )
        }

        private val FULL_PAGE_RECT = NormalizedRect(0f, 0f, 1f, 1f)
    }
}

class ChapterOcrSearchIndex {
    private val pages = sortedMapOf<Int, OcrPageResult>()

    val indexedPageCount: Int
        get() = pages.size

    fun indexPage(result: OcrPageResult) {
        pages[result.pageIndex] = result
    }

    fun indexMokuroDocument(document: MokuroDocument) {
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
            pages[pageIndex] = OcrPageResult(pageIndex = pageIndex, blocks = blocks, backendName = MokuroOcrBackend.BACKEND_NAME)
        }
    }

    fun search(
        query: String,
        ignoreCase: Boolean = true,
    ): List<OcrSearchMatch> {
        val needle = query.trim()
        if (needle.isEmpty()) return emptyList()

        val matches = mutableListOf<OcrSearchMatch>()
        for ((pageIndex, pageResult) in pages) {
            pageResult.blocks.forEachIndexed { blockIndex, block ->
                var searchFrom = 0
                while (searchFrom < block.text.length) {
                    val found = block.text.indexOf(needle, startIndex = searchFrom, ignoreCase = ignoreCase)
                    if (found < 0) break
                    matches.add(
                        OcrSearchMatch(
                            pageIndex = pageIndex,
                            blockIndex = blockIndex,
                            block = block,
                            matchStart = found,
                            matchLength = needle.length,
                        ),
                    )
                    searchFrom = found + needle.length
                }
            }
        }
        return matches
    }

    fun clear() {
        pages.clear()
    }
}

class BubbleOcrEngine(
    private val backends: List<OcrBackend>,
) {
    suspend fun recognizePage(
        pageIndex: Int,
        imageBytes: ByteArray? = null,
        pageKey: String? = null,
    ): OcrPageResult {
        var lastResult = OcrPageResult(pageIndex = pageIndex, blocks = emptyList(), backendName = "none")
        for (backend in backends) {
            val result = backend.recognizePage(pageIndex = pageIndex, imageBytes = imageBytes, pageKey = pageKey)
            if (result.blocks.isNotEmpty()) {
                return result
            }
            lastResult = result
        }
        return lastResult
    }
}
