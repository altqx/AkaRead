package app.akaread.ui.migration

import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.PreferenceValues
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import app.akaread.extension.ExtensionManager
import app.akaread.source.LocalSource
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.SourceManager
import app.akaread.ui.base.presenter.BaseCoroutinePresenter
import app.akaread.util.system.executeOnIO
import app.akaread.util.system.withUIContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

abstract class BaseMigrationPresenter<T : BaseMigrationInterface>(
    protected val sourceManager: SourceManager = AppGraph.get().sourceManager,
    protected val db: DatabaseHelper = AppGraph.get().databaseHelper,
    val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
) : BaseCoroutinePresenter<T>() {
    private var selectedSource: Pair<String, Long>? = null
    var sourceItems = emptyList<SourceItem>()
        protected set

    var mangaItems = hashMapOf<Long, List<MangaItem>>()
        protected set
    protected val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }

    fun refreshMigrations() {
        presenterScope.launch {
            val favs = db.getFavoriteMangas().executeOnIO()
            sourceItems = findSourcesWithManga(favs)
            mangaItems =
                HashMap(
                    sourceItems.associate {
                        it.source.id to libraryToMigrationItem(favs, it.source.id)
                    },
                )
            withContext(Dispatchers.Main) {
                if (selectedSource != null) {
                    view?.setMigrationManga(selectedSource!!.first, mangaItems[selectedSource!!.second])
                } else {
                    view?.setMigrationSources(sourceItems)
                }
            }
        }
    }

    private fun findSourcesWithManga(library: List<Manga>): List<SourceItem> {
        val header = SelectionHeader()
        val sourceGroup = library.groupBy { it.source }
        val sortOrder = PreferenceValues.MigrationSourceOrder.fromPreference(preferences)
        val extensions = extensionManager.installedExtensionsFlow.value
        val obsoleteSources =
            extensions
                .filter { it.isObsolete }
                .map { it.sources }
                .flatten()
                .map { it.id }

        return sourceGroup
            .mapNotNull { if (it.key != LocalSource.ID) sourceManager.getOrStub(it.key) to it.value.size else null }
            .sortedWith(
                compareBy(
                    {
                        when (sortOrder) {
                            PreferenceValues.MigrationSourceOrder.Alphabetically -> it.first.name
                            PreferenceValues.MigrationSourceOrder.MostEntries -> Long.MAX_VALUE - it.second
                            PreferenceValues.MigrationSourceOrder.Obsolete ->
                                it.first !is SourceManager.StubSource &&
                                    it.first.id !in obsoleteSources
                        }
                    },
                    { it.first.name },
                ),
            ).map {
                SourceItem(
                    it.first,
                    header,
                    it.second,
                    it.first is SourceManager.StubSource,
                    it.first.id in obsoleteSources,
                )
            }
    }

    private fun libraryToMigrationItem(
        library: List<Manga>,
        sourceId: Long,
    ): List<MangaItem> =
        library
            .filter {
                it.source == sourceId
            }.map(::MangaItem)

    protected suspend fun firstTimeMigration() {
        val favs = db.getFavoriteMangas().executeOnIO()
        sourceItems = findSourcesWithManga(favs)
        mangaItems =
            HashMap(
                sourceItems.associate {
                    it.source.id to
                        libraryToMigrationItem(
                            favs,
                            it.source.id,
                        )
                },
            )
        withContext(Dispatchers.Main) {
            if (selectedSource != null) {
                view?.setMigrationManga(selectedSource!!.first, mangaItems[selectedSource!!.second])
            } else {
                view?.setMigrationSources(sourceItems)
            }
        }
    }

    fun setSelectedSource(source: Source) {
        selectedSource = source.name to source.id
        presenterScope.launch {
            withUIContext { view?.setMigrationManga(source.name, mangaItems[source.id]) }
        }
    }

    fun deselectSource() {
        selectedSource = null
        presenterScope.launch {
            withUIContext { view?.setMigrationSources(sourceItems) }
        }
    }
}

interface BaseMigrationInterface {
    fun setMigrationManga(
        title: String,
        manga: List<MangaItem>?,
    )

    fun setMigrationSources(sources: List<SourceItem>)
}
