package app.akaread.ui.more.stats

import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.Track
import app.akaread.data.download.DownloadManager
import app.akaread.data.preference.MANGA_HAS_UNREAD
import app.akaread.data.preference.MANGA_NON_COMPLETED
import app.akaread.data.preference.MANGA_NON_READ
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.track.TrackManager
import app.akaread.data.track.TrackService
import app.akaread.di.AppGraph
import app.akaread.source.SourceManager
import app.akaread.ui.more.stats.StatsHelper.getReadDuration
import app.akaread.util.manga.FetchInterval
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SManga
import java.time.LocalDate
import java.time.ZoneId

internal data class StatsOverviewSnapshot(
    val mangaDistinct: List<LibraryManga>,
    val tracksByMangaId: Map<Long, List<Track>>,
    val globalUpdateCount: Int,
    val chaptersDownloaded: Int,
    val readDurationText: String,
    val sourcesCount: Int,
    val trackersCount: Int,
)

/**
 * Presenter of [StatsController].
 */
class StatsPresenter(
    private val db: DatabaseHelper = AppGraph.get().databaseHelper,
    private val prefs: PreferencesHelper = AppGraph.get().preferencesHelper,
    private val trackManager: TrackManager = AppGraph.get().trackManager,
    private val downloadManager: DownloadManager = AppGraph.get().downloadManager,
    private val sourceManager: SourceManager = AppGraph.get().sourceManager,
) {
    private var cachedLibraryMangas: List<LibraryManga>? = null
    private var cachedTracksByMangaId: Map<Long, List<Track>>? = null

    val mangaDistinct: List<LibraryManga>
        get() = getLibrary().distinct()

    internal fun loadOverviewSnapshot(): StatsOverviewSnapshot {
        val library = db.getLibraryMangas().executeAsBlocking()
        val distinct = library.distinct()
        val tracksByManga = db.getTracks().executeAsBlocking().groupBy { it.manga_id }
        cachedLibraryMangas = library
        cachedTracksByMangaId = tracksByManga
        return StatsOverviewSnapshot(
            mangaDistinct = distinct,
            tracksByMangaId = tracksByManga,
            globalUpdateCount = getGlobalUpdateManga(library).count(),
            chaptersDownloaded = distinct.sumOf { getDownloadCount(it) },
            readDurationText = getReadDuration(),
            sourcesCount = getSources().count(),
            trackersCount = getLoggedTrackers().count(),
        )
    }

    private fun getLibrary(): List<LibraryManga> =
        cachedLibraryMangas ?: db.getLibraryMangas().executeAsBlocking().also { cachedLibraryMangas = it }

    fun getTracks(manga: Manga): List<Track> {
        val mangaId = manga.id ?: return emptyList()
        val byManga =
            cachedTracksByMangaId ?: db.getTracks().executeAsBlocking().groupBy { it.manga_id }.also {
                cachedTracksByMangaId = it
            }
        return byManga[mangaId].orEmpty()
    }

    fun getLoggedTrackers(): List<TrackService> = trackManager.services.filter { it.isLogged }

    fun getSources(): List<CatalogueSource> {
        val languages = prefs.enabledLanguages().get()
        val hiddenCatalogues = prefs.hiddenSources().get()
        return sourceManager
            .getCatalogueSources()
            .filter { it.lang in languages }
            .filterNot { it.id.toString() in hiddenCatalogues }
    }

    fun getGlobalUpdateManga(libraryMangas: List<LibraryManga> = getLibrary()): Map<Long?, List<LibraryManga>> {
        val includedCategories = prefs.libraryUpdateCategories().get().map(String::toInt)
        val excludedCategories = prefs.libraryUpdateCategoriesExclude().get().map(String::toInt)
        val restrictions = prefs.libraryUpdateMangaRestriction().get()
        val fetchWindowUpperBound = FetchInterval.getWindow(LocalDate.now(), ZoneId.systemDefault()).last
        return libraryMangas
            .groupBy { it.id }
            .filterNot { it.value.any { manga -> manga.category in excludedCategories } }
            .filter { includedCategories.isEmpty() || it.value.any { manga -> manga.category in includedCategories } }
            .filterNot {
                val manga = it.value.first()
                (MANGA_NON_COMPLETED in restrictions && manga.status == SManga.COMPLETED) ||
                    (MANGA_HAS_UNREAD in restrictions && manga.unread != 0) ||
                    (MANGA_NON_READ in restrictions && manga.totalChapters > 0 && !manga.hasRead) ||
                    FetchInterval.shouldSkipForReleasePeriod(restrictions, manga.next_update, fetchWindowUpperBound)
            }
    }

    fun getDownloadCount(manga: LibraryManga): Int = downloadManager.getDownloadCount(manga)

    fun get10PointScore(track: Track): Float? {
        val service = trackManager.getService(track.sync_id)
        return service?.get10PointScore(track.score)
    }

    fun getReadDuration(): String {
        val chaptersTime = db.getTotalReadDuration()
        return chaptersTime.getReadDuration(prefs.context.getString(R.string.none))
    }
}
