package app.akaread.data.ocr

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.locks.ReentrantReadWriteLock
import java.util.zip.ZipInputStream
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.math.min

@Serializable
data class YomitanDictionaryMeta(
    val title: String,
    val revision: String = "",
    val format: Int = 3,
    val author: String = "",
)

data class YomitanTermEntry(
    val expression: String,
    val reading: String,
    val definitionTags: List<String>,
    val rules: String,
    val score: Int,
    val glossary: List<String>,
    val dictionaryTitle: String,
)

data class YomitanLookupResult(
    val matchedSurface: String,
    val dictionaryForm: String,
    val matchedLength: Int,
    val entries: List<YomitanTermEntry>,
)

data class PopupRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float
        get() = (right - left).coerceAtLeast(0f)

    val height: Float
        get() = (bottom - top).coerceAtLeast(0f)

    fun overlaps(other: PopupRect): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top
}

class YomitanDictionaryStore(
    private val json: Json = defaultJson,
) {
    private val lock = ReentrantReadWriteLock()
    private val dictionaries = mutableListOf<YomitanDictionaryMeta>()
    private val byExpression = HashMap<String, MutableList<YomitanTermEntry>>()
    private val byReading = HashMap<String, MutableList<YomitanTermEntry>>()

    val loadedDictionaries: List<YomitanDictionaryMeta>
        get() = lock.read { dictionaries.toList() }

    val termCount: Int
        get() = lock.read { byExpression.values.sumOf { it.size } }

    fun importZip(zipFile: File): YomitanDictionaryMeta =
        zipFile.inputStream().buffered().use { importZipStream(it) }

    fun importZipStream(input: InputStream): YomitanDictionaryMeta {
        var meta: YomitanDictionaryMeta? = null
        val termBankPayloads = mutableListOf<String>()

        ZipInputStream(input).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name.replace('\\', '/').trimStart('/')
                if (entry.isDirectory || ".." in name.split('/')) {
                    zis.closeEntry()
                    continue
                }
                val baseName = name.substringAfterLast('/')
                when {
                    baseName == "index.json" -> {
                        val content = readEntryUtf8(zis)
                        meta = json.decodeFromString(YomitanDictionaryMeta.serializer(), content)
                    }
                    baseName.startsWith("term_bank_") && baseName.endsWith(".json") -> {
                        termBankPayloads.add(readEntryUtf8(zis))
                    }
                }
                zis.closeEntry()
            }
        }

        val resolvedMeta = meta ?: throw IOException("Yomitan archive missing index.json")
        val parsedEntries = termBankPayloads.flatMap { parseTermBank(it, resolvedMeta.title) }
        lock.write {
            purgeDictionaryEntriesLocked(resolvedMeta.title)
            for (entry in parsedEntries) {
                byExpression.getOrPut(entry.expression) { mutableListOf() }.add(entry)
                if (entry.reading.isNotEmpty() && entry.reading != entry.expression) {
                    byReading.getOrPut(entry.reading) { mutableListOf() }.add(entry)
                }
            }
            dictionaries.removeAll { it.title == resolvedMeta.title }
            dictionaries.add(resolvedMeta)
        }
        return resolvedMeta
    }

    fun lookupLongestPrefix(
        text: String,
        startIndex: Int = 0,
        maxPrefixLength: Int = 16,
    ): YomitanLookupResult? {
        if (text.isEmpty() || startIndex !in text.indices) return null
        val maxLen = min(text.length - startIndex, maxPrefixLength.coerceAtLeast(1))

        for (len in maxLen downTo 1) {
            val surface = text.substring(startIndex, startIndex + len)
            val direct = findEntries(surface)
            if (direct.isNotEmpty()) {
                return YomitanLookupResult(
                    matchedSurface = surface,
                    dictionaryForm = surface,
                    matchedLength = len,
                    entries = direct.sortedByDescending { it.score },
                )
            }
            for (candidate in deinflectJapanese(surface)) {
                val entries = findEntries(candidate)
                if (entries.isNotEmpty()) {
                    return YomitanLookupResult(
                        matchedSurface = surface,
                        dictionaryForm = candidate,
                        matchedLength = len,
                        entries = entries.sortedByDescending { it.score },
                    )
                }
            }
        }
        return null
    }

    fun clear() {
        lock.write {
            dictionaries.clear()
            byExpression.clear()
            byReading.clear()
        }
    }

    private fun purgeDictionaryEntriesLocked(dictionaryTitle: String) {
        val exprIter = byExpression.entries.iterator()
        while (exprIter.hasNext()) {
            val list = exprIter.next().value
            list.removeAll { it.dictionaryTitle == dictionaryTitle }
            if (list.isEmpty()) exprIter.remove()
        }
        val readIter = byReading.entries.iterator()
        while (readIter.hasNext()) {
            val list = readIter.next().value
            list.removeAll { it.dictionaryTitle == dictionaryTitle }
            if (list.isEmpty()) readIter.remove()
        }
    }

    private fun findEntries(key: String): List<YomitanTermEntry> =
        lock.read {
            val exact = byExpression[key].orEmpty()
            val reading = byReading[key].orEmpty()
            when {
                exact.isEmpty() -> reading.toList()
                reading.isEmpty() -> exact.toList()
                else -> (exact + reading).distinct()
            }
        }

    private fun parseTermBank(
        payload: String,
        dictionaryTitle: String,
    ): List<YomitanTermEntry> {
        val root = json.parseToJsonElement(payload).jsonArray
        val entries = ArrayList<YomitanTermEntry>(root.size)
        for (item in root) {
            val tuple = item as? JsonArray ?: continue
            if (tuple.size < 6) continue
            val expression = tuple[0].jsonPrimitive.contentOrNull?.trim().orEmpty()
            if (expression.isEmpty()) continue
            val reading = tuple[1].jsonPrimitive.contentOrNull?.trim().orEmpty()
            val definitionTags =
                tuple[2]
                    .jsonPrimitive
                    .contentOrNull
                    ?.split(' ')
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    .orEmpty()
            val rules = tuple[3].jsonPrimitive.contentOrNull.orEmpty()
            val score = tuple[4].jsonPrimitive.intOrNull ?: 0
            val glossary = extractGlossaryStrings(tuple[5])

            entries.add(
                YomitanTermEntry(
                    expression = expression,
                    reading = reading,
                    definitionTags = definitionTags,
                    rules = rules,
                    score = score,
                    glossary = glossary,
                    dictionaryTitle = dictionaryTitle,
                ),
            )
        }
        return entries
    }

    private fun extractGlossaryStrings(element: JsonElement): List<String> =
        when (element) {
            is JsonPrimitive -> listOfNotNull(element.contentOrNull?.takeIf { it.isNotBlank() })
            is JsonArray -> element.flatMap(::extractGlossaryStrings)
            is JsonObject -> {
                val content = element["content"] ?: element["text"]
                if (content != null) extractGlossaryStrings(content) else emptyList()
            }
        }

    private fun readEntryUtf8(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > MAX_ENTRY_BYTES) {
                throw IOException("Yomitan dictionary entry exceeds maximum size")
            }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        private const val MAX_ENTRY_BYTES = 16 * 1024 * 1024
        private val defaultJson = Json { ignoreUnknownKeys = true }

        private val inflectionRules =
            listOf(
                "ている" to listOf("る", "う", "く", "ぐ", "す", "つ", "ぬ", "ぶ", "む"),
                "ていた" to listOf("る", "う", "く", "ぐ", "す", "つ", "ぬ", "ぶ", "む"),
                "なかった" to listOf("る", "い"),
                "ました" to listOf("る", "う", "く", "ぐ", "す", "つ", "ぬ", "ぶ", "む"),
                "ません" to listOf("る", "う", "く", "ぐ", "す", "つ", "ぬ", "ぶ", "む"),
                "られる" to listOf("る"),
                "させる" to listOf("る"),
                "かった" to listOf("い"),
                "くない" to listOf("い"),
                "ます" to listOf("る", "う", "く", "ぐ", "す", "つ", "ぬ", "ぶ", "む"),
                "ない" to listOf("る", "い"),
                "くて" to listOf("い"),
                "って" to listOf("う", "つ", "る"),
                "った" to listOf("う", "つ", "る"),
                "いて" to listOf("く"),
                "いた" to listOf("く"),
                "いで" to listOf("ぐ"),
                "いだ" to listOf("ぐ"),
                "んで" to listOf("ぬ", "ぶ", "む"),
                "んだ" to listOf("ぬ", "ぶ", "む"),
                "して" to listOf("す"),
                "した" to listOf("す"),
                "て" to listOf("る"),
                "た" to listOf("る"),
            )

        fun deinflectJapanese(surface: String): List<String> {
            if (surface.length < 2) return emptyList()
            val results = LinkedHashSet<String>()
            for ((suffix, replacements) in inflectionRules) {
                if (surface.length > suffix.length && surface.endsWith(suffix)) {
                    val stem = surface.dropLast(suffix.length)
                    for (ending in replacements) {
                        results.add(stem + ending)
                    }
                }
            }
            return results.toList()
        }

        fun computePopupRect(
            wordRect: PopupRect,
            popupWidth: Float,
            popupHeight: Float,
            viewportWidth: Float,
            viewportHeight: Float,
            margin: Float = 12f,
        ): PopupRect {
            val w = popupWidth.coerceIn(1f, (viewportWidth - margin * 2f).coerceAtLeast(1f))
            val h = popupHeight.coerceIn(1f, (viewportHeight - margin * 2f).coerceAtLeast(1f))

            val wordCenterX = (wordRect.left + wordRect.right) * 0.5f
            val wordCenterY = (wordRect.top + wordRect.bottom) * 0.5f
            val centeredLeft = (wordCenterX - w * 0.5f).coerceIn(margin, (viewportWidth - w - margin).coerceAtLeast(margin))
            val centeredTop = (wordCenterY - h * 0.5f).coerceIn(margin, (viewportHeight - h - margin).coerceAtLeast(margin))

            if (wordRect.bottom + margin + h <= viewportHeight) {
                val top = wordRect.bottom + margin
                return PopupRect(centeredLeft, top, centeredLeft + w, top + h)
            }
            if (wordRect.top - margin - h >= 0f) {
                val top = wordRect.top - margin - h
                return PopupRect(centeredLeft, top, centeredLeft + w, top + h)
            }
            if (wordRect.right + margin + w <= viewportWidth) {
                val left = wordRect.right + margin
                return PopupRect(left, centeredTop, left + w, centeredTop + h)
            }
            if (wordRect.left - margin - w >= 0f) {
                val left = wordRect.left - margin - w
                return PopupRect(left, centeredTop, left + w, centeredTop + h)
            }

            val spaceBelow = viewportHeight - wordRect.bottom
            val spaceAbove = wordRect.top
            val fallbackTop =
                if (spaceBelow >= spaceAbove) {
                    (viewportHeight - h - margin).coerceAtLeast(0f)
                } else {
                    margin.coerceAtMost((viewportHeight - h).coerceAtLeast(0f))
                }
            return PopupRect(centeredLeft, fallbackTop, centeredLeft + w, fallbackTop + h)
        }
    }
}
