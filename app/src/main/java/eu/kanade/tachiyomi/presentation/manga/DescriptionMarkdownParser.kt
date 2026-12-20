package eu.kanade.tachiyomi.presentation.manga

sealed interface DescriptionBlock {
    data class Heading(
        val level: Int,
        val inlines: List<DescriptionInline>,
    ) : DescriptionBlock

    data class Paragraph(
        val inlines: List<DescriptionInline>,
    ) : DescriptionBlock

    data class Image(
        val alt: String,
        val url: String,
    ) : DescriptionBlock

    data class CodeBlock(
        val code: String,
        val language: String?,
    ) : DescriptionBlock

    data class BlockQuote(
        val blocks: List<DescriptionBlock>,
    ) : DescriptionBlock

    data class ListItem(
        val inlines: List<DescriptionInline>,
        val ordered: Boolean,
        val number: Int,
        val depth: Int,
    ) : DescriptionBlock

    data object HorizontalRule : DescriptionBlock
}

sealed interface DescriptionInline {
    data class Text(
        val text: String,
    ) : DescriptionInline

    data class Strong(
        val children: List<DescriptionInline>,
    ) : DescriptionInline

    data class Emphasis(
        val children: List<DescriptionInline>,
    ) : DescriptionInline

    data class Strikethrough(
        val children: List<DescriptionInline>,
    ) : DescriptionInline

    data class Code(
        val code: String,
    ) : DescriptionInline

    data class Link(
        val label: List<DescriptionInline>,
        val url: String,
    ) : DescriptionInline

    data class Image(
        val alt: String,
        val url: String,
    ) : DescriptionInline
}

object DescriptionMarkdownParser {
    private const val MAX_INLINE_DEPTH = 16
    private const val MAX_LIST_DEPTH = 3
    private const val ESCAPABLE_CHARS = "\\`*_~[]()#+-.!><|{}\"'"

    private val fenceRegex = Regex("^ {0,3}(`{3,}|~{3,})(.*)$")
    private val hrRegex = Regex("^ {0,3}([-*_])(?:\\s*\\1){2,}\\s*$")
    private val headingRegex = Regex("^ {0,3}(#{1,6})(?:\\s+(.*?))?\\s*$")
    private val blockQuoteRegex = Regex("^ {0,3}> ?(.*)$")
    private val unorderedListRegex = Regex("^([ \\t]*)([-*+])\\s+(.*)$")
    private val orderedListRegex = Regex("^([ \\t]*)(\\d{1,9})[.)]\\s+(.*)$")
    private val trailingHashesRegex = Regex("\\s+#+\\s*$")
    private val multiWhitespaceRegex = Regex("\\s+")
    private val allowedLinkSchemes = setOf("http", "https", "mailto")

    fun parse(input: String): List<DescriptionBlock> {
        if (input.isBlank()) return emptyList()
        val lines = input.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        return parseLines(lines, 0)
    }

    fun toPlainText(input: String): String {
        if (input.isBlank()) return ""
        val blocks = parse(input)
        val out = StringBuilder()
        blocks.forEach { block ->
            appendBlockPlainText(block, out)
        }
        return out.toString().replace(multiWhitespaceRegex, " ").trim()
    }

    fun hasRichBlocks(blocks: List<DescriptionBlock>): Boolean =
        blocks.size > 1 ||
            blocks.any { block ->
                when (block) {
                    is DescriptionBlock.Paragraph -> containsImage(block.inlines)
                    else -> true
                }
            }

