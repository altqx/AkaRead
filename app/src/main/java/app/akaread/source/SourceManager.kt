package app.akaread.source

import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source

import android.content.Context
import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.extension.ExtensionManager
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.source.online.DelegatedHttpSource
import app.akaread.source.selfhosted.SelfHostedServerStore
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.source.online.all.Cubari
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import app.akaread.data.database.models.StubSource as DbStubSource
import app.akaread.di.fromAppGraph

class SourceManager(
    private val context: Context,
    private val extensionManager: ExtensionManager,
) {
    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }
    private val selfHostedServerStore: SelfHostedServerStore by fromAppGraph { it.selfHostedServerStore }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val localSource = LocalSource(context)
    private val sourcesMapFlow = MutableStateFlow(ConcurrentHashMap<Long, Source>(mapOf(LocalSource.ID to localSource)))
    private val initialSourcesLoaded = CompletableDeferred<Unit>()

    val isLoaded: Boolean
        get() = initialSourcesLoaded.isCompleted

    suspend fun awaitLoaded() {
        initialSourcesLoaded.await()
    }

    suspend fun awaitOrStub(sourceKey: Long): Source {
        if (sourceKey != LocalSource.ID && !isLoaded && get(sourceKey) == null) {
            awaitLoaded()
        }
        return getOrStub(sourceKey)
    }

    private val stubSourcesMap = ConcurrentHashMap<Long, StubSource>()

    private val storedStubSources = ConcurrentHashMap<Long, DbStubSource>()
    private val storedStubSourcesLoaded = AtomicBoolean(false)
    private val missingStubSourceIds = ConcurrentHashMap.newKeySet<Long>()

    val catalogueSources: Flow<List<CatalogueSource>> = sourcesMapFlow.map { it.values.filterIsInstance<CatalogueSource>() }
    val onlineSources: Flow<List<HttpSource>> = catalogueSources.map { it.filterIsInstance<HttpSource>() }

    private val delegatedSources =
        listOf(
            DelegatedSource(
                "cubari.moe",
                6338219619148105941,
                Cubari(),
            ),
        ).associateBy { it.sourceId }

    init {
        scope.launch {
            runCatching { db.getStubSources().executeAsBlocking() }
                .onSuccess { sources ->
                    sources.forEach { storedStubSources.putIfAbsent(it.id, it) }
                    missingStubSourceIds.clear()
                    storedStubSourcesLoaded.set(true)
                }.onFailure { Timber.e(it, "Failed to load stub sources") }
        }

        scope.launch {
            combine(
                extensionManager.isInitialized,
                extensionManager.installedExtensionsFlow,
                selfHostedServerStore.serversFlow,
            ) { initialized, _, _ ->
                initialized to extensionManager.installedExtensionsFlow.value
            }.collectLatest { (initialized, extensions) ->
                val mutableMap = ConcurrentHashMap<Long, Source>(mapOf(LocalSource.ID to localSource))
                val stubs = mutableListOf<DbStubSource>()
                extensions.forEach { extension ->
                    extension.sources.forEach {
                        mutableMap[it.id] = it
                        stubs += DbStubSource(id = it.id, lang = it.lang, name = it.name)
                    }
                }
                selfHostedServerStore.getEnabledSources().forEach { source ->
                    mutableMap[source.id] = source
                    stubs += DbStubSource(id = source.id, lang = source.lang, name = source.name)
                }
                delegatedSources.forEach { (sourceId, delegated) ->
                    delegated.delegatedHttpSource.delegate = mutableMap[sourceId] as? HttpSource
                }
                sourcesMapFlow.value = mutableMap
                if (initialized) {
                    initialSourcesLoaded.complete(Unit)
                }
                registerStubSources(stubs)
            }
        }
    }

    fun get(sourceKey: Long): Source? = sourcesMapFlow.value[sourceKey]

    fun getOrStub(sourceKey: Long): Source =
        sourcesMapFlow.value[sourceKey] ?: stubSourcesMap.getOrPut(sourceKey) {
            StubSource(sourceKey)
        }

    fun registerStubSources(sources: Collection<DbStubSource>) {
        val toUpsert =
            sources.mapNotNull { candidate ->
                val name = candidate.name.trim()
                if (name.isBlank() || name.toLongOrNull() != null) return@mapNotNull null
                val existing = storedStubSources[candidate.id]
                val lang = candidate.lang.ifBlank { existing?.lang.orEmpty() }
                if (existing != null && existing.name == name && existing.lang == lang) {
                    return@mapNotNull null
                }
                DbStubSource(id = candidate.id, lang = lang, name = name).also {
                    storedStubSources[it.id] = it
                    missingStubSourceIds.remove(it.id)
                }
            }
        if (toUpsert.isNotEmpty()) {
            scope.launch {
                runCatching { db.upsertStubSources(toUpsert).executeAsBlocking() }
                    .onFailure { Timber.e(it, "Failed to persist stub sources") }
            }
        }
    }

    fun isDelegatedSource(source: Source): Boolean = delegatedSources.values.count { it.sourceId == source.id } > 0

    fun getDelegatedSource(urlName: String): DelegatedHttpSource? =
        delegatedSources.values.find { it.urlName == urlName }?.delegatedHttpSource

    fun getAll(): List<Source> = sourcesMapFlow.value.values.toList()

    fun getOnlineSources() = sourcesMapFlow.value.values.filterIsInstance<HttpSource>()

    fun getCatalogueSources() = sourcesMapFlow.value.values.filterIsInstance<CatalogueSource>()

    @Suppress("OverridingDeprecatedMember")
    inner class StubSource(
        override val id: Long,
    ) : Source {
        override val name: String
            get() =
                extensionManager.getStubSource(id)?.name
                    ?: resolveStub()?.name?.takeIf { it.isNotBlank() }
                    ?: id.toString()

        override val lang: String
            get() =
                extensionManager.getStubSource(id)?.lang
                    ?: resolveStub()?.lang.orEmpty()

        override suspend fun getMangaDetails(manga: SManga): SManga = throw getSourceNotInstalledException()

        override suspend fun getChapterList(manga: SManga): List<SChapter> = throw getSourceNotInstalledException()

        override suspend fun getPageList(chapter: SChapter): List<Page> = throw getSourceNotInstalledException()

        override fun toString(): String = name

        private fun resolveStub(): DbStubSource? {
            storedStubSources[id]?.let { return it }
            if (storedStubSourcesLoaded.get() || !missingStubSourceIds.add(id)) {
                return null
            }
            return runCatching { db.getStubSource(id).executeAsBlocking() }
                .getOrNull()
                ?.also {
                    storedStubSources[id] = it
                    missingStubSourceIds.remove(id)
                }
        }

        private fun getSourceNotInstalledException(): Exception =
            SourceNotFoundException(
                context.getString(
                    R.string.source_not_installed_,
                    name,
                ),
                id,
            )

        override fun hashCode(): Int = id.hashCode()

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as StubSource
            return id == other.id
        }
    }

    private data class DelegatedSource(
        val urlName: String,
        val sourceId: Long,
        val delegatedHttpSource: DelegatedHttpSource,
    )
}

class SourceNotFoundException(
    message: String,
    val id: Long,
) : Exception(message)
