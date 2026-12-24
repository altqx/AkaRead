package app.akaread.ui.source.feeds

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.preference.PreferenceStore
import app.akaread.ui.source.searchhistory.SavedFilter
import app.akaread.ui.source.searchhistory.SearchHistoryEntry
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

@Serializable
data class SavedSearchFeed(
    val id: Long,
    val sourceId: Long,
    val name: String,
    val query: String = "",
    val filters: List<SavedFilter> = emptyList(),
    val pinned: Boolean = true,
    val autoRefresh: Boolean = true,
    val order: Int = 0,
    val lastRefreshedAt: Long = 0L,
)

@Serializable
data class BrowseBlacklistConfig(
    val blockedTags: Set<String> = emptySet(),
    val blockedKeywords: Set<String> = emptySet(),
) {
    val isEmpty: Boolean
        get() = blockedTags.isEmpty() && blockedKeywords.isEmpty()
}

class SavedSearchFeedManager(
    private val preferenceStore: PreferenceStore,
    private val json: Json = DEFAULT_JSON,
    private val clock: Clock = SystemClock,
) {
    private val feedsPref =
        preferenceStore.getObject(
            key = KEY_SAVED_SEARCH_FEEDS,
            defaultValue = emptyList<SavedSearchFeed>(),
            serializer = { list -> json.encodeToString(list) },
            deserializer = { raw ->
                runCatching { json.decodeFromString<List<SavedSearchFeed>>(raw) }.getOrDefault(emptyList())
            },
        )

    private val globalAutoRefreshPref =
        preferenceStore.getBoolean(KEY_FEEDS_GLOBAL_AUTO_REFRESH, true)

    private val blockedTagsPref =
        preferenceStore.getStringSet(KEY_BROWSE_BLACKLIST_TAGS, emptySet())

    private val blockedKeywordsPref =
        preferenceStore.getStringSet(KEY_BROWSE_BLACKLIST_KEYWORDS, emptySet())

    fun getFeeds(): List<SavedSearchFeed> =
        feedsPref.get().sortedWith(compareByDescending<SavedSearchFeed> { it.pinned }.thenBy { it.order }.thenBy { it.id })

    fun getPinnedFeeds(): List<SavedSearchFeed> = getFeeds().filter { it.pinned }

    fun isGlobalAutoRefreshEnabled(): Boolean = globalAutoRefreshPref.get()

    fun setGlobalAutoRefreshEnabled(enabled: Boolean) {
        globalAutoRefreshPref.set(enabled)
    }

    fun getAutoRefreshFeeds(): List<SavedSearchFeed> {
        if (!isGlobalAutoRefreshEnabled()) return emptyList()
        return getPinnedFeeds().filter { it.autoRefresh }
    }

    fun pinFeed(
        sourceId: Long,
        name: String,
        query: String = "",
        filters: List<SavedFilter> = emptyList(),
        autoRefresh: Boolean = true,
    ): SavedSearchFeed {
        val trimmedName = name.trim()
        val current = feedsPref.get()
        val nextId = maxOf(clock.nowMillis(), (current.maxOfOrNull { it.id } ?: 0L) + 1L)
        val existing = current.find { it.sourceId == sourceId && it.name.equals(trimmedName, ignoreCase = true) }
        val feed =
            SavedSearchFeed(
                id = existing?.id ?: nextId,
                sourceId = sourceId,
                name = trimmedName,
                query = query.trim(),
                filters = filters,
                pinned = true,
                autoRefresh = autoRefresh,
                order = existing?.order ?: ((current.maxOfOrNull { it.order } ?: -1) + 1),
                lastRefreshedAt = existing?.lastRefreshedAt ?: 0L,
            )
        val updated = current.filterNot { it.id == feed.id } + feed
        feedsPref.set(updated)
        return feed
    }

    fun pinFromSavedSearch(
        entry: SearchHistoryEntry,
        sourceId: Long,
        autoRefresh: Boolean = true,
    ): SavedSearchFeed =
        pinFeed(
            sourceId = sourceId,
            name = entry.name?.takeIf { it.isNotBlank() } ?: entry.query.ifBlank { "Saved Feed" },
            query = entry.query,
            filters = entry.filters,
            autoRefresh = autoRefresh,
        )

    fun setPinned(
        feedId: Long,
        pinned: Boolean,
    ) {
        val updated = feedsPref.get().map { if (it.id == feedId) it.copy(pinned = pinned) else it }
        feedsPref.set(updated)
    }

    fun setAutoRefresh(
        feedId: Long,
        autoRefresh: Boolean,
    ) {
        val updated = feedsPref.get().map { if (it.id == feedId) it.copy(autoRefresh = autoRefresh) else it }
        feedsPref.set(updated)
    }

    fun markRefreshed(
        feedId: Long,
        timestampMillis: Long = clock.nowMillis(),
    ) {
        val updated = feedsPref.get().map { if (it.id == feedId) it.copy(lastRefreshedAt = timestampMillis) else it }
        feedsPref.set(updated)
    }

    fun reorderFeeds(orderedFeedIds: List<Long>) {
        val orderMap = orderedFeedIds.withIndex().associate { (idx, id) -> id to idx }
        val fallbackStart = orderedFeedIds.size
        val updated =
            feedsPref.get().mapIndexed { idx, feed ->
                feed.copy(order = orderMap[feed.id] ?: (fallbackStart + idx))
            }
        feedsPref.set(updated)
    }

    fun removeFeed(feedId: Long) {
        feedsPref.set(feedsPref.get().filterNot { it.id == feedId })
    }

    fun getBlacklist(): BrowseBlacklistConfig =
        BrowseBlacklistConfig(
            blockedTags = normalizeSet(blockedTagsPref.get()),
            blockedKeywords = normalizeSet(blockedKeywordsPref.get()),
        )

    fun setBlockedTags(tags: Collection<String>) {
        blockedTagsPref.set(normalizeSet(tags))
    }

    fun addBlockedTag(tag: String) {
        val normalized = normalizeTerm(tag) ?: return
        blockedTagsPref.set(normalizeSet(blockedTagsPref.get()) + normalized)
    }

    fun removeBlockedTag(tag: String) {
        val normalized = normalizeTerm(tag) ?: return
        blockedTagsPref.set(normalizeSet(blockedTagsPref.get()) - normalized)
    }

    fun setBlockedKeywords(keywords: Collection<String>) {
        blockedKeywordsPref.set(normalizeSet(keywords))
    }

    fun addBlockedKeyword(keyword: String) {
        val normalized = normalizeTerm(keyword) ?: return
        blockedKeywordsPref.set(normalizeSet(blockedKeywordsPref.get()) + normalized)
    }

    fun removeBlockedKeyword(keyword: String) {
        val normalized = normalizeTerm(keyword) ?: return
        blockedKeywordsPref.set(normalizeSet(blockedKeywordsPref.get()) - normalized)
    }

    fun <T : SManga> filterResults(
        results: List<T>,
        config: BrowseBlacklistConfig = getBlacklist(),
    ): List<T> {
        if (config.isEmpty || results.isEmpty()) return results
        return results.filterNot { isBlocked(it, config) }
    }

    fun isBlocked(
        manga: SManga,
        config: BrowseBlacklistConfig = getBlacklist(),
    ): Boolean {
        if (config.isEmpty) return false
        val tags =
            manga.genre
                ?.split(",")
                ?.mapNotNull(::normalizeTerm)
                .orEmpty()
        return isBlocked(
            title = manga.title,
            tags = tags,
            description = manga.description,
            altTitles = manga.altTitles,
            config = config,
        )
    }

    fun isBlocked(
        title: String,
        tags: Collection<String> = emptyList(),
        description: String? = null,
        altTitles: Collection<String> = emptyList(),
        config: BrowseBlacklistConfig = getBlacklist(),
    ): Boolean {
        if (config.isEmpty) return false
        val blockedTags = normalizeSet(config.blockedTags)
        val blockedKeywords = normalizeSet(config.blockedKeywords)

        if (blockedTags.isNotEmpty()) {
            val normalizedItemTags = tags.mapNotNull(::normalizeTerm)
            if (normalizedItemTags.any { it in blockedTags }) {
                return true
            }
        }

        if (blockedKeywords.isNotEmpty()) {
            val haystack =
                buildList {
                    add(title)
                    addAll(altTitles)
                    if (!description.isNullOrBlank()) add(description)
                    addAll(tags)
                }.joinToString(" ").lowercase(Locale.ROOT)
            if (blockedKeywords.any { keyword -> keyword in haystack }) {
                return true
            }
        }

        return false
    }

    companion object {
        const val KEY_SAVED_SEARCH_FEEDS = "saved_search_feeds"
        const val KEY_FEEDS_GLOBAL_AUTO_REFRESH = "saved_search_feeds_auto_refresh"
        const val KEY_BROWSE_BLACKLIST_TAGS = "browse_blacklist_tags"
        const val KEY_BROWSE_BLACKLIST_KEYWORDS = "browse_blacklist_keywords"

        private val DEFAULT_JSON = Json { ignoreUnknownKeys = true }

        private fun normalizeTerm(raw: String): String? =
            raw.trim().lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }

        private fun normalizeSet(values: Collection<String>): Set<String> =
            values.mapNotNullTo(linkedSetOf(), ::normalizeTerm)
    }
}
