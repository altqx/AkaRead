package app.akaread.data.ocr

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.util.Collections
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
    private var byExpression = HashMap<String, Any>()
    private var byReading = HashMap<String, Any>()
    private var cachedTermCount: Int = 0

    val loadedDictionaries: List<YomitanDictionaryMeta>
        get() = lock.read { dictionaries.toList() }

    val termCount: Int
        get() = lock.read { cachedTermCount }

    fun importZip(zipFile: File): YomitanDictionaryMeta =
        zipFile.inputStream().buffered().use { importZipStream(it) }

    fun importZipStream(input: InputStream): YomitanDictionaryMeta {
        var meta: YomitanDictionaryMeta? = null
        val stagingByExpression = HashMap<String, Any>()
        val stagingByReading = HashMap<String, Any>()
        var pendingEntries: ArrayList<YomitanTermEntry>? = null
        var stagedCount = 0
        val tagListCache = HashMap<String, List<String>>()
        val tagTokenCache = HashMap<String, String>()
        val rulesCache = HashMap<String, String>()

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
                        val content = readEntryUtf8(zis, MAX_INDEX_BYTES)
                        val parsedMeta = json.decodeFromString(YomitanDictionaryMeta.serializer(), content)
                        meta = parsedMeta
                        val pending = pendingEntries
                        if (pending != null) {
                            for (item in pending) {
                                val resolved = item.copy(dictionaryTitle = parsedMeta.title)
                                indexEntry(stagingByExpression, stagingByReading, resolved)
                                stagedCount++
                            }
                            pendingEntries = null
                        }
                    }
                    baseName.startsWith("term_bank_") && baseName.endsWith(".json") -> {
                        val bounded = BoundedNonClosingInputStream(zis, MAX_TERM_BANK_BYTES)
                        val currentTitle = meta?.title
                        val parser =
                            StreamingTermBankParser(
                                reader = InputStreamReader(bounded, Charsets.UTF_8),
                                tagListCache = tagListCache,
                                tagTokenCache = tagTokenCache,
                                rulesCache = rulesCache,
                            )
                        if (currentTitle != null) {
                            parser.parse(currentTitle) { term ->
                                indexEntry(stagingByExpression, stagingByReading, term)
                                stagedCount++
                            }
                        } else {
                            val pending = pendingEntries ?: ArrayList<YomitanTermEntry>().also { pendingEntries = it }
                            parser.parse(PENDING_DICTIONARY_TITLE) { term ->
                                pending.add(term)
                            }
                        }
                    }
                }
                zis.closeEntry()
            }
        }

        val resolvedMeta = meta ?: throw IOException("Yomitan archive missing index.json")
        lock.write {
            if (dictionaries.isEmpty()) {
                byExpression = stagingByExpression
                byReading = stagingByReading
                cachedTermCount = stagedCount
            } else {
                purgeDictionaryEntriesLocked(resolvedMeta.title)
                mergeIndexMap(stagingByExpression, byExpression)
                mergeIndexMap(stagingByReading, byReading)
                cachedTermCount += stagedCount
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
            cachedTermCount = 0
        }
    }

    private fun purgeDictionaryEntriesLocked(dictionaryTitle: String) {
        cachedTermCount -= purgeIndexMap(byExpression, dictionaryTitle)
        purgeIndexMap(byReading, dictionaryTitle)
    }

    private fun purgeIndexMap(
        map: HashMap<String, Any>,
        dictionaryTitle: String,
    ): Int {
        var removed = 0
        val iter = map.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            when (val value = entry.value) {
                is YomitanTermEntry -> {
                    if (value.dictionaryTitle == dictionaryTitle) {
                        iter.remove()
                        removed++
                    }
                }
                is MutableList<*> -> {
                    @Suppress("UNCHECKED_CAST")
                    val list = value as MutableList<YomitanTermEntry>
                    val before = list.size
                    list.removeAll { it.dictionaryTitle == dictionaryTitle }
                    removed += before - list.size
                    when (list.size) {
                        0 -> iter.remove()
                        1 -> entry.setValue(list[0])
                    }
                }
            }
        }
        return removed
    }

    private fun findEntries(key: String): List<YomitanTermEntry> =
        lock.read {
            val exact = byExpression[key]
            val reading = byReading[key]
            when {
                exact == null && reading == null -> emptyList()
                reading == null -> copyBucket(exact!!)
                exact == null -> copyBucket(reading)
                else -> {
                    val merged = LinkedHashSet<YomitanTermEntry>()
                    addBucketTo(exact, merged)
                    addBucketTo(reading, merged)
                    ArrayList(merged)
                }
            }
        }

    private fun readEntryUtf8(
        input: InputStream,
        maxBytes: Int,
    ): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw IOException("Yomitan dictionary entry exceeds maximum size")
            }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private class BoundedNonClosingInputStream(
        private val delegate: InputStream,
        private val maxBytes: Int,
    ) : InputStream() {
        private var bytesRead = 0

        override fun read(): Int {
            val b = delegate.read()
            if (b != -1) {
                bytesRead++
                if (bytesRead > maxBytes) {
                    throw IOException("Yomitan dictionary entry exceeds maximum size")
                }
            }
            return b
        }

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int {
            val n = delegate.read(b, off, len)
            if (n > 0) {
                bytesRead += n
                if (bytesRead > maxBytes) {
                    throw IOException("Yomitan dictionary entry exceeds maximum size")
                }
            }
            return n
        }

        override fun close() {
            // Leave the underlying ZipInputStream open for subsequent entries.
        }
    }

    private class PairList(
        private val first: String,
        private val second: String,
    ) : AbstractList<String>(),
        RandomAccess {
        override val size: Int
            get() = 2

        override fun get(index: Int): String =
            when (index) {
                0 -> first
                1 -> second
                else -> throw IndexOutOfBoundsException("Index: $index, Size: 2")
            }
    }

    private class StreamingTermBankParser(
        private val reader: Reader,
        private val tagListCache: HashMap<String, List<String>>,
        private val tagTokenCache: HashMap<String, String>,
        private val rulesCache: HashMap<String, String>,
    ) {
        private val buf = CharArray(8192)
        private var pos = 0
        private var limit = 0
        private var eof = false
        private val scratch = StringBuilder(128)
        private val glossaryBuf = ArrayList<String>(4)

        fun parse(
            dictionaryTitle: String,
            onEntry: (YomitanTermEntry) -> Unit,
        ) {
            if (peekChar() == 0xFEFF) {
                pos++
            }
            skipWhitespace()
            expectChar('[')
            skipWhitespace()
            if (peekChar() == ']'.code) {
                pos++
                return
            }
            while (true) {
                skipWhitespace()
                if (peekChar() == '['.code) {
                    parseTuple(dictionaryTitle, onEntry)
                } else {
                    skipValue()
                }
                skipWhitespace()
                when (peekChar()) {
                    ','.code -> pos++
                    ']'.code -> {
                        pos++
                        return
                    }
                    else -> throw IOException("Expected ',' or ']' in Yomitan term bank")
                }
            }
        }

        private fun parseTuple(
            dictionaryTitle: String,
            onEntry: (YomitanTermEntry) -> Unit,
        ) {
            pos++
            skipWhitespace()
            if (peekChar() == ']'.code) {
                pos++
                return
            }
            var fieldIndex = 0
            var expression = ""
            var reading = ""
            var definitionTagsRaw: String? = null
            var rules = ""
            var score = 0
            glossaryBuf.clear()

            while (true) {
                when (fieldIndex) {
                    0 -> expression = readPrimitiveStringOrNull()?.trim().orEmpty()
                    1 -> reading = readPrimitiveStringOrNull()?.trim().orEmpty()
                    2 -> definitionTagsRaw = readPrimitiveStringOrNull()
                    3 -> {
                        val raw = readPrimitiveStringOrNull().orEmpty()
                        rules = if (raw.isEmpty()) "" else rulesCache.getOrPut(raw) { raw }
                    }
                    4 -> score = readPrimitiveIntOrZero()
                    5 -> readGlossaryInto(glossaryBuf)
                    else -> skipValue()
                }
                fieldIndex++
                skipWhitespace()
                when (peekChar()) {
                    ','.code -> pos++
                    ']'.code -> {
                        pos++
                        break
                    }
                    else -> throw IOException("Expected ',' or ']' in Yomitan term tuple")
                }
            }

            if (fieldIndex < 6 || expression.isEmpty()) return
            val definitionTags = resolveDefinitionTags(definitionTagsRaw)
            val glossary = compactStringList(glossaryBuf)
            onEntry(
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

        private fun resolveDefinitionTags(raw: String?): List<String> {
            if (raw.isNullOrBlank()) return emptyList()
            tagListCache[raw]?.let { return it }
            val parts = ArrayList<String>(4)
            var start = 0
            val len = raw.length
            while (start < len) {
                val space = raw.indexOf(' ', start)
                val end = if (space == -1) len else space
                val token = raw.substring(start, end).trim()
                if (token.isNotEmpty()) {
                    parts.add(tagTokenCache.getOrPut(token) { token })
                }
                start = end + 1
            }
            val compact = compactStringList(parts)
            tagListCache[raw] = compact
            return compact
        }

        private fun compactStringList(items: ArrayList<String>): List<String> =
            when (items.size) {
                0 -> emptyList()
                1 -> Collections.singletonList(items[0])
                2 -> PairList(items[0], items[1])
                else -> Array(items.size) { items[it] }.asList()
            }

        private fun readGlossaryInto(out: ArrayList<String>) {
            skipWhitespace()
            when (peekChar()) {
                '"'.code -> {
                    readStringToScratch()
                    if (isScratchNotBlank()) {
                        out.add(scratch.toString())
                    }
                }
                '['.code -> {
                    pos++
                    skipWhitespace()
                    if (peekChar() == ']'.code) {
                        pos++
                        return
                    }
                    while (true) {
                        readGlossaryInto(out)
                        skipWhitespace()
                        when (peekChar()) {
                            ','.code -> pos++
                            ']'.code -> {
                                pos++
                                return
                            }
                            else -> throw IOException("Expected ',' or ']' in glossary array")
                        }
                    }
                }
                '{'.code -> readGlossaryObjectInto(out)
                'n'.code -> expectLiteral("null")
                't'.code -> {
                    expectLiteral("true")
                    out.add("true")
                }
                'f'.code -> {
                    expectLiteral("false")
                    out.add("false")
                }
                '-'.code, in '0'.code..'9'.code -> {
                    readNumberToScratch()
                    out.add(scratch.toString())
                }
                else -> throw IOException("Unexpected token in glossary JSON")
            }
        }

        private fun readGlossaryObjectInto(out: ArrayList<String>) {
            pos++
            skipWhitespace()
            if (peekChar() == '}'.code) {
                pos++
                return
            }
            var hasContent = false
            var contentStart = -1
            var hasText = false
            var textStart = -1

            while (true) {
                skipWhitespace()
                if (peekChar() != '"'.code) {
                    throw IOException("Expected string key in glossary object")
                }
                readStringToScratch()
                val keyKind =
                    when {
                        scratchEquals("content") -> KEY_CONTENT
                        scratchEquals("text") -> KEY_TEXT
                        else -> KEY_OTHER
                    }
                skipWhitespace()
                expectChar(':')
                when (keyKind) {
                    KEY_CONTENT -> {
                        if (hasText) {
                            truncateList(out, textStart)
                            hasText = false
                        }
                        if (hasContent) {
                            truncateList(out, contentStart)
                        }
                        contentStart = out.size
                        hasContent = true
                        readGlossaryInto(out)
                    }
                    KEY_TEXT -> {
                        if (hasContent) {
                            skipValue()
                        } else {
                            if (hasText) {
                                truncateList(out, textStart)
                            }
                            textStart = out.size
                            hasText = true
                            readGlossaryInto(out)
                        }
                    }
                    else -> skipValue()
                }
                skipWhitespace()
                when (peekChar()) {
                    ','.code -> pos++
                    '}'.code -> {
                        pos++
                        return
                    }
                    else -> throw IOException("Expected ',' or '}' in glossary object")
                }
            }
        }

        private fun readPrimitiveStringOrNull(): String? {
            skipWhitespace()
            return when (peekChar()) {
                '"'.code -> {
                    readStringToScratch()
                    if (scratch.isEmpty()) "" else scratch.toString()
                }
                'n'.code -> {
                    expectLiteral("null")
                    null
                }
                't'.code -> {
                    expectLiteral("true")
                    "true"
                }
                'f'.code -> {
                    expectLiteral("false")
                    "false"
                }
                '-'.code, in '0'.code..'9'.code -> {
                    readNumberToScratch()
                    scratch.toString()
                }
                else -> throw IllegalArgumentException("Expected JSON primitive in Yomitan term tuple")
            }
        }

        private fun readPrimitiveIntOrZero(): Int {
            skipWhitespace()
            return when (peekChar()) {
                '-'.code, in '0'.code..'9'.code -> {
                    readNumberToScratch()
                    parseIntOrZero(scratch)
                }
                '"'.code -> {
                    readStringToScratch()
                    parseIntOrZero(scratch)
                }
                'n'.code -> {
                    expectLiteral("null")
                    0
                }
                't'.code -> {
                    expectLiteral("true")
                    0
                }
                'f'.code -> {
                    expectLiteral("false")
                    0
                }
                else -> throw IllegalArgumentException("Expected JSON primitive score in Yomitan term tuple")
            }
        }

        private fun skipValue() {
            skipWhitespace()
            when (peekChar()) {
                '"'.code -> skipString()
                '{'.code -> {
                    pos++
                    skipWhitespace()
                    if (peekChar() == '}'.code) {
                        pos++
                        return
                    }
                    while (true) {
                        skipWhitespace()
                        skipString()
                        skipWhitespace()
                        expectChar(':')
                        skipValue()
                        skipWhitespace()
                        when (peekChar()) {
                            ','.code -> pos++
                            '}'.code -> {
                                pos++
                                return
                            }
                            else -> throw IOException("Expected ',' or '}' while skipping JSON object")
                        }
                    }
                }
                '['.code -> {
                    pos++
                    skipWhitespace()
                    if (peekChar() == ']'.code) {
                        pos++
                        return
                    }
                    while (true) {
                        skipValue()
                        skipWhitespace()
                        when (peekChar()) {
                            ','.code -> pos++
                            ']'.code -> {
                                pos++
                                return
                            }
                            else -> throw IOException("Expected ',' or ']' while skipping JSON array")
                        }
                    }
                }
                't'.code -> expectLiteral("true")
                'f'.code -> expectLiteral("false")
                'n'.code -> expectLiteral("null")
                '-'.code, in '0'.code..'9'.code -> skipNumber()
                else -> throw IOException("Unexpected JSON token")
            }
        }

        private fun readStringToScratch() {
            expectChar('"')
            scratch.setLength(0)
            while (true) {
                if (pos >= limit && !refill()) {
                    throw IOException("Unterminated JSON string")
                }
                val start = pos
                while (pos < limit) {
                    val c = buf[pos]
                    if (c == '"' || c == '\\') break
                    pos++
                }
                if (pos > start) {
                    scratch.append(buf, start, pos - start)
                }
                if (pos >= limit) continue
                val c = buf[pos++]
                if (c == '"') return
                val esc = nextChar()
                when (esc) {
                    '"'.code -> scratch.append('"')
                    '\\'.code -> scratch.append('\\')
                    '/'.code -> scratch.append('/')
                    'b'.code -> scratch.append('\b')
                    'f'.code -> scratch.append('\u000C')
                    'n'.code -> scratch.append('\n')
                    'r'.code -> scratch.append('\r')
                    't'.code -> scratch.append('\t')
                    'u'.code -> scratch.append(readHexEscape())
                    else -> throw IOException("Invalid JSON escape sequence")
                }
            }
        }

        private fun skipString() {
            expectChar('"')
            while (true) {
                if (pos >= limit && !refill()) {
                    throw IOException("Unterminated JSON string")
                }
                while (pos < limit) {
                    val c = buf[pos++]
                    if (c == '"') return
                    if (c == '\\') {
                        if (nextChar() == -1) {
                            throw IOException("Unterminated JSON escape")
                        }
                        break
                    }
                }
            }
        }

        private fun readHexEscape(): Char {
            var value = 0
            for (i in 0 until 4) {
                val ch = nextChar()
                val digit =
                    when (ch) {
                        in '0'.code..'9'.code -> ch - '0'.code
                        in 'a'.code..'f'.code -> ch - 'a'.code + 10
                        in 'A'.code..'F'.code -> ch - 'A'.code + 10
                        else -> throw IOException("Invalid unicode escape in JSON string")
                    }
                value = (value shl 4) or digit
            }
            return value.toChar()
        }

        private fun readNumberToScratch() {
            scratch.setLength(0)
            while (true) {
                val ch = peekChar()
                if (!isNumberChar(ch)) break
                scratch.append(ch.toChar())
                pos++
            }
            if (scratch.isEmpty()) {
                throw IOException("Expected JSON number")
            }
        }

        private fun skipNumber() {
            var count = 0
            while (isNumberChar(peekChar())) {
                pos++
                count++
            }
            if (count == 0) {
                throw IOException("Expected JSON number")
            }
        }

        private fun expectLiteral(expected: String) {
            for (i in expected.indices) {
                if (nextChar() != expected[i].code) {
                    throw IOException("Expected JSON literal '$expected'")
                }
            }
        }

        private fun expectChar(expected: Char) {
            if (nextChar() != expected.code) {
                throw IOException("Expected '$expected' in JSON")
            }
        }

        private fun skipWhitespace() {
            while (true) {
                if (pos >= limit && !refill()) return
                while (pos < limit) {
                    when (buf[pos]) {
                        ' ', '\t', '\r', '\n' -> pos++
                        else -> return
                    }
                }
            }
        }

        private fun peekChar(): Int {
            if (pos >= limit && !refill()) return -1
            return buf[pos].code
        }

        private fun nextChar(): Int {
            if (pos >= limit && !refill()) return -1
            return buf[pos++].code
        }

        private fun refill(): Boolean {
            if (eof) return false
            val read = reader.read(buf, 0, buf.size)
            if (read <= 0) {
                eof = true
                pos = 0
                limit = 0
                return false
            }
            pos = 0
            limit = read
            return true
        }

        private fun isNumberChar(ch: Int): Boolean =
            ch in '0'.code..'9'.code ||
                ch == '-'.code ||
                ch == '+'.code ||
                ch == '.'.code ||
                ch == 'e'.code ||
                ch == 'E'.code

        private fun isScratchNotBlank(): Boolean {
            for (i in 0 until scratch.length) {
                if (!scratch[i].isWhitespace()) return true
            }
            return false
        }

        private fun scratchEquals(target: String): Boolean {
            if (scratch.length != target.length) return false
            for (i in target.indices) {
                if (scratch[i] != target[i]) return false
            }
            return true
        }

        private fun parseIntOrZero(sb: StringBuilder): Int {
            val len = sb.length
            if (len == 0) return 0
            var i = 0
            var negative = false
            if (sb[0] == '-') {
                negative = true
                i = 1
            } else if (sb[0] == '+') {
                i = 1
            }
            if (i >= len) return 0
            var acc = 0L
            while (i < len) {
                val c = sb[i]
                if (c !in '0'..'9') return 0
                acc = acc * 10 + (c - '0')
                if (acc > Int.MAX_VALUE.toLong() + 1L) return 0
                i++
            }
            val signed = if (negative) -acc else acc
            return if (signed in Int.MIN_VALUE..Int.MAX_VALUE) signed.toInt() else 0
        }

        private fun truncateList(
            list: ArrayList<String>,
            newSize: Int,
        ) {
            for (i in list.size - 1 downTo newSize) {
                list.removeAt(i)
            }
        }

        private companion object {
            const val KEY_OTHER = 0
            const val KEY_CONTENT = 1
            const val KEY_TEXT = 2
        }
    }

    companion object {
        private const val MAX_INDEX_BYTES = 16 * 1024 * 1024
        private const val MAX_TERM_BANK_BYTES = 64 * 1024 * 1024
        private const val PENDING_DICTIONARY_TITLE = ""
        private val defaultJson = Json { ignoreUnknownKeys = true }

        private fun indexEntry(
            expressionMap: HashMap<String, Any>,
            readingMap: HashMap<String, Any>,
            entry: YomitanTermEntry,
        ) {
            putBucketEntry(expressionMap, entry.expression, entry)
            if (entry.reading.isNotEmpty() && entry.reading != entry.expression) {
                putBucketEntry(readingMap, entry.reading, entry)
            }
        }

        private fun putBucketEntry(
            map: HashMap<String, Any>,
            key: String,
            entry: YomitanTermEntry,
        ) {
            when (val existing = map[key]) {
                null -> map[key] = entry
                is YomitanTermEntry -> {
                    val list = ArrayList<YomitanTermEntry>(2)
                    list.add(existing)
                    list.add(entry)
                    map[key] = list
                }
                is MutableList<*> -> {
                    @Suppress("UNCHECKED_CAST")
                    (existing as MutableList<YomitanTermEntry>).add(entry)
                }
            }
        }

        private fun mergeIndexMap(
            source: HashMap<String, Any>,
            target: HashMap<String, Any>,
        ) {
            for ((key, value) in source) {
                when (value) {
                    is YomitanTermEntry -> putBucketEntry(target, key, value)
                    is List<*> -> {
                        @Suppress("UNCHECKED_CAST")
                        for (item in value as List<YomitanTermEntry>) {
                            putBucketEntry(target, key, item)
                        }
                    }
                }
            }
        }

        private fun copyBucket(bucket: Any): List<YomitanTermEntry> =
            when (bucket) {
                is YomitanTermEntry -> Collections.singletonList(bucket)
                is List<*> -> {
                    @Suppress("UNCHECKED_CAST")
                    (bucket as List<YomitanTermEntry>).toList()
                }
                else -> emptyList()
            }

        private fun addBucketTo(
            bucket: Any,
            destination: MutableCollection<YomitanTermEntry>,
        ) {
            when (bucket) {
                is YomitanTermEntry -> destination.add(bucket)
                is List<*> -> {
                    @Suppress("UNCHECKED_CAST")
                    destination.addAll(bucket as List<YomitanTermEntry>)
                }
            }
        }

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
