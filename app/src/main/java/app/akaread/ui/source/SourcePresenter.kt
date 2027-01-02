package app.akaread.ui.source

import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import app.akaread.extension.ExtensionManager
import eu.kanade.tachiyomi.source.CatalogueSource
import app.akaread.source.LocalSource
import app.akaread.source.SourceManager
import app.akaread.util.system.withUIContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.TreeMap

/**
 * Presenter of [BrowseController]
 * Function calls should be done from here. UI calls should be done from the controller.
 *
 * @param sourceManager manages the different sources.
 * @param preferences application preferences.
 */
class SourcePresenter(
    val controller: BrowseController,
    val sourceManager: SourceManager = AppGraph.get().sourceManager,
    val extensionManager: ExtensionManager = AppGraph.get().extensionManager,
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
) {
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    var sources = getEnabledSources()

    var sourceItems = emptyList<SourceItem>()
    var lastUsedItem: SourceItem? = null

    var lastUsedJob: Job? = null
    private var loadSourcesJob: Job? = null

    fun onCreate() {
        if (!scope.isActive) {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        }
        if (lastSources != null) {
            if (sourceItems.isEmpty()) {
                sourceItems = lastSources ?: emptyList()
            }
            lastUsedItem = lastUsedItemRem
            lastSources = null
            lastUsedItemRem = null
        }

        loadSources()
    }

    /**
     * Unsubscribe and create a new subscription to fetch enabled sources.
     */
    private fun loadSources() {
        val currentSources = sources
        loadSourcesJob?.cancel()
        loadSourcesJob =
            scope.launch {
                val pinnedSources = mutableListOf<SourceItem>()
                val pinnedCatalogues = preferences.pinnedCatalogues().get()

                val map =
                    TreeMap<String, MutableList<CatalogueSource>> { d1, d2 ->
                        when {
                            d1 == "" && d2 != "" -> 1
                            d2 == "" && d1 != "" -> -1
                            else -> d1.compareTo(d2)
                        }
                    }
                val byLang = currentSources.groupByTo(map) { it.lang }
                val newSourceItems =
                    byLang.flatMap {
                        val langItem = LangItem(it.key)
                        it.value.map { source ->
                            val isPinned = source.id.toString() in pinnedCatalogues
                            if (isPinned) {
                                pinnedSources.add(SourceItem(source, LangItem(PINNED_KEY)))
                            }

                            SourceItem(source, langItem, isPinned)
                        }
                    }

                val finalSourceItems =
                    if (pinnedSources.isNotEmpty()) {
                        pinnedSources + newSourceItems
                    } else {
                        newSourceItems
                    }

                val newLastUsedItem = getLastUsedSource(preferences.lastUsedCatalogueSource().get())
                withUIContext {
                    sourceItems = finalSourceItems
                    lastUsedItem = newLastUsedItem
                    controller.setSources(sourceItems, lastUsedItem)
                    loadLastUsedSource()
                }
            }
    }

    private fun loadLastUsedSource() {
        lastUsedJob?.cancel()
        lastUsedJob =
            preferences
                .lastUsedCatalogueSource()
                .asFlow()
                .drop(1)
                .onEach {
                    val updatedLastUsed = getLastUsedSource(it)
                    withUIContext {
                        lastUsedItem = updatedLastUsed
                        controller.setLastUsedSource(lastUsedItem)
                    }
                }.launchIn(scope)
    }

    private fun getLastUsedSource(value: Long): SourceItem? =
        (sourceManager.get(value) as? CatalogueSource)?.let { source ->
            val pinnedCatalogues = preferences.pinnedCatalogues().get()
            val isPinned = source.id.toString() in pinnedCatalogues
            if (isPinned) {
                null
            } else {
                SourceItem(source, LangItem(LAST_USED_KEY), isPinned)
            }
        }

    fun updateSources() {
        sources = getEnabledSources()
        loadSources()
    }

    fun onDestroy() {
        lastSources = sourceItems
        lastUsedItemRem = lastUsedItem
        loadSourcesJob?.cancel()
        loadSourcesJob = null
        lastUsedJob?.cancel()
        lastUsedJob = null
        scope.cancel()
    }

    /**
     * Returns a list of enabled sources ordered by language and name.
     *
     * @return list containing enabled sources.
     */
    private fun getEnabledSources(): List<CatalogueSource> {
        val languages = preferences.enabledLanguages().get()
        val hiddenCatalogues = preferences.hiddenSources().get()

        return sourceManager
            .getCatalogueSources()
            .filter { it.lang in languages || it.id == LocalSource.ID }
            .filterNot { it.id.toString() in hiddenCatalogues }
            .sortedBy { "(${it.lang}) ${it.name}" }
    }

    companion object {
        const val PINNED_KEY = "pinned"
        const val LAST_USED_KEY = "last_used"

        private var lastSources: List<SourceItem>? = null
        private var lastUsedItemRem: SourceItem? = null

        fun onLowMemory() {
            lastSources = null
            lastUsedItemRem = null
        }
    }
}
