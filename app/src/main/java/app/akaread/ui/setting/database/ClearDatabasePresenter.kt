package app.akaread.ui.setting.database

import app.akaread.di.AppGraph
import app.akaread.source.SourceManager
import app.akaread.ui.base.presenter.BaseCoroutinePresenter
import app.akaread.util.system.launchIO
import app.akaread.util.system.withUIContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class ClearDatabasePresenter : BaseCoroutinePresenter<ClearDatabaseController>() {
    private val db = AppGraph.get().databaseHelper

    private val sourceManager = AppGraph.get().sourceManager

    private var loadJob: Job? = null

    var sortBy = SortSources.ALPHA
        private set

    var hasStubSources = false

    enum class SortSources {
        ALPHA,
        MOST_ENTRIES,
    }

    override fun onCreate() {
        super.onCreate()
        getDatabaseSources()
    }

    fun clearDatabaseForSourceIds(
        sources: List<Long>,
        keepReadManga: Boolean,
    ) {
        presenterScope.launchIO {
            withContext(NonCancellable) {
                if (keepReadManga) {
                    db.deleteMangasNotInLibraryAndNotReadBySourceIds(sources).executeAsBlocking()
                } else {
                    db.deleteMangasNotInLibraryBySourceIds(sources).executeAsBlocking()
                }
                db.deleteHistoryNoLastRead().executeAsBlocking()
            }
            withUIContext {
                getDatabaseSources()
            }
        }
    }

    fun reorder(sortBy: SortSources) {
        this.sortBy = sortBy
        getDatabaseSources()
    }

    private fun getDatabaseSources() {
        val currentSortBy = sortBy
        loadJob?.cancel()
        loadJob =
            presenterScope.launchIO {
                var foundStubSources = false
                val sources =
                    db
                        .getSourceIdsWithNonLibraryManga()
                        .executeAsBlocking()
                        .map {
                            val sourceObj = sourceManager.getOrStub(it.source)
                            foundStubSources = sourceObj is SourceManager.StubSource || foundStubSources
                            ClearDatabaseSourceItem(sourceObj, it.count)
                        }.sortedWith(
                            compareBy(
                                {
                                    when (currentSortBy) {
                                        SortSources.ALPHA -> it.source.name
                                        SortSources.MOST_ENTRIES -> Int.MAX_VALUE - it.mangaCount
                                    }
                                },
                                { it.source.name },
                            ),
                        )
                withUIContext {
                    hasStubSources = foundStubSources
                    view?.setItems(sources)
                }
            }
    }
}
