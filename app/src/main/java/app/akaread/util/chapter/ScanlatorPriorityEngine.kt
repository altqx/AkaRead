package app.akaread.util.chapter

import app.akaread.data.database.models.Chapter
import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.preference.PreferenceStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

@Serializable
enum class ScanlatorFilterMode {
    BLACKLIST,
    WHITELIST,
}

@Serializable
data class ScanlatorPriorityConfig(
    val priorities: Map<String, Int> = emptyMap(),
    val filterMode: ScanlatorFilterMode = ScanlatorFilterMode.BLACKLIST,
    val whitelist: Set<String> = emptySet(),
    val excludeBlankScanlators: Boolean = false,
) {
    val isDefault: Boolean
        get() =
            priorities.isEmpty() &&
                filterMode == ScanlatorFilterMode.BLACKLIST &&
                whitelist.isEmpty() &&
                !excludeBlankScanlators
}

object ScanlatorPriorityEngine {
    const val EXCLUDED_PRIORITY: Int = -1
    const val UNRANKED_PRIORITY: Int = Int.MAX_VALUE

    fun normalizeScanlator(name: String): String = name.trim().lowercase(Locale.ROOT)

    private fun hasScanlatorSeparator(raw: String): Boolean = raw.contains(" & ") || raw.contains(", ")

    internal fun compile(config: ScanlatorPriorityConfig): CompiledConfig = CompiledConfig(config)

    internal class CompiledConfig(
        config: ScanlatorPriorityConfig,
    ) {
        val isDefault: Boolean = config.isDefault
        private val filterMode: ScanlatorFilterMode = config.filterMode
        private val normalizedPriorities: HashMap<String, Int> =
            HashMap<String, Int>(config.priorities.size * 4 / 3 + 1).apply {
                for ((key, value) in config.priorities) {
                    put(normalizeScanlator(key), value)
                }
            }
        private val normalizedWhitelist: HashSet<String> =
            HashSet<String>(config.whitelist.size * 4 / 3 + 1).apply {
                for (entry in config.whitelist) {
                    add(normalizeScanlator(entry))
                }
            }
        private val checkPrioritiesAsWhitelist: Boolean =
            filterMode == ScanlatorFilterMode.WHITELIST && normalizedWhitelist.isEmpty()

        private val blankPriority: Int =
            if (config.excludeBlankScanlators) {
                EXCLUDED_PRIORITY
            } else {
                val p = normalizedPriorities[""]
                when {
                    p == null -> UNRANKED_PRIORITY
                    p < 0 -> EXCLUDED_PRIORITY
                    else -> p
                }
            }

        private val blankIncluded: Boolean =
            when {
                config.excludeBlankScanlators -> false
                blankPriority == EXCLUDED_PRIORITY -> false
                filterMode == ScanlatorFilterMode.WHITELIST -> "" in normalizedWhitelist
                else -> true
            }

        private val priorityCache = HashMap<String, Int>()
        private val includedCache = HashMap<String, Boolean>()

        fun priorityFor(chapterScanlator: String?): Int {
            if (chapterScanlator.isNullOrBlank()) return blankPriority
            priorityCache[chapterScanlator]?.let { return it }
            val computed = computePriority(chapterScanlator)
            priorityCache[chapterScanlator] = computed
            return computed
        }

        fun isIncluded(chapterScanlator: String?): Boolean {
            if (chapterScanlator.isNullOrBlank()) return blankIncluded
            includedCache[chapterScanlator]?.let { return it }
            val computed = computeIncluded(chapterScanlator)
            includedCache[chapterScanlator] = computed
            return computed
        }

        private fun computePriority(chapterScanlator: String): Int {
            if (!hasScanlatorSeparator(chapterScanlator)) {
                val p = normalizedPriorities[normalizeScanlator(chapterScanlator)]
                return when {
                    p == null -> UNRANKED_PRIORITY
                    p < 0 -> EXCLUDED_PRIORITY
                    else -> p
                }
            }
            val scanlators = ChapterUtil.getScanlators(chapterScanlator)
            if (scanlators.isEmpty()) return blankPriority
            var best = UNRANKED_PRIORITY
            var hasNonExcluded = false
            for (i in scanlators.indices) {
                val p = normalizedPriorities[normalizeScanlator(scanlators[i])]
                val resolved =
                    when {
                        p == null -> UNRANKED_PRIORITY
                        p < 0 -> EXCLUDED_PRIORITY
                        else -> p
                    }
                if (resolved != EXCLUDED_PRIORITY) {
                    hasNonExcluded = true
                    if (resolved < best) best = resolved
                }
            }
            return if (hasNonExcluded) best else EXCLUDED_PRIORITY
        }

        private fun computeIncluded(chapterScanlator: String): Boolean {
            if (!hasScanlatorSeparator(chapterScanlator)) {
                val normalized = normalizeScanlator(chapterScanlator)
                val p = normalizedPriorities[normalized]
                if (p != null && p < 0) return false
                return when (filterMode) {
                    ScanlatorFilterMode.BLACKLIST -> true
                    ScanlatorFilterMode.WHITELIST ->
                        if (checkPrioritiesAsWhitelist) {
                            normalized in normalizedPriorities
                        } else {
                            normalized in normalizedWhitelist
                        }
                }
            }
            val scanlators = ChapterUtil.getScanlators(chapterScanlator)
            if (scanlators.isEmpty()) return blankIncluded
            var hasActive = false
            for (i in scanlators.indices) {
                val normalized = normalizeScanlator(scanlators[i])
                val p = normalizedPriorities[normalized]
                if (p != null && p < 0) continue
                hasActive = true
                if (filterMode == ScanlatorFilterMode.BLACKLIST) return true
                val matches =
                    if (checkPrioritiesAsWhitelist) {
                        normalized in normalizedPriorities
                    } else {
                        normalized in normalizedWhitelist
                    }
                if (matches) return true
            }
            return hasActive && filterMode == ScanlatorFilterMode.BLACKLIST
        }
    }

