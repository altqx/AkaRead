package app.akaread.ui.library.smart

import app.akaread.data.database.models.Category
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.preference.PreferenceStore
import app.akaread.ui.library.LibraryItem
import app.akaread.ui.library.LibrarySort
import app.akaread.ui.library.search.QueryNode
import app.akaread.ui.library.search.matches
import app.akaread.util.lang.toNormalized
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs

@Serializable
data class SmartCategory(
    val id: String,
    val name: String,
    val query: String,
    val iconKey: String? = null,
    val colorHex: String? = null,
    val sortMode: Int = LibrarySort.Title.mainValue,
    val ascending: Boolean = true,
    val builtIn: Boolean = false,
    val enabled: Boolean = true,
) {
    fun toVirtualCategory(order: Int): Category =
        Category.createCustom(name, sortMode, ascending).apply {
            this.id = virtualCategoryId(this@SmartCategory.id)
            this.order = order
            this.isDynamic = true
        }

    companion object {
        private const val VIRTUAL_ID_BASE = -10_000
        private const val VIRTUAL_ID_RANGE = 100_000

        fun virtualCategoryId(smartId: String): Int =
            VIRTUAL_ID_BASE - abs(smartId.hashCode() % VIRTUAL_ID_RANGE)
    }
}

class SmartCategoryManager(
    private val preferenceStore: PreferenceStore,
    private val json: Json = DefaultJson,
) {
    private val storagePref = preferenceStore.getString(KEY_SMART_CATEGORIES, UNSET_SENTINEL)

    fun getAll(): List<SmartCategory> {
        val raw = storagePref.get()
        if (raw == UNSET_SENTINEL) return BUILT_IN_PRESETS
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<SmartCategory>>(raw)
        }.getOrElse { BUILT_IN_PRESETS }
    }

    fun getEnabled(): List<SmartCategory> = getAll().filter { it.enabled }

    fun getById(id: String): SmartCategory? = getAll().firstOrNull { it.id == id }

    fun saveAll(categories: List<SmartCategory>) {
        storagePref.set(json.encodeToString(categories))
    }

    fun upsert(category: SmartCategory): List<SmartCategory> {
        val trimmedName = category.name.trim()
        val trimmedQuery = category.query.trim()
        require(trimmedName.isNotEmpty()) { "Smart Category name cannot be blank" }
        require(trimmedQuery.isNotEmpty()) { "Smart Category query cannot be blank" }
        val normalized = category.copy(name = trimmedName, query = trimmedQuery)
        val current = getAll().toMutableList()
        val existingIndex = current.indexOfFirst { it.id == normalized.id }
        if (existingIndex >= 0) {
            current[existingIndex] = normalized
        } else {
            current.add(normalized)
        }
        saveAll(current)
        return current
    }

    fun delete(id: String): List<SmartCategory> {
        val updated = getAll().filterNot { it.id == id }
        saveAll(updated)
        return updated
    }

    fun setEnabled(
        id: String,
        enabled: Boolean,
    ): List<SmartCategory> {
        val updated = getAll().map { if (it.id == id) it.copy(enabled = enabled) else it }
        saveAll(updated)
        return updated
    }

    fun reorder(orderedIds: List<String>): List<SmartCategory> {
        val byId = getAll().associateBy { it.id }
        val reordered =
            buildList {
                orderedIds.forEach { id -> byId[id]?.let(::add) }
                byId.values.forEach { item -> if (item.id !in orderedIds) add(item) }
            }
        saveAll(reordered)
        return reordered
    }

    fun resetToDefaults(): List<SmartCategory> {
        saveAll(BUILT_IN_PRESETS)
        return BUILT_IN_PRESETS
    }

    fun restoreBuiltInPresets(): List<SmartCategory> {
        val builtInIds = BUILT_IN_PRESETS.mapTo(HashSet()) { it.id }
        val customCategories = getAll().filter { !it.builtIn && it.id !in builtInIds }
        val restored = BUILT_IN_PRESETS + customCategories
        saveAll(restored)
        return restored
    }

    fun evaluate(
        smartCategory: SmartCategory,
        items: List<LibraryItem>,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<LibraryItem> {
        val ast = QueryNode.from(smartCategory.query)
        return items.filter { ast.matches(it, nowMillis = nowMillis) }
    }

    fun evaluateSeries(
        smartCategory: SmartCategory,
        series: List<LibraryManga>,
        nowMillis: Long = System.currentTimeMillis(),
        fallbackLanguage: (LibraryManga) -> String? = { null },
        matchesSource: (LibraryManga, String) -> Boolean = { _, _ -> false },
        sourceName: (LibraryManga) -> String = { "" },
    ): List<LibraryManga> {
        val ast = QueryNode.from(smartCategory.query)
        return series.filter { entry ->
            ast.matches(
                manga = entry,
                fallbackLanguage = { fallbackLanguage(entry) },
                matchesGenre = { query ->
                    entry.genres.any { it.toNormalized().contains(query, ignoreCase = true) }
                },
                matchesSource = { query -> matchesSource(entry, query) },
                sourceName = { sourceName(entry) },
                nowMillis = nowMillis,
            )
        }
    }

    fun toVirtualCategories(startOrder: Int = 0): List<Category> =
        getEnabled().mapIndexed { index, smartCategory ->
            smartCategory.toVirtualCategory(startOrder + index)
        }

    companion object {
        const val KEY_SMART_CATEGORIES = "smart_categories_v1"
        private const val UNSET_SENTINEL = "__unset__"

        val DefaultJson =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        val BUILT_IN_PRESETS: List<SmartCategory> =
            listOf(
                SmartCategory(
                    id = "preset_top_unread",
                    name = "Top Unread",
                    query = "unread>0 score>=8",
                    iconKey = "star",
                    sortMode = LibrarySort.Unread.mainValue,
                    ascending = false,
                    builtIn = true,
                ),
                SmartCategory(
                    id = "preset_dropping_soon",
                    name = "Dropping Soon",
                    query = "nu<=7",
                    iconKey = "schedule",
                    sortMode = LibrarySort.LatestChapter.mainValue,
                    ascending = false,
                    builtIn = true,
                ),
                SmartCategory(
                    id = "preset_binge_ready",
                    name = "Binge Ready",
                    query = "unread>=10",
                    iconKey = "auto_stories",
                    sortMode = LibrarySort.Unread.mainValue,
                    ascending = false,
                    builtIn = true,
                ),
                SmartCategory(
                    id = "preset_completed_backlog",
                    name = "Completed Backlog",
                    query = "status:completed unread>0",
                    iconKey = "done_all",
                    sortMode = LibrarySort.Title.mainValue,
                    ascending = true,
                    builtIn = true,
                ),
            )
    }
}
