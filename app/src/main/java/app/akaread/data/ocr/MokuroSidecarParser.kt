package app.akaread.data.ocr

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float
        get() = (right - left).coerceAtLeast(0f)

    val height: Float
        get() = (bottom - top).coerceAtLeast(0f)

    val area: Float
        get() = width * height

    fun contains(
        x: Float,
        y: Float,
    ): Boolean = x in left..right && y in top..bottom
}

@Serializable
data class MokuroTextBlock(
    val box: List<Float> = emptyList(),
    val lines: List<String> = emptyList(),
    val vertical: Boolean = true,
    @SerialName("font_size")
    val fontSize: Float = 0f,
) {
    val joinedText: String
        get() = lines.joinToString("")

    val multilineText: String
        get() = lines.joinToString("\n")

    fun normalizedBounds(
        imgWidth: Int,
        imgHeight: Int,
    ): NormalizedRect? {
        if (box.size < 4 || imgWidth <= 0 || imgHeight <= 0) return null
        val x1 = (box[0] / imgWidth.toFloat()).coerceIn(0f, 1f)
        val y1 = (box[1] / imgHeight.toFloat()).coerceIn(0f, 1f)
        val x2 = (box[2] / imgWidth.toFloat()).coerceIn(0f, 1f)
        val y2 = (box[3] / imgHeight.toFloat()).coerceIn(0f, 1f)
        if (x2 <= x1 || y2 <= y1) return null
        return NormalizedRect(left = x1, top = y1, right = x2, bottom = y2)
    }
}

@Serializable
data class MokuroPage(
    @SerialName("img_path")
    val imgPath: String = "",
    @SerialName("img_width")
    val imgWidth: Int = 0,
    @SerialName("img_height")
    val imgHeight: Int = 0,
    val blocks: List<MokuroTextBlock> = emptyList(),
)

@Serializable
data class MokuroDocument(
    val version: String = "",
    val title: String = "",
    val volume: String = "",
    val pages: List<MokuroPage> = emptyList(),
)

class MokuroSidecarParser(
    private val json: Json = defaultJson,
) {
    fun parse(rawJson: String): MokuroDocument = json.decodeFromString(MokuroDocument.serializer(), rawJson)

    fun hitTest(
        page: MokuroPage,
        normalizedX: Float,
        normalizedY: Float,
    ): MokuroTextBlock? {
        if (normalizedX !in 0f..1f || normalizedY !in 0f..1f) return null
        if (page.imgWidth <= 0 || page.imgHeight <= 0) return null

        var bestBlock: MokuroTextBlock? = null
        var bestArea = Float.POSITIVE_INFINITY
        for (block in page.blocks) {
            val rect = block.normalizedBounds(page.imgWidth, page.imgHeight) ?: continue
            if (rect.contains(normalizedX, normalizedY) && rect.area < bestArea) {
                bestArea = rect.area
                bestBlock = block
            }
        }
        return bestBlock
    }

    companion object {
        private val defaultJson =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }
    }
}
