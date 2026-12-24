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

    fun priorityFor(
        chapterScanlator: String?,
        config: ScanlatorPriorityConfig,
    ): Int {
        val normalizedPriorities =
            config.priorities.entries.associate { (key, value) ->
                normalizeScanlator(key) to value
            }
        val scanlators = ChapterUtil.getScanlators(chapterScanlator)
        if (scanlators.isEmpty()) {
            if (config.excludeBlankScanlators) return EXCLUDED_PRIORITY
            val blankPriority = normalizedPriorities[""]
            return when {
                blankPriority == null -> UNRANKED_PRIORITY
                blankPriority < 0 -> EXCLUDED_PRIORITY
                else -> blankPriority
            }
        }

        val resolved =
            scanlators.map { raw ->
                val priority = normalizedPriorities[normalizeScanlator(raw)]
                when {
                    priority == null -> UNRANKED_PRIORITY
                    priority < 0 -> EXCLUDED_PRIORITY
                    else -> priority
                }
            }
        if (resolved.all { it == EXCLUDED_PRIORITY }) {
            return EXCLUDED_PRIORITY
        }
        return resolved.filter { it != EXCLUDED_PRIORITY }.minOrNull() ?: UNRANKED_PRIORITY
    }

    fun isIncluded(
        chapterScanlator: String?,
        config: ScanlatorPriorityConfig,
    ): Boolean {
        val scanlators = ChapterUtil.getScanlators(chapterScanlator)
        if (scanlators.isEmpty()) {
            if (config.excludeBlankScanlators) return false
            if (priorityFor(chapterScanlator, config) == EXCLUDED_PRIORITY) return false
            if (config.filterMode == ScanlatorFilterMode.WHITELIST) {
                val normalizedWhitelist = config.whitelist.mapTo(HashSet(), ::normalizeScanlator)
                return "" in normalizedWhitelist
            }
            return true
        }

        val normalizedPriorities =
            config.priorities.entries.associate { (key, value) ->
                normalizeScanlator(key) to value
            }
        val activeScanlators =
            scanlators
                .map(::normalizeScanlator)
                .filter { normalized -> (normalizedPriorities[normalized] ?: 0) >= 0 }

        if (activeScanlators.isEmpty()) {
            return false
        }

        return when (config.filterMode) {
            ScanlatorFilterMode.BLACKLIST -> true
            ScanlatorFilterMode.WHITELIST -> {
                val normalizedWhitelist = config.whitelist.mapTo(HashSet(), ::normalizeScanlator)
                if (normalizedWhitelist.isEmpty()) {
                    activeScanlators.any { it in normalizedPriorities }
                } else {
                    activeScanlators.any { it in normalizedWhitelist }
                }
            }
        }
    }

    fun <T : Chapter> filterByScanlatorPriority(
        chapters: List<T>,
        config: ScanlatorPriorityConfig,
    ): List<T> {
        if (config.isDefault) return chapters
        return chapters.filter { isIncluded(it.scanlator, config) }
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
        val filtered = filterByScanlatorPriority(chapters, config)
        if (filtered.isEmpty()) return emptyList()

        val bestByNumber = LinkedHashMap<Float, IndexedValue<T>>()
        val bestPriorityByNumber = HashMap<Float, Int>()
        val resultOrder = mutableListOf<Any>()

        filtered.forEachIndexed { index, chapter ->
            if (!chapter.isRecognizedNumber) {
                resultOrder += chapter
                return@forEachIndexed
            }
            val number = chapter.chapter_number
            val priority = priorityFor(chapter.scanlator, config)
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