    fun priorityFor(
        chapterScanlator: String?,
        config: ScanlatorPriorityConfig,
    ): Int = CompiledConfig(config).priorityFor(chapterScanlator)

    fun isIncluded(
        chapterScanlator: String?,
        config: ScanlatorPriorityConfig,
    ): Boolean = CompiledConfig(config).isIncluded(chapterScanlator)

    fun <T : Chapter> filterByScanlatorPriority(
        chapters: List<T>,
        config: ScanlatorPriorityConfig,
    ): List<T> {
        if (config.isDefault || chapters.isEmpty()) return chapters
        val compiled = compile(config)
        return chapters.filter { compiled.isIncluded(it.scanlator) }
    }

    /**
     * Filters chapters by [config] and selects the highest-priority scanlator for each recognized
     * chapter number (`chapter_number >= 0f`). Unrecognized chapters (`chapter_number < 0f`) are
     * never deduplicated against each other.
     */
    fun <T : Chapter> selectPreferredByScanlatorPriority(
        chapters: List<T>,
        config: ScanlatorPriorityConfig,
    ): List<T> {
        if (chapters.isEmpty()) return emptyList()
        val compiled = compile(config)
        val filtered = if (compiled.isDefault) chapters else chapters.filter { compiled.isIncluded(it.scanlator) }
        if (filtered.isEmpty()) return emptyList()

        val bestByNumber = LinkedHashMap<Float, IndexedValue<T>>()
        val bestPriorityByNumber = HashMap<Float, Int>()
        val resultOrder = ArrayList<Any>(filtered.size)

        filtered.forEachIndexed { index, chapter ->
            if (!chapter.isRecognizedNumber) {
                resultOrder += chapter
                return@forEachIndexed
            }
            val number = chapter.chapter_number
            val priority = compiled.priorityFor(chapter.scanlator)
            val existingPriority = bestPriorityByNumber[number]
            if (existingPriority == null) {
                bestPriorityByNumber[number] = priority
                bestByNumber[number] = IndexedValue(index, chapter)
                resultOrder += number
            } else if (priority < existingPriority) {
                bestPriorityByNumber[number] = priority
                bestByNumber[number] = IndexedValue(index, chapter)
            }
        }

        return resultOrder.map { item ->
            @Suppress("UNCHECKED_CAST")
            if (item is Float) {
                bestByNumber.getValue(item).value
            } else {
                item as T
            }
        }
    }

