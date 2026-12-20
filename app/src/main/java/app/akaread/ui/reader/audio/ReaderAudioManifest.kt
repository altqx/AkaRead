package app.akaread.ui.reader.audio

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull

data class BgmCue(
    val trackPath: String?,
    val volume: Float = 1f,
    val loop: Boolean = true,
    val pageRanges: List<IntRange> = emptyList(),
    val pageNames: Set<String> = emptySet(),
    val isDefault: Boolean = false,
)

data class SfxCue(
    val trackPath: String,
    val volume: Float = 1f,
    val pageRanges: List<IntRange> = emptyList(),
    val pageNames: Set<String> = emptySet(),
)

data class PageAudioCue(
    val bgmKey: String?,
    val bgmVolumeMultiplier: Float = 1f,
    val bgmLoop: Boolean = true,
    val sfxKeys: List<SfxCue> = emptyList(),
)

sealed class TrackTransition {
    data object KeepPlaying : TrackTransition()

    data class Switch(
        val nextTrackKey: String,
    ) : TrackTransition()

    data object Stop : TrackTransition()
}

data class ReaderAudioManifest(
    val bgmCues: List<BgmCue> = emptyList(),
    val sfxCues: List<SfxCue> = emptyList(),
) {
    val hasEntries: Boolean
        get() = bgmCues.any { it.trackPath != null } || sfxCues.isNotEmpty()

    fun resolveBgm(
        pageIndex: Int,
        pageName: String?,
    ): BgmCue? {
        if (bgmCues.isEmpty()) return null
        val normalizedNames = normalizedPageNameCandidates(pageName)

        if (normalizedNames.isNotEmpty()) {
            val fileMatch =
                bgmCues.lastOrNull { cue ->
                    cue.pageNames.any { it in normalizedNames }
                }
            if (fileMatch != null) return fileMatch
        }

        var bestRangeCue: BgmCue? = null
        var bestSpan = Long.MAX_VALUE
        for (cue in bgmCues) {
            for (range in cue.pageRanges) {
                if (pageIndex in range) {
                    val span = range.last.toLong() - range.first.toLong()
                    if (span <= bestSpan) {
                        bestSpan = span
                        bestRangeCue = cue
                    }
                }
            }
        }
        if (bestRangeCue != null) return bestRangeCue

        return bgmCues.lastOrNull { it.isDefault }
    }

    fun resolveSfx(
        pageIndex: Int,
        pageName: String?,
    ): List<SfxCue> {
        if (sfxCues.isEmpty()) return emptyList()
        val normalizedNames = normalizedPageNameCandidates(pageName)
        return sfxCues.filter { cue ->
            cue.pageRanges.any { pageIndex in it } ||
                (normalizedNames.isNotEmpty() && cue.pageNames.any { it in normalizedNames })
        }
    }

    companion object {
        const val BGM_SIDECAR = "bgm.json"
        const val OST_SIDECAR = "ost.json"
        const val SFX_SIDECAR = "sfx.json"

        val EMPTY = ReaderAudioManifest()

        private val json = Json { ignoreUnknownKeys = true }
        private val rangeRegex = Regex("^(\\d+)\\s*-\\s*(\\d*)$")
        private val singleIntRegex = Regex("^\\d+$")
        private val trackListKeys = setOf("tracks", "cues", "bgm", "ost", "sfx")
        private val metadataKeys = setOf("zerobased", "indexbase", "version")

        fun isBgmSidecarName(name: String): Boolean {
            val base = name.substringAfterLast('/').lowercase()
            return base == BGM_SIDECAR || base == OST_SIDECAR
        }

        fun isSfxSidecarName(name: String): Boolean = name.substringAfterLast('/').lowercase() == SFX_SIDECAR

        fun parse(
            bgmJson: String? = null,
            sfxJson: String? = null,
        ): ReaderAudioManifest {
            val bgmCues = bgmJson?.let(::parseBgmCues).orEmpty()
            val sfxCues = sfxJson?.let(::parseSfxCues).orEmpty()
            if (bgmCues.isEmpty() && sfxCues.isEmpty()) return EMPTY
            return ReaderAudioManifest(bgmCues = bgmCues, sfxCues = sfxCues)
        }

        fun parseBgmJson(rawJson: String): ReaderAudioManifest = parse(bgmJson = rawJson)

        fun parseSfxJson(rawJson: String): ReaderAudioManifest = parse(sfxJson = rawJson)

        private data class RawCue(
            val trackPath: String?,
            val isExplicitStop: Boolean,
            val volume: Float,
            val loop: Boolean,
            val rawRanges: List<IntRange>,
            val pageNames: Set<String>,
            val isDefault: Boolean,
        )

        private data class ParseResult(
            val rawCues: List<RawCue>,
            val explicitZeroBased: Boolean?,
            val sawZeroKey: Boolean,
        )

        private fun parseBgmCues(rawJson: String): List<BgmCue> {
            val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
            val parsed = extractRawCues(root, defaultLoop = true, allowSilence = true)
            if (parsed.rawCues.isEmpty()) return emptyList()
            val offset = computeIndexOffset(parsed)
            return parsed.rawCues.mapNotNull { raw ->
                val adjustedRanges = adjustRanges(raw.rawRanges, offset)
                if (adjustedRanges.isEmpty() && raw.pageNames.isEmpty() && !raw.isDefault) return@mapNotNull null
                BgmCue(
                    trackPath = raw.trackPath,
                    volume = raw.volume,
                    loop = raw.loop,
                    pageRanges = adjustedRanges,
                    pageNames = raw.pageNames,
                    isDefault = raw.isDefault,
                )
            }
        }

        private fun parseSfxCues(rawJson: String): List<SfxCue> {
            val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
            val parsed = extractRawCues(root, defaultLoop = false, allowSilence = false)
            if (parsed.rawCues.isEmpty()) return emptyList()
            val offset = computeIndexOffset(parsed)
            return parsed.rawCues.mapNotNull { raw ->
                val path = raw.trackPath ?: return@mapNotNull null
                val adjustedRanges = adjustRanges(raw.rawRanges, offset)
                if (adjustedRanges.isEmpty() && raw.pageNames.isEmpty()) return@mapNotNull null
                SfxCue(
                    trackPath = path,
                    volume = raw.volume,
                    pageRanges = adjustedRanges,
                    pageNames = raw.pageNames,
                )
            }
        }

        private fun extractRawCues(
            root: JsonElement,
            defaultLoop: Boolean,
            allowSilence: Boolean,
        ): ParseResult {
            var sawZeroKey = false
            return when (root) {
                is JsonArray -> {
                    val cues =
                        root.mapNotNull { element ->
                            (element as? JsonObject)?.let { obj ->
                                if (objectMentionsZeroPage(obj)) sawZeroKey = true
                                parseTrackObject(obj, defaultLoop, allowSilence)
                            }
                        }
                    ParseResult(cues, explicitZeroBased = null, sawZeroKey = sawZeroKey)
                }
                is JsonObject -> {
                    val explicitZeroBased = parseExplicitZeroBased(root)
                    val cues = mutableListOf<RawCue>()
                    for ((key, value) in root) {
                        val lowerKey = key.lowercase()
                        if (lowerKey in metadataKeys) continue
                        if (lowerKey in trackListKeys && value is JsonArray) {
                            value.forEach { element ->
                                (element as? JsonObject)?.let { obj ->
                                    if (objectMentionsZeroPage(obj)) sawZeroKey = true
                                    parseTrackObject(obj, defaultLoop, allowSilence)?.let(cues::add)
                                }
                            }
                            continue
                        }
                        if (keyMentionsZeroPage(key)) sawZeroKey = true
                        parseMapEntry(key, value, defaultLoop, allowSilence, cues)
                    }
                    ParseResult(cues, explicitZeroBased = explicitZeroBased, sawZeroKey = sawZeroKey)
                }
                else -> ParseResult(emptyList(), explicitZeroBased = null, sawZeroKey = false)
            }
        }

        private fun keyMentionsZeroPage(key: String): Boolean {
            val trimmed = key.trim()
            if (singleIntRegex.matches(trimmed)) return trimmed.toIntOrNull() == 0
            val match = rangeRegex.matchEntire(trimmed) ?: return false
            val start = match.groupValues[1].toIntOrNull()
            val end = match.groupValues[2].toIntOrNull()
            return start == 0 || end == 0
        }

        private fun objectMentionsZeroPage(obj: JsonObject): Boolean {
            val start = (obj["startPage"] ?: obj["start"] ?: obj["from"])?.let { (it as? JsonPrimitive)?.intOrNull }
            val end = (obj["endPage"] ?: obj["end"] ?: obj["to"])?.let { (it as? JsonPrimitive)?.intOrNull }
            if (start == 0 || end == 0) return true
            val page = obj["page"] as? JsonPrimitive
            if (page != null && (page.intOrNull == 0 || page.contentOrNull?.let(::keyMentionsZeroPage) == true)) {
                return true
            }
            val pages = obj["pages"] as? JsonArray ?: return false
            return pages.any { element ->
                val p = element as? JsonPrimitive ?: return@any false
                p.intOrNull == 0 || p.contentOrNull?.let(::keyMentionsZeroPage) == true
            }
        }

        private fun parseExplicitZeroBased(obj: JsonObject): Boolean? {
            val zeroBased = (obj["zeroBased"] as? JsonPrimitive)?.booleanOrNull
            if (zeroBased != null) return zeroBased
            val indexBase = (obj["indexBase"] as? JsonPrimitive)?.intOrNull
            return when (indexBase) {
                0 -> true
                1 -> false
                else -> null
            }
        }

        private fun parseMapEntry(
            key: String,
            value: JsonElement,
            defaultLoop: Boolean,
            allowSilence: Boolean,
            out: MutableList<RawCue>,
        ) {
            val trimmedKey = key.trim()
            if (trimmedKey.isEmpty()) return

            var isDefault = false
            val ranges = mutableListOf<IntRange>()
            val names = mutableSetOf<String>()

            when {
                trimmedKey == "*" || trimmedKey.equals("default", ignoreCase = true) -> isDefault = true
                singleIntRegex.matches(trimmedKey) -> {
                    val idx = trimmedKey.toIntOrNull() ?: return
                    ranges.add(idx..idx)
                }
                rangeRegex.matches(trimmedKey) -> {
                    val match = rangeRegex.matchEntire(trimmedKey) ?: return
                    val start = match.groupValues[1].toIntOrNull() ?: return
                    val endRaw = match.groupValues[2]
                    val end = if (endRaw.isEmpty()) Int.MAX_VALUE else endRaw.toIntOrNull() ?: return
                    if (end >= start) {
                        ranges.add(start..end)
                    }
                }
                else -> names.add(trimmedKey.substringAfterLast('/').lowercase())
            }

            if (!isDefault && ranges.isEmpty() && names.isEmpty()) return

            val elements = if (value is JsonArray) value.toList() else listOf(value)
            for (element in elements) {
                val spec = parseValueSpec(element, defaultLoop, allowSilence) ?: continue
                out.add(
                    RawCue(
                        trackPath = spec.trackPath,
                        isExplicitStop = spec.isExplicitStop,
                        volume = spec.volume,
                        loop = spec.loop,
                        rawRanges = ranges,
                        pageNames = names,
                        isDefault = isDefault,
                    ),
                )
            }
        }

        private fun parseTrackObject(
            obj: JsonObject,
            defaultLoop: Boolean,
            allowSilence: Boolean,
        ): RawCue? {
            val spec = parseValueSpec(obj, defaultLoop, allowSilence) ?: return null
            val ranges = mutableListOf<IntRange>()
            val names = mutableSetOf<String>()
            val isDefault = (obj["default"] as? JsonPrimitive)?.booleanOrNull == true

            val startPage =
                (obj["startPage"] ?: obj["start"] ?: obj["from"])?.let { (it as? JsonPrimitive)?.intOrNull }
            val endPage =
                (obj["endPage"] ?: obj["end"] ?: obj["to"])?.let { (it as? JsonPrimitive)?.intOrNull }
            if (startPage != null && startPage >= 0) {
                val resolvedEnd = endPage ?: Int.MAX_VALUE
                if (resolvedEnd >= startPage) {
                    ranges.add(startPage..resolvedEnd)
                }
            }

            obj["page"]?.let { parsePageSelector(it, ranges, names) }
            (obj["pages"] as? JsonArray)?.forEach { parsePageSelector(it, ranges, names) }

            if (!isDefault && ranges.isEmpty() && names.isEmpty()) return null
            return RawCue(
                trackPath = spec.trackPath,
                isExplicitStop = spec.isExplicitStop,
                volume = spec.volume,
                loop = spec.loop,
                rawRanges = ranges,
                pageNames = names,
                isDefault = isDefault,
            )
        }

        private fun parsePageSelector(
            element: JsonElement,
            ranges: MutableList<IntRange>,
            names: MutableSet<String>,
        ) {
            val primitive = element as? JsonPrimitive ?: return
            val intVal = primitive.intOrNull
            if (intVal != null) {
                if (intVal >= 0) ranges.add(intVal..intVal)
                return
            }
            val text = primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return
            when {
                singleIntRegex.matches(text) -> text.toIntOrNull()?.let { ranges.add(it..it) }
                rangeRegex.matches(text) -> {
                    val match = rangeRegex.matchEntire(text) ?: return
                    val start = match.groupValues[1].toIntOrNull() ?: return
                    val endRaw = match.groupValues[2]
                    val end = if (endRaw.isEmpty()) Int.MAX_VALUE else endRaw.toIntOrNull() ?: return
                    if (end >= start) ranges.add(start..end)
                }
                else -> names.add(text.substringAfterLast('/').lowercase())
            }
        }

        private data class AudioSpec(
            val trackPath: String?,
            val isExplicitStop: Boolean,
            val volume: Float,
            val loop: Boolean,
        )

        private fun parseValueSpec(
            element: JsonElement,
            defaultLoop: Boolean,
            allowSilence: Boolean,
        ): AudioSpec? =
            when (element) {
                is JsonNull ->
                    if (allowSilence) {
                        AudioSpec(trackPath = null, isExplicitStop = true, volume = 1f, loop = defaultLoop)
                    } else {
                        null
                    }
                is JsonPrimitive -> {
                    if (!element.isString) return null
                    val raw = element.content
                    if (raw.isBlank()) {
                        if (allowSilence) {
                            AudioSpec(trackPath = null, isExplicitStop = true, volume = 1f, loop = defaultLoop)
                        } else {
                            null
                        }
                    } else {
                        val safe = resolveRelativeAudioPath(raw) ?: return null
                        AudioSpec(trackPath = safe, isExplicitStop = false, volume = 1f, loop = defaultLoop)
                    }
                }
                is JsonObject -> {
                    val pathElement =
                        element["file"]
                            ?: element["src"]
                            ?: element["track"]
                            ?: element["path"]
                            ?: element["url"]
                    val volume = ((element["volume"] as? JsonPrimitive)?.floatOrNull ?: 1f).coerceIn(0f, 1f)
                    val loop = (element["loop"] as? JsonPrimitive)?.booleanOrNull ?: defaultLoop
                    when (pathElement) {
                        null, is JsonNull ->
                            if (allowSilence && pathElement is JsonNull) {
                                AudioSpec(trackPath = null, isExplicitStop = true, volume = volume, loop = loop)
                            } else {
                                null
                            }
                        is JsonPrimitive -> {
                            if (!pathElement.isString) return null
                            val raw = pathElement.content
                            if (raw.isBlank()) {
                                if (allowSilence) {
                                    AudioSpec(trackPath = null, isExplicitStop = true, volume = volume, loop = loop)
                                } else {
                                    null
                                }
                            } else {
                                val safe = resolveRelativeAudioPath(raw) ?: return null
                                AudioSpec(trackPath = safe, isExplicitStop = false, volume = volume, loop = loop)
                            }
                        }
                        else -> null
                    }
                }
                else -> null
            }

        private fun computeIndexOffset(parsed: ParseResult): Int {
            parsed.explicitZeroBased?.let { return if (it) 0 else -1 }
            if (parsed.sawZeroKey) return 0
            val allRanges = parsed.rawCues.flatMap { it.rawRanges }
            if (allRanges.isEmpty()) return 0
            val hasZero = allRanges.any { it.first == 0 || it.last == 0 }
            return if (hasZero) 0 else -1
        }

        private fun adjustRanges(
            ranges: List<IntRange>,
            offset: Int,
        ): List<IntRange> {
            if (offset == 0) return ranges
            return ranges.mapNotNull { range ->
                val start = (range.first + offset).coerceAtLeast(0)
                val end = if (range.last == Int.MAX_VALUE) Int.MAX_VALUE else range.last + offset
                if (end >= start) start..end else null
            }
        }

        private fun normalizedPageNameCandidates(pageName: String?): Set<String> {
            val trimmed = pageName?.trim()?.takeIf { it.isNotEmpty() } ?: return emptySet()
            val normalized = trimmed.replace('\\', '/').trimStart('/').lowercase()
            val base = normalized.substringAfterLast('/')
            return if (base == normalized) setOf(normalized) else setOf(normalized, base)
        }
    }
}

