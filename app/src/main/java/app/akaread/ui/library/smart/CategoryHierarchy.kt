package app.akaread.ui.library.smart

import app.akaread.data.database.models.Category
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.preference.PreferenceStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class SeriesSubFolder(
    val id: String,
    val categoryId: Int,
    val name: String,
    val seriesIds: List<Long>,
    val collapsed: Boolean = true,
)

sealed interface CategoryDisplayEntry {
    val unreadCount: Int
    val sortTitle: String

    data class SingleSeries(
        val series: LibraryManga,
    ) : CategoryDisplayEntry {
        override val unreadCount: Int
            get() = series.unread.coerceAtLeast(0)

        override val sortTitle: String
            get() = series.title
    }

    data class SubFolderCard(
        val folder: SeriesSubFolder,
        val members: List<LibraryManga>,
        val collapsed: Boolean,
    ) : CategoryDisplayEntry {
        override val unreadCount: Int
            get() = members.sumOf { it.unread.coerceAtLeast(0) }

        val readCount: Int
            get() = members.sumOf { it.read.coerceAtLeast(0) }

        val seriesCount: Int
            get() = members.size

        override val sortTitle: String
            get() = folder.name
    }
}

class CategorySubFolderManager(
    private val preferenceStore: PreferenceStore,
    private val json: Json = DefaultJson,
) {
    private val storagePref = preferenceStore.getString(KEY_CATEGORY_SUB_FOLDERS, "")

    fun getAll(): List<SeriesSubFolder> {
        val raw = storagePref.get()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<SeriesSubFolder>>(raw)
        }.getOrDefault(emptyList())
    }

    fun getFoldersForCategory(categoryId: Int): List<SeriesSubFolder> =
        getAll().filter { it.categoryId == categoryId }

    fun saveAll(folders: List<SeriesSubFolder>) {
        storagePref.set(json.encodeToString(folders))
    }

    fun upsertFolder(folder: SeriesSubFolder): List<SeriesSubFolder> {
        val trimmedName = folder.name.trim()
        require(trimmedName.isNotEmpty()) { "Sub-folder name cannot be blank" }
        val normalized =
            folder.copy(
                name = trimmedName,
                seriesIds = folder.seriesIds.distinct(),
            )
        val current = getAll().toMutableList()
        val index = current.indexOfFirst { it.id == normalized.id }
        if (index >= 0) {
            current[index] = normalized
        } else {
            current.add(normalized)
        }
        saveAll(current)
        return current
    }

    fun deleteFolder(folderId: String): List<SeriesSubFolder> {
        val updated = getAll().filterNot { it.id == folderId }
        saveAll(updated)
        return updated
    }

    fun toggleCollapsed(folderId: String): Boolean {
        var newCollapsed = true
        val updated =
            getAll().map { folder ->
                if (folder.id == folderId) {
                    newCollapsed = !folder.collapsed
                    folder.copy(collapsed = newCollapsed)
                } else {
                    folder
                }
            }
        saveAll(updated)
        return newCollapsed
    }

    fun groupSeries(
        categoryId: Int,
        series: List<LibraryManga>,
        folders: List<SeriesSubFolder> = getFoldersForCategory(categoryId),
    ): List<CategoryDisplayEntry> {
        if (series.isEmpty() || folders.isEmpty()) {
            return series.map { CategoryDisplayEntry.SingleSeries(it) }
        }
        val activeFolders = folders.filter { it.categoryId == categoryId && it.seriesIds.isNotEmpty() }
        if (activeFolders.isEmpty()) {
            return series.map { CategoryDisplayEntry.SingleSeries(it) }
        }

        val folderBySeriesId = LinkedHashMap<Long, SeriesSubFolder>()
        activeFolders.forEach { folder ->
            folder.seriesIds.forEach { seriesId ->
                folderBySeriesId.putIfAbsent(seriesId, folder)
            }
        }

        val membersByFolderId = LinkedHashMap<String, MutableList<LibraryManga>>()
        series.forEach { item ->
            val id = item.id ?: return@forEach
            val folder = folderBySeriesId[id] ?: return@forEach
            membersByFolderId.getOrPut(folder.id) { mutableListOf() }.add(item)
        }

        val emittedFolders = HashSet<String>()
        val result = ArrayList<CategoryDisplayEntry>(series.size)
        series.forEach { item ->
            val id = item.id
            val folder = id?.let { folderBySeriesId[it] }
            if (folder == null) {
                result.add(CategoryDisplayEntry.SingleSeries(item))
            } else if (emittedFolders.add(folder.id)) {
                val members = membersByFolderId[folder.id].orEmpty()
                if (members.isNotEmpty()) {
                    result.add(
                        CategoryDisplayEntry.SubFolderCard(
                            folder = folder,
                            members = members,
                            collapsed = folder.collapsed,
                        ),
                    )
                    if (!folder.collapsed) {
                        members.forEach { member ->
                            result.add(CategoryDisplayEntry.SingleSeries(member))
                        }
                    }
                }
            }
        }
        return result
    }

    companion object {
        const val KEY_CATEGORY_SUB_FOLDERS = "category_sub_folders_v1"

        val DefaultJson =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }
    }
}