    fun sanitizeUrl(raw: String): String? {
        val trimmed =
            raw.trim().let {
                if (it.length >= 2 && it.startsWith('<') && it.endsWith('>')) {
                    it.substring(1, it.length - 1).trim()
                } else {
                    it
                }
            }
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it <= ' ' || it == '\u007F' }) return null

        val colonIndex = trimmed.indexOf(':')
        if (colonIndex <= 0) return null
        val scheme = trimmed.substring(0, colonIndex).lowercase()
        if (scheme !in allowedLinkSchemes) return null

        return when (scheme) {
            "http", "https" -> {
                if (!trimmed.substring(colonIndex + 1).startsWith("//")) return null
                val rest = trimmed.substring(colonIndex + 3)
                if (rest.isEmpty() || rest[0] == '/' || rest[0] == '?' || rest[0] == '#') return null
                trimmed
            }
            "mailto" -> {
                val address = trimmed.substring(colonIndex + 1)
                if (address.isEmpty() || !address.contains('@')) return null
                trimmed
            }
            else -> null
        }
    }

    fun sanitizeImageUrl(raw: String): String? {
        val sanitized = sanitizeUrl(raw) ?: return null
        val scheme = sanitized.substringBefore(':').lowercase()
        return if (scheme == "http" || scheme == "https") sanitized else null
    }

    internal fun parseInlines(
        text: String,
        depth: Int = 0,
    ): List<DescriptionInline> {
        if (text.isEmpty()) return emptyList()
        if (depth > MAX_INLINE_DEPTH) return listOf(DescriptionInline.Text(text))

        val result = mutableListOf<DescriptionInline>()
        val literal = StringBuilder()
        var i = 0

        fun flushLiteral() {
            if (literal.isNotEmpty()) {
                appendText(result, literal.toString())
                literal.clear()
            }
        }

        while (i < text.length) {
            val ch = text[i]

            if (ch == '\\' && i + 1 < text.length && text[i + 1] in ESCAPABLE_CHARS) {
                literal.append(text[i + 1])
                i += 2
                continue
            }

            if (ch == '`') {
                val parsed = parseCodeSpan(text, i)
                if (parsed != null) {
                    flushLiteral()
                    result.add(DescriptionInline.Code(parsed.first))
                    i = parsed.second
                    continue
                }
                val runEnd = countRun(text, i, '`')
                literal.append(text, i, runEnd)
                i = runEnd
                continue
            }

            if (ch == '!' && i + 1 < text.length && text[i + 1] == '[') {
                val parsed = parseImage(text, i)
                if (parsed != null) {
                    flushLiteral()
                    val imageNode = parsed.first
                    if (imageNode != null) {
                        result.add(imageNode)
                    } else if (parsed.third.isNotEmpty()) {
                        appendText(result, parsed.third)
                    }
                    i = parsed.second
                    continue
                }
            }

            if (ch == '[') {
                val parsed = parseLink(text, i, depth)
                if (parsed != null) {
                    flushLiteral()
                    parsed.first.forEach { node ->
                        if (node is DescriptionInline.Text) {
                            appendText(result, node.text)
                        } else {
                            result.add(node)
                        }
                    }
                    i = parsed.second
                    continue
                }
            }

            if (ch == '<') {
                val parsed = parseAngleAutolink(text, i)
                if (parsed != null) {
                    flushLiteral()
                    result.add(parsed.first)
                    i = parsed.second
                    continue
                }
            }

            if ((ch == 'h' || ch == 'H') && isBareUrlBoundary(text, i)) {
                val parsed = parseBareUrl(text, i)
                if (parsed != null) {
                    flushLiteral()
                    result.add(parsed.first)
                    i = parsed.second
                    continue
                }
            }

            if (ch == '~' && i + 1 < text.length && text[i + 1] == '~') {
                val close = findClosingRun(text, i + 2, '~', 2, allowLonger = false)
                if (close != null && close > i + 2) {
                    val inner = text.substring(i + 2, close)
                    flushLiteral()
                    result.add(DescriptionInline.Strikethrough(parseInlines(inner, depth + 1)))
                    i = close + 2
                    continue
                }
            }

            if (ch == '*' || ch == '_') {
                val parsed = parseEmphasisOrStrong(text, i, ch, depth)
                if (parsed != null) {
                    flushLiteral()
                    result.add(parsed.first)
                    i = parsed.second
                    continue
                }
            }

            literal.append(ch)
            i++
        }

        flushLiteral()
        return result
    }

    private fun parseLines(
        lines: List<String>,
        depth: Int,
    ): List<DescriptionBlock> {
        if (depth > MAX_INLINE_DEPTH) {
            return lines
                .filter { it.isNotBlank() }
                .map { DescriptionBlock.Paragraph(listOf(DescriptionInline.Text(it))) }
        }

        val blocks = mutableListOf<DescriptionBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) {
                i++
                continue
            }

            val fenceMatch = fenceRegex.matchEntire(line)
            if (fenceMatch != null) {
                val fence = fenceMatch.groupValues[1]
                val fenceChar = fence[0]
                val fenceLen = fence.length
                val info = fenceMatch.groupValues[2].trim().takeIf { it.isNotEmpty() }
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size) {
                    val candidate = lines[i]
                    if (isClosingFence(candidate, fenceChar, fenceLen)) {
                        i++
                        break
                    }
                    codeLines.add(candidate)
                    i++
                }
                blocks.add(DescriptionBlock.CodeBlock(codeLines.joinToString("\n"), info))
                continue
            }

            if (hrRegex.matches(line)) {
                blocks.add(DescriptionBlock.HorizontalRule)
                i++
                continue
            }

            val headingMatch = headingRegex.matchEntire(line)
            if (headingMatch != null) {
                val level = headingMatch.groupValues[1].length
                val rawContent = headingMatch.groupValues[2].replace(trailingHashesRegex, "").trim()
                blocks.add(DescriptionBlock.Heading(level, parseInlines(rawContent)))
                i++
                continue
            }

            if (blockQuoteRegex.matches(line)) {
                val innerLines = mutableListOf<String>()
                while (i < lines.size) {
                    val match = blockQuoteRegex.matchEntire(lines[i]) ?: break
                    innerLines.add(match.groupValues[1])
                    i++
                }
                blocks.add(DescriptionBlock.BlockQuote(parseLines(innerLines, depth + 1)))
                continue
            }

            val unorderedMatch = unorderedListRegex.matchEntire(line)
            if (unorderedMatch != null) {
                val listDepth = computeIndentDepth(unorderedMatch.groupValues[1])
                val content = unorderedMatch.groupValues[3]
                blocks.add(
                    DescriptionBlock.ListItem(
                        inlines = parseInlines(content),
                        ordered = false,
                        number = 0,
                        depth = listDepth,
                    ),
                )
                i++
                continue
            }

            val orderedMatch = orderedListRegex.matchEntire(line)
            if (orderedMatch != null) {
                val listDepth = computeIndentDepth(orderedMatch.groupValues[1])
                val number = orderedMatch.groupValues[2].toIntOrNull() ?: 1
                val content = orderedMatch.groupValues[3]
                blocks.add(
                    DescriptionBlock.ListItem(
                        inlines = parseInlines(content),
                        ordered = true,
                        number = number,
                        depth = listDepth,
                    ),
                )
                i++
                continue
            }

            val paragraphLines = mutableListOf<String>()
            while (i < lines.size) {
                val current = lines[i]
                if (current.isBlank()) break
                if (paragraphLines.isNotEmpty() && isBlockStarter(current)) break
                paragraphLines.add(current.trimEnd())
                i++
            }
            val paragraphText = paragraphLines.joinToString("\n").trim()
            if (paragraphText.isNotEmpty()) {
                val inlines = parseInlines(paragraphText)
                val onlyImages =
                    inlines.isNotEmpty() &&
                        inlines.any { it is DescriptionInline.Image } &&
                        inlines.all {
                            it is DescriptionInline.Image || (it is DescriptionInline.Text && it.text.isBlank())
                        }
                if (onlyImages) {
                    inlines.filterIsInstance<DescriptionInline.Image>().forEach { img ->
                        blocks.add(DescriptionBlock.Image(alt = img.alt, url = img.url))
                    }
                } else {
                    blocks.add(DescriptionBlock.Paragraph(inlines))
                }
            }
        }

        return blocks
    }

    private fun isClosingFence(
        line: String,
        fenceChar: Char,
        fenceLen: Int,
    ): Boolean {
        val trimmed = line.trimStart(' ')
        if (line.length - trimmed.length > 3) return false
        val runEnd = countRun(trimmed, 0, fenceChar)
        return runEnd >= fenceLen && trimmed.substring(runEnd).isBlank()
    }

    private fun isBlockStarter(line: String): Boolean =
        fenceRegex.matches(line) ||
            hrRegex.matches(line) ||
            headingRegex.matches(line) ||
            blockQuoteRegex.matches(line) ||
            unorderedListRegex.matches(line) ||
            orderedListRegex.matches(line)

    private fun computeIndentDepth(indent: String): Int {
        var spaces = 0
        for (ch in indent) {
            spaces += if (ch == '\t') 2 else 1
        }
        return (spaces / 2).coerceAtMost(MAX_LIST_DEPTH)
    }

    private fun parseCodeSpan(
        text: String,
        start: Int,
    ): Pair<String, Int>? {
        val fenceEnd = countRun(text, start, '`')
        val tickCount = fenceEnd - start
        var i = fenceEnd
        while (i < text.length) {
            if (text[i] == '`') {
                val closeEnd = countRun(text, i, '`')
                if (closeEnd - i == tickCount) {
                    var content = text.substring(fenceEnd, i)
                    if (content.length >= 2 && content.first() == ' ' && content.last() == ' ' && content.isNotBlank()) {
                        content = content.substring(1, content.length - 1)
                    }
                    return content to closeEnd
                }
                i = closeEnd
            } else {
                i++
            }
        }
        return null
    }

    private fun parseImage(
        text: String,
        start: Int,
    ): Triple<DescriptionInline.Image?, Int, String>? {
        val bracketClose = findMatchingBracket(text, start + 1) ?: return null
        if (bracketClose + 1 >= text.length || text[bracketClose + 1] != '(') return null
        val destResult = parseLinkDestination(text, bracketClose + 2) ?: return null
        val alt = text.substring(start + 2, bracketClose).replace("\\", "").trim()
        val sanitizedUrl = sanitizeImageUrl(destResult.first)
        return Triple(
            sanitizedUrl?.let { DescriptionInline.Image(alt = alt, url = it) },
            destResult.second,
            alt,
        )
    }

    private fun parseLink(
        text: String,
        start: Int,
        depth: Int,
    ): Pair<List<DescriptionInline>, Int>? {
        val bracketClose = findMatchingBracket(text, start) ?: return null
        if (bracketClose + 1 >= text.length || text[bracketClose + 1] != '(') return null
        val destResult = parseLinkDestination(text, bracketClose + 2) ?: return null
        val rawLabel = text.substring(start + 1, bracketClose)
        val labelInlines = parseInlines(rawLabel, depth + 1)
        val sanitizedUrl = sanitizeUrl(destResult.first)
        val nodes =
            if (sanitizedUrl != null) {
                val resolvedLabel = labelInlines.ifEmpty { listOf(DescriptionInline.Text(sanitizedUrl)) }
                listOf(DescriptionInline.Link(resolvedLabel, sanitizedUrl))
            } else {
                labelInlines
            }
        return nodes to destResult.second
    }

    private fun findMatchingBracket(
        text: String,
        openIndex: Int,
    ): Int? {
        var nesting = 0
        var i = openIndex
        while (i < text.length) {
            val ch = text[i]
            if (ch == '\\' && i + 1 < text.length) {
                i += 2
                continue
            }
            if (ch == '`') {
                val codeSpan = parseCodeSpan(text, i)
                if (codeSpan != null) {
                    i = codeSpan.second
                    continue
                }
            }
            when (ch) {
                '[' -> nesting++
                ']' -> {
                    nesting--
                    if (nesting == 0) return i
                }
            }
            i++
        }
        return null
    }

    private fun parseLinkDestination(
        text: String,
        start: Int,
    ): Pair<String, Int>? {
        var i = start
        while (i < text.length && text[i].isWhitespace()) i++
        if (i >= text.length) return null

        val url: String
        if (text[i] == '<') {
            val closeAngle = text.indexOf('>', i + 1)
            if (closeAngle == -1) return null
            url = text.substring(i + 1, closeAngle)
            i = closeAngle + 1
        } else {
            val urlStart = i
            var parenDepth = 0
            while (i < text.length) {
                val ch = text[i]
                if (ch == '\\' && i + 1 < text.length) {
                    i += 2
                    continue
                }
                if (ch == '(') {
                    parenDepth++
                } else if (ch == ')') {
                    if (parenDepth == 0) break
                    parenDepth--
                } else if (ch.isWhitespace()) {
                    break
                }
                i++
            }
            url = text.substring(urlStart, i)
        }

        while (i < text.length && text[i].isWhitespace()) i++
        if (i < text.length && (text[i] == '"' || text[i] == '\'')) {
            val quote = text[i]
            i++
            while (i < text.length && text[i] != quote) {
                if (text[i] == '\\' && i + 1 < text.length) {
                    i += 2
                } else {
                    i++
                }
            }
            if (i >= text.length) return null
            i++
            while (i < text.length && text[i].isWhitespace()) i++
        }

        if (i >= text.length || text[i] != ')') return null
        return url to (i + 1)
    }

    private fun parseAngleAutolink(
        text: String,
        start: Int,
    ): Pair<DescriptionInline.Link, Int>? {
        val close = text.indexOf('>', start + 1)
        if (close == -1) return null
        val inner = text.substring(start + 1, close)
        if (inner.any { it.isWhitespace() }) return null
        val sanitized = sanitizeUrl(inner) ?: return null
        return DescriptionInline.Link(listOf(DescriptionInline.Text(inner)), sanitized) to (close + 1)
    }

    private fun isBareUrlBoundary(
        text: String,
        index: Int,
    ): Boolean {
        if (index == 0) return true
        val prev = text[index - 1]
        return prev.isWhitespace() || prev in "([>\"'"
    }

    private fun parseBareUrl(
        text: String,
        start: Int,
    ): Pair<DescriptionInline.Link, Int>? {
        val matchesScheme =
            text.regionMatches(start, "https://", 0, 8, ignoreCase = true) ||
                text.regionMatches(start, "http://", 0, 7, ignoreCase = true)
        if (!matchesScheme) return null

        var end = start
        while (end < text.length) {
            val ch = text[end]
            if (ch.isWhitespace() || ch == '<' || ch == '>' || ch == '"') break
            end++
        }

        var candidate = text.substring(start, end)
        while (candidate.isNotEmpty()) {
            val last = candidate.last()
            if (last in ".,;:!?") {
                candidate = candidate.dropLast(1)
            } else if (last == ')' && candidate.count { it == ')' } > candidate.count { it == '(' }) {
                candidate = candidate.dropLast(1)
            } else if (last == ']' && candidate.count { it == ']' } > candidate.count { it == '[' }) {
                candidate = candidate.dropLast(1)
            } else {
                break
            }
        }

        val sanitized = sanitizeUrl(candidate) ?: return null
        return DescriptionInline.Link(listOf(DescriptionInline.Text(sanitized)), sanitized) to (start + candidate.length)
    }

    private fun parseEmphasisOrStrong(
        text: String,
        start: Int,
        marker: Char,
        depth: Int,
    ): Pair<DescriptionInline, Int>? {
        val runLen = countRun(text, start, marker) - start
        if (marker == '_' && start > 0 && text[start - 1].isLetterOrDigit()) return null
        if (start + runLen >= text.length || text[start + runLen].isWhitespace()) return null

        if (runLen >= 3) {
            val close = findClosingRun(text, start + 3, marker, 3, allowLonger = true, guardIntraword = marker == '_')
            if (close != null && close > start + 3) {
                val inner = text.substring(start + 3, close)
                val children = parseInlines(inner, depth + 1)
                return DescriptionInline.Strong(listOf(DescriptionInline.Emphasis(children))) to (close + 3)
            }
        }

        if (runLen >= 2) {
            val close = findClosingRun(text, start + 2, marker, 2, allowLonger = true, guardIntraword = marker == '_')
            if (close != null && close > start + 2) {
                val closeRunLen = countRun(text, close, marker) - close
                val actualClose = if (closeRunLen == 3) close + 1 else close
                val inner = text.substring(start + 2, actualClose)
                return DescriptionInline.Strong(parseInlines(inner, depth + 1)) to (actualClose + 2)
            }
        }

        val close = findClosingRun(text, start + 1, marker, 1, allowLonger = true, guardIntraword = marker == '_')
        if (close != null && close > start + 1) {
            val closeRunLen = countRun(text, close, marker) - close
            val actualClose = if (closeRunLen >= 3) close + closeRunLen - 1 else close
            val inner = text.substring(start + 1, actualClose)
            return DescriptionInline.Emphasis(parseInlines(inner, depth + 1)) to (actualClose + 1)
        }

        return null
    }

    private fun findClosingRun(
        text: String,
        start: Int,
        marker: Char,
        requiredLen: Int,
        allowLonger: Boolean,
        guardIntraword: Boolean = false,
    ): Int? {
        var i = start
        while (i < text.length) {
            val ch = text[i]
            if (ch == '\\' && i + 1 < text.length) {
                i += 2
                continue
            }
            if (ch == '`') {
                val codeSpan = parseCodeSpan(text, i)
                if (codeSpan != null) {
                    i = codeSpan.second
                    continue
                }
            }
            if (ch == marker) {
                val runEnd = countRun(text, i, marker)
                val runLen = runEnd - i
                val matchesLen = if (allowLonger) runLen >= requiredLen else runLen == requiredLen
                val notPrecededBySpace = i > start && !text[i - 1].isWhitespace()
                val intrawordOk = !guardIntraword || runEnd >= text.length || !text[runEnd].isLetterOrDigit()
                val skipDoubleForSingle = requiredLen == 1 && runLen == 2
                if (matchesLen && !skipDoubleForSingle && notPrecededBySpace && intrawordOk) {
                    return i
                }
                i = runEnd
                continue
            }
            i++
        }
        return null
    }

    private fun countRun(
        text: String,
        start: Int,
        ch: Char,
    ): Int {
        var i = start
        while (i < text.length && text[i] == ch) i++
        return i
    }

    private fun appendText(
        target: MutableList<DescriptionInline>,
        value: String,
    ) {
        if (value.isEmpty()) return
        val last = target.lastOrNull()
        if (last is DescriptionInline.Text) {
            target[target.lastIndex] = DescriptionInline.Text(last.text + value)
        } else {
            target.add(DescriptionInline.Text(value))
        }
    }

    private fun containsImage(inlines: List<DescriptionInline>): Boolean =
        inlines.any { inline ->
            when (inline) {
                is DescriptionInline.Image -> true
                is DescriptionInline.Strong -> containsImage(inline.children)
                is DescriptionInline.Emphasis -> containsImage(inline.children)
                is DescriptionInline.Strikethrough -> containsImage(inline.children)
                is DescriptionInline.Link -> containsImage(inline.label)
                else -> false
            }
        }

    private fun appendBlockPlainText(
        block: DescriptionBlock,
        out: StringBuilder,
    ) {
        when (block) {
            is DescriptionBlock.Heading -> {
                appendSpacer(out)
                appendInlinesPlainText(block.inlines, out)
            }
            is DescriptionBlock.Paragraph -> {
                appendSpacer(out)
                appendInlinesPlainText(block.inlines, out)
            }
            is DescriptionBlock.Image -> {
                if (block.alt.isNotBlank()) {
                    appendSpacer(out)
                    out.append(block.alt)
                }
            }
            is DescriptionBlock.CodeBlock -> {
                if (block.code.isNotBlank()) {
                    appendSpacer(out)
                    out.append(block.code)
                }
            }
            is DescriptionBlock.BlockQuote -> {
                block.blocks.forEach { appendBlockPlainText(it, out) }
            }
            is DescriptionBlock.ListItem -> {
                appendSpacer(out)
                appendInlinesPlainText(block.inlines, out)
            }
            DescriptionBlock.HorizontalRule -> Unit
        }
    }

    private fun appendInlinesPlainText(
        inlines: List<DescriptionInline>,
        out: StringBuilder,
    ) {
        inlines.forEach { inline ->
            when (inline) {
                is DescriptionInline.Text -> out.append(inline.text)
                is DescriptionInline.Strong -> appendInlinesPlainText(inline.children, out)
                is DescriptionInline.Emphasis -> appendInlinesPlainText(inline.children, out)
                is DescriptionInline.Strikethrough -> appendInlinesPlainText(inline.children, out)
                is DescriptionInline.Code -> out.append(inline.code)
                is DescriptionInline.Link -> appendInlinesPlainText(inline.label, out)
                is DescriptionInline.Image -> {
                    if (inline.alt.isNotBlank()) {
                        out.append(inline.alt)
                    }
                }
            }
        }
    }

    private fun appendSpacer(out: StringBuilder) {
        if (out.isNotEmpty() && !out.last().isWhitespace()) {
            out.append(' ')
        }
    }
}
