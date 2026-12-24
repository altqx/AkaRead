package app.akaread.data.merged

import app.akaread.data.database.models.Manga
import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.preference.PreferenceStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class MergedSeriesManager(
    preferenceStore: PreferenceStore,
    private val json: Json = defaultJson,
) {
    private val storagePref: Preference<String> =
        preferenceStore.getString(PreferenceKeys.mergedSeriesConfigs, "[]")

    private val lock = Any()
    private val _configs = MutableStateFlow(loadConfigs())
    val configs: StateFlow<List<MergedSeriesConfig>> = _configs.asStateFlow()

    fun getAll(): List<MergedSeriesConfig> = _configs.value

    fun getConfig(
        primaryUrl: String,
        primarySourceId: Long,
    ): MergedSeriesConfig? =
        _configs.value.firstOrNull {
            it.primaryUrl == primaryUrl && it.primarySourceId == primarySourceId
        }

    fun getConfig(series: Manga): MergedSeriesConfig? = getConfig(series.url, series.source)

    fun getSettings(
        primaryUrl: String,
        primarySourceId: Long,
    ): MergeSettings = getConfig(primaryUrl, primarySourceId)?.settings ?: MergeSettings()

    fun getLinkedReferences(
        primaryUrl: String,
        primarySourceId: Long,
    ): List<MergedSeriesReference> = getConfig(primaryUrl, primarySourceId)?.orderedEnabledReferences().orEmpty()

    fun findConfigContaining(
        url: String,
        sourceId: Long,
    ): MergedSeriesConfig? =
        _configs.value.firstOrNull { config ->
            (config.primaryUrl == url && config.primarySourceId == sourceId) ||
                config.references.any { it.url == url && it.sourceId == sourceId }
        }

    fun linkSeries(
        primaryUrl: String,
        primarySourceId: Long,
        reference: MergedSeriesReference,
        settings: MergeSettings? = null,
    ): MergedSeriesConfig {
        require(primaryUrl.isNotBlank()) { "Primary Series URL must not be blank" }
        require(reference.url.isNotBlank()) { "Linked Series URL must not be blank" }
        return mutate { current ->
            val existing =
                current.firstOrNull {
                    it.primaryUrl == primaryUrl && it.primarySourceId == primarySourceId
                }
            val baseRefs = existing?.references.orEmpty().filterNot { it.key == reference.key }
            val updatedRefs = baseRefs + reference
            val baseSettings = settings ?: existing?.settings ?: MergeSettings()
            val updatedPriorityOrder =
                buildPriorityOrder(
                    existingOrder = baseSettings.sourcePriorityOrder,
                    primarySourceId = primarySourceId,
                    references = updatedRefs,
                )
            val updatedConfig =
                MergedSeriesConfig(
                    primaryUrl = primaryUrl,
                    primarySourceId = primarySourceId,
                    references = updatedRefs,
                    settings = baseSettings.copy(sourcePriorityOrder = updatedPriorityOrder),
                )
            val next =
                current.filterNot {
                    it.primaryUrl == primaryUrl && it.primarySourceId == primarySourceId
                } + updatedConfig
            next to updatedConfig
        }
    }

    fun unlinkSeries(
        primaryUrl: String,
        primarySourceId: Long,
        referenceUrl: String,
        referenceSourceId: Long,
    ): MergedSeriesConfig? =
        mutate { current ->
            val existing =
                current.firstOrNull {
                    it.primaryUrl == primaryUrl && it.primarySourceId == primarySourceId
                } ?: return@mutate current to null
            val remainingRefs =
                existing.references.filterNot {
                    it.url == referenceUrl && it.sourceId == referenceSourceId
                }
            val withoutCurrent =
                current.filterNot {
                    it.primaryUrl == primaryUrl && it.primarySourceId == primarySourceId
                }
            if (remainingRefs.isEmpty()) {
                withoutCurrent to null
            } else {
                val updated =
                    existing.copy(
                        references = remainingRefs,
                        settings =
                            existing.settings.copy(
                                sourcePriorityOrder =
                                    existing.settings.sourcePriorityOrder.filter { sourceId ->
                                        sourceId == primarySourceId || remainingRefs.any { it.sourceId == sourceId }
                                    },
                            ),
                    )
                (withoutCurrent + updated) to updated
            }
        }

    fun updateSettings(
        primaryUrl: String,
        primarySourceId: Long,
        settings: MergeSettings,
    ): MergedSeriesConfig? =
        mutate { current ->
            val existing =
                current.firstOrNull {
                    it.primaryUrl == primaryUrl && it.primarySourceId == primarySourceId
                } ?: return@mutate current to null
            val updated = existing.copy(settings = settings)
            val next =
                current.map {
                    if (it.primaryUrl == primaryUrl && it.primarySourceId == primarySourceId) updated else it
                }
            next to updated
        }

    fun reorderSources(
        primaryUrl: String,
        primarySourceId: Long,
        sourcePriorityOrder: List<Long>,
    ): MergedSeriesConfig? =
        mutate { current ->
            val existing =
                current.firstOrNull {
                    it.primaryUrl == primaryUrl && it.primarySourceId == primarySourceId
                } ?: return@mutate current to null
            val normalizedOrder = sourcePriorityOrder.distinct()
            val updatedRefs =
                existing.references.map { ref ->
                    val rank = normalizedOrder.indexOf(ref.sourceId)
                    if (rank >= 0) ref.copy(priority = rank) else ref
                }
            val updated =
                existing.copy(
                    references = updatedRefs,
                    settings = existing.settings.copy(sourcePriorityOrder = normalizedOrder),
                )
            val next =
                current.map {
                    if (it.primaryUrl == primaryUrl && it.primarySourceId == primarySourceId) updated else it
                }
            next to updated
        }

    fun removeConfig(
        primaryUrl: String,
        primarySourceId: Long,
    ): Boolean =
        mutate { current ->
            val next =
                current.filterNot {
                    it.primaryUrl == primaryUrl && it.primarySourceId == primarySourceId
                }
            next to (next.size != current.size)
        }

    fun exportBackupEntries(): List<BackupMergedEntry> =
        _configs.value.map { BackupMergedEntry.fromConfig(it) }

    fun restoreBackupEntries(entries: List<BackupMergedEntry>): Int {
        if (entries.isEmpty()) return 0
        return mutate { current ->
            val byPrimaryKey = LinkedHashMap<MergedSeriesKey, MergedSeriesConfig>()
            current.forEach { byPrimaryKey[it.primaryKey] = it }
            var restoredCount = 0
            entries.forEach { entry ->
                if (entry.primaryUrl.isBlank()) return@forEach
                val config = entry.toConfig()
                val existing = byPrimaryKey[config.primaryKey]
                if (existing == null) {
                    byPrimaryKey[config.primaryKey] = config
                } else {
                    val mergedRefs = LinkedHashMap<MergedSeriesKey, MergedSeriesReference>()
                    existing.references.forEach { mergedRefs[it.key] = it }
                    config.references.forEach { mergedRefs[it.key] = it }
                    byPrimaryKey[config.primaryKey] =
                        config.copy(references = mergedRefs.values.toList())
                }
                restoredCount++
            }
            byPrimaryKey.values.toList() to restoredCount
        }
    }

    private fun buildPriorityOrder(
        existingOrder: List<Long>,
        primarySourceId: Long,
        references: List<MergedSeriesReference>,
    ): List<Long> {
        val result = LinkedHashSet<Long>()
        existingOrder.forEach { result.add(it) }
        result.add(primarySourceId)
        references.forEach { result.add(it.sourceId) }
        return result.toList()
    }

    private fun <R> mutate(block: (List<MergedSeriesConfig>) -> Pair<List<MergedSeriesConfig>, R>): R =
        synchronized(lock) {
            val (next, result) = block(_configs.value)
            _configs.value = next
            persistConfigs(next)
            result
        }

    private fun loadConfigs(): List<MergedSeriesConfig> {
        val raw = storagePref.get()
        if (raw.isBlank() || raw == "[]") return emptyList()
        return runCatching { json.decodeFromString<List<MergedSeriesConfig>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun persistConfigs(configs: List<MergedSeriesConfig>) {
        storagePref.set(json.encodeToString(configs))
    }

    companion object {
        private val defaultJson =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            }
    }
}