data class CategoryTreeNode(
    val segment: String,
    val fullPath: String,
    val category: Category?,
    val directSeriesCount: Int,
    val directUnreadChapters: Int,
    val totalSeriesCount: Int,
    val totalUnreadChapters: Int,
    val children: List<CategoryTreeNode>,
)

data class FlattenedCategoryTreeRow(
    val node: CategoryTreeNode,
    val depth: Int,
    val hasChildren: Boolean,
    val isExpanded: Boolean,
)

object CategoryTreeBuilder {
    const val DEFAULT_DELIMITER = "/"

    fun hasHierarchy(
        categories: Collection<Category>,
        delimiter: String = DEFAULT_DELIMITER,
    ): Boolean = categories.any { parseSegments(it.name, delimiter).size > 1 }

    fun parseSegments(
        name: String,
        delimiter: String = DEFAULT_DELIMITER,
    ): List<String> {
        if (delimiter.isEmpty()) return listOf(name.trim().ifEmpty { name })
        val segments =
            name
                .split(delimiter)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        return if (segments.isEmpty()) listOf(name) else segments
    }

    fun unreadChapterTotals(seriesByCategoryId: Map<Int, List<LibraryManga>>): Map<Int, Int> =
        seriesByCategoryId.mapValues { (_, items) ->
            items.sumOf { it.unread.coerceAtLeast(0) }
        }

    fun build(
        categories: List<Category>,
        unreadChaptersByCategoryId: Map<Int, Int> = emptyMap(),
        seriesCountByCategoryId: Map<Int, Int> = emptyMap(),
        delimiter: String = DEFAULT_DELIMITER,
    ): List<CategoryTreeNode> {
        val rootChildren = LinkedHashMap<String, MutableTreeNode>()
        categories.forEach { category ->
            val segments = parseSegments(category.name, delimiter)
            var currentMap = rootChildren
            var currentPath = ""
            var targetNode: MutableTreeNode? = null
            segments.forEach { segment ->
                currentPath = if (currentPath.isEmpty()) segment else "$currentPath$delimiter$segment"
                val key = segment.lowercase()
                val node =
                    currentMap.getOrPut(key) {
                        MutableTreeNode(segment = segment, fullPath = currentPath)
                    }
                targetNode = node
                currentMap = node.children
            }
            targetNode?.let { node ->
                node.category = category
                val categoryId = category.id
                if (categoryId != null) {
                    node.directUnreadChapters = unreadChaptersByCategoryId[categoryId]?.coerceAtLeast(0) ?: 0
                    node.directSeriesCount = seriesCountByCategoryId[categoryId]?.coerceAtLeast(0) ?: 0
                }
            }
        }
        return rootChildren.values.map { it.freeze() }
    }

    fun flatten(
        roots: List<CategoryTreeNode>,
        expandedPaths: Set<String>,
    ): List<FlattenedCategoryTreeRow> {
        val rows = mutableListOf<FlattenedCategoryTreeRow>()
        fun visit(
            nodes: List<CategoryTreeNode>,
            depth: Int,
        ) {
            nodes.forEach { node ->
                val hasChildren = node.children.isNotEmpty()
                val isExpanded = hasChildren && node.fullPath in expandedPaths
                rows.add(
                    FlattenedCategoryTreeRow(
                        node = node,
                        depth = depth,
                        hasChildren = hasChildren,
                        isExpanded = isExpanded,
                    ),
                )
                if (isExpanded) {
                    visit(node.children, depth + 1)
                }
            }
        }
        visit(roots, 0)
        return rows
    }

    private class MutableTreeNode(
        val segment: String,
        val fullPath: String,
    ) {
        var category: Category? = null
        var directSeriesCount: Int = 0
        var directUnreadChapters: Int = 0
        val children = LinkedHashMap<String, MutableTreeNode>()

        fun freeze(): CategoryTreeNode {
            val frozenChildren = children.values.map { it.freeze() }
            val totalSeries = directSeriesCount + frozenChildren.sumOf { it.totalSeriesCount }
            val totalUnread = directUnreadChapters + frozenChildren.sumOf { it.totalUnreadChapters }
            return CategoryTreeNode(
                segment = segment,
                fullPath = fullPath,
                category = category,
                directSeriesCount = directSeriesCount,
                directUnreadChapters = directUnreadChapters,
                totalSeriesCount = totalSeries,
                totalUnreadChapters = totalUnread,
                children = frozenChildren,
            )
        }
    }
}