fun resolveRelativeAudioPath(rawPath: String): String? {
    val trimmed = rawPath.trim()
    if (trimmed.isEmpty()) return null
    if ('\u0000' in trimmed || '\\' in trimmed) return null
    if (trimmed.startsWith("/")) return null
    if ("://" in trimmed) return null
    if (trimmed.length >= 2 && trimmed[1] == ':') return null

    val segments = mutableListOf<String>()
    for (segment in trimmed.split('/')) {
        when (segment) {
            "", "." -> continue
            ".." -> return null
            else -> segments.add(segment)
        }
    }
    if (segments.isEmpty()) return null
    return segments.joinToString("/")
}

fun resolvePageAudioState(
    pageIndex: Int,
    pageName: String?,
    pageMusicKey: String?,
    manifest: ReaderAudioManifest?,
): PageAudioCue {
    val sfxKeys = manifest?.resolveSfx(pageIndex, pageName).orEmpty()
    val explicitMusicKey = pageMusicKey?.trim()?.takeIf { it.isNotEmpty() }
    if (explicitMusicKey != null) {
        return PageAudioCue(
            bgmKey = explicitMusicKey,
            bgmVolumeMultiplier = 1f,
            bgmLoop = true,
            sfxKeys = sfxKeys,
        )
    }

    val bgmCue = manifest?.resolveBgm(pageIndex, pageName)
    return PageAudioCue(
        bgmKey = bgmCue?.trackPath,
        bgmVolumeMultiplier = bgmCue?.volume ?: 1f,
        bgmLoop = bgmCue?.loop ?: true,
        sfxKeys = sfxKeys,
    )
}

fun computeTrackTransition(
    currentTrackKey: String?,
    nextTrackKey: String?,
): TrackTransition {
    val current = currentTrackKey?.takeIf { it.isNotBlank() }
    val next = nextTrackKey?.takeIf { it.isNotBlank() }
    return when {
        next == null -> TrackTransition.Stop
        current == next -> TrackTransition.KeepPlaying
        else -> TrackTransition.Switch(next)
    }
}