    /**
     * Propagates read-flag changes from [updatedChapters] to all duplicate chapters in
     * [allSeriesChapters] sharing the same recognized chapter number (`chapter_number >= 0f`),
     * across scanlators and linked Sources. Unrecognized chapters (`< 0f`) are never synced.
     *
     * Returns only the peer chapters whose read state was mutated.
     */
    fun syncReadFlagsAcrossDuplicates(
        updatedChapters: List<Chapter>,
        allSeriesChapters: List<Chapter>,
    ): List<Chapter> {
        val targetReadByNumber = LinkedHashMap<Float, Boolean>()
        val updatedKeys = HashSet<String>()

        updatedChapters.forEach { chapter ->
            if (!chapter.isRecognizedNumber) return@forEach
            targetReadByNumber[chapter.chapter_number] = chapter.read
            updatedKeys += chapterIdentityKey(chapter)
        }
        if (targetReadByNumber.isEmpty()) return emptyList()

        val mutated = mutableListOf<Chapter>()
        allSeriesChapters.forEach { peer ->
            if (!peer.isRecognizedNumber) return@forEach
            val targetRead = targetReadByNumber[peer.chapter_number] ?: return@forEach
            if (chapterIdentityKey(peer) in updatedKeys) return@forEach
            if (peer.read != targetRead) {
                peer.read = targetRead
                if (targetRead) {
                    peer.last_page_scroll_fraction = 0f
                }
                mutated += peer
            }
        }
        return mutated
    }

    private fun chapterIdentityKey(chapter: Chapter): String =
        if (chapter.id != null) {
            "id:${chapter.id}"
        } else {
            "url:${chapter.manga_id ?: -1L}:${chapter.url}:${chapter.scanlator.orEmpty()}"
        }
}

class ScanlatorPriorityStore(
    preferenceStore: PreferenceStore,
    private val json: Json = defaultJson,
) {
    private val storagePref: Preference<String> =
        preferenceStore.getString(PreferenceKeys.scanlatorPriorityConfigs, "{}")

    private val lock = Any()
    private val _configsByKey = MutableStateFlow(loadConfigs())
    val configsByKey: StateFlow<Map<String, ScanlatorPriorityConfig>> = _configsByKey.asStateFlow()

    fun getConfig(
        seriesKey: String,
        fallbackGlobalExcludeBlank: Boolean = false,
    ): ScanlatorPriorityConfig {
        val stored = _configsByKey.value[seriesKey] ?: _configsByKey.value[GLOBAL_KEY]
        if (stored != null) {
            return if (fallbackGlobalExcludeBlank && !stored.excludeBlankScanlators) {
                stored.copy(excludeBlankScanlators = true)
            } else {
                stored
            }
        }
        return ScanlatorPriorityConfig(excludeBlankScanlators = fallbackGlobalExcludeBlank)
    }

    fun setConfig(
        seriesKey: String,
        config: ScanlatorPriorityConfig,
    ) {
        synchronized(lock) {
            val next = LinkedHashMap(_configsByKey.value)
            if (config.isDefault) {
                next.remove(seriesKey)
            } else {
                next[seriesKey] = config
            }
            _configsByKey.value = next
            storagePref.set(json.encodeToString(next))
        }
    }

    fun setGlobalConfig(config: ScanlatorPriorityConfig) = setConfig(GLOBAL_KEY, config)

    fun removeConfig(seriesKey: String) {
        synchronized(lock) {
            if (seriesKey !in _configsByKey.value) return
            val next = LinkedHashMap(_configsByKey.value)
            next.remove(seriesKey)
            _configsByKey.value = next
            storagePref.set(json.encodeToString(next))
        }
    }

    private fun loadConfigs(): Map<String, ScanlatorPriorityConfig> {
        val raw = storagePref.get()
        if (raw.isBlank() || raw == "{}") return emptyMap()
        return runCatching { json.decodeFromString<Map<String, ScanlatorPriorityConfig>>(raw) }
            .getOrDefault(emptyMap())
    }

    companion object {
        const val GLOBAL_KEY: String = "__global__"

        fun seriesKey(
            sourceId: Long,
            seriesUrl: String,
        ): String = "$sourceId:$seriesUrl"

        private val defaultJson =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            }
    }
}
