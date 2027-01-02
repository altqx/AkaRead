package app.akaread.ui.more.stats

import app.akaread.R
import app.akaread.core.database.dao.ReadingSessionDao
import app.akaread.core.database.repository.CategoryRepository
import app.akaread.core.database.repository.ChapterRepository
import app.akaread.core.database.repository.HistoryRepository
import app.akaread.core.database.repository.MangaRepository
import app.akaread.core.database.repository.StubSourceRepository
import app.akaread.core.database.repository.TrackRepository
import app.akaread.core.model.Chapter
import app.akaread.core.model.ReadingSession
import app.akaread.core.model.Series
import app.akaread.data.analytics.ReadingAnalyticsEngine
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.LibraryManga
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
import app.akaread.ui.more.stats.compose.ReadingAnalyticsSummary
import app.akaread.ui.more.stats.compose.RecentReadingDayUi
import app.akaread.ui.more.stats.compose.RoomRepositorySummary
import app.akaread.util.manga.FetchInterval
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MS_PER_HOUR = 3_600_000.0
private const val RECENT_DAYS_LIMIT = 5
private const val SEVEN_DAY_WINDOW = 7
private const val THIRTY_DAY_WINDOW = 30
private val RECENT_DAY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)

internal data class StatsOverviewSnapshot(
    val mangaDistinct: List<LibraryManga>,
    val tracksByMangaId: Map<Long, List<Track>>,
    val globalUpdateCount: Int,
    val chaptersDownloaded: Int,
    val readDurationText: String,
    val sourcesCount: Int,
    val trackersCount: Int,
)

internal data class CatchUpTarget(
    val seriesId: Long,
    val seriesTitle: String?,
    val remainingChapters: Int,
    val remainingPages: Int? = null,
)

internal fun selectCatchUpTarget(
    favorites: List<Series>,
    unreadBySeries: Map<Long, List<Chapter>>,
    sessions: List<ReadingSession>,
): CatchUpTarget? {
    val favoritesById = favorites.associateBy { it.id }
    val recentUnfinishedSeriesId =
        sessions
            .sortedByDescending { maxOf(it.endedAt, it.startedAt) }
            .firstOrNull { session -> !unreadBySeries[session.seriesId].isNullOrEmpty() && session.seriesId in favoritesById }
            ?.seriesId

    if (recentUnfinishedSeriesId != null) {
        val series = favoritesById.getValue(recentUnfinishedSeriesId)
        val unread = unreadBySeries[recentUnfinishedSeriesId].orEmpty()
        val knownRemainingPages =
            if (unread.isNotEmpty() && unread.all { it.pagesLeft > 0 }) {
                unread.sumOf { it.pagesLeft }
            } else {
                null
            }
        return CatchUpTarget(
            seriesId = series.id,
            seriesTitle = series.title.takeIf { it.isNotBlank() },
            remainingChapters = unread.size,
            remainingPages = knownRemainingPages,
        )
    }

    val totalUnread = unreadBySeries.values.sumOf { it.size }
    if (totalUnread <= 0) return null
    return CatchUpTarget(
        seriesId = -1L,
        seriesTitle = null,
        remainingChapters = totalUnread,
        remainingPages = null,
    )
}

internal fun buildReadingAnalyticsSummary(
    engine: ReadingAnalyticsEngine,
    sessions: List<ReadingSession>,
    roomSummary: RoomRepositorySummary = RoomRepositorySummary(),
    seriesGenres: Map<Long, List<String>> = emptyMap(),
    forecastTarget: CatchUpTarget? = null,
    today: LocalDate = LocalDate.now(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): ReadingAnalyticsSummary {
    val validSessions = sessions.filter { it.durationMs > 0L || it.pagesTurned > 0 }
    val hasSessions = validSessions.isNotEmpty()

    val rolling7 =
        engine.computeRollingGoals(
            sessions = validSessions,
            today = today,
            windowDays = SEVEN_DAY_WINDOW,
            zoneId = zoneId,
        )
    val rolling30 =
        engine.computeRollingGoals(
            sessions = validSessions,
            today = today,
            windowDays = THIRTY_DAY_WINDOW,
            zoneId = zoneId,
        )
    val hourly = engine.buildHourlyTimeline(validSessions, zoneId)
    val peakHour = hourly.filter { it.durationMs > 0L }.maxByOrNull { it.durationMs }?.hour

    val totalDurationMs = validSessions.sumOf { it.durationMs.coerceAtLeast(0L) }
    val totalPages = validSessions.sumOf { it.pagesTurned.coerceAtLeast(0) }
    val pagesPerHour =
        if (totalDurationMs > 0L && totalPages > 0) {
            val rawVelocity = totalPages.toDouble() / (totalDurationMs / MS_PER_HOUR)
            rawVelocity.coerceIn(
                ReadingAnalyticsEngine.MIN_PAGES_PER_MINUTE * 60.0,
                ReadingAnalyticsEngine.MAX_PAGES_PER_MINUTE * 60.0,
            )
        } else {
            null
        }

    val periodReview =
        engine.buildPeriodReview(
            sessions = validSessions,
            startDate = today.minusDays((THIRTY_DAY_WINDOW - 1).toLong()),
            endDateInclusive = today,
            seriesGenres = seriesGenres,
            zoneId = zoneId,
        )

    val heatmap = engine.buildDailyHeatmap(validSessions, zoneId)
    val recentDays =
        heatmap.values
            .filter { !it.date.isAfter(today) }
            .sortedByDescending { it.date }
            .take(RECENT_DAYS_LIMIT)
            .map { day ->
                RecentReadingDayUi(
                    label = day.date.format(RECENT_DAY_FORMATTER),
                    durationMs = day.durationMs,
                    durationText = formatReadDuration(day.durationMs, blankValue = "0s"),
                    pagesTurned = day.pagesTurned,
                    sessionCount = day.sessionCount,
                )
            }

    val catchUpEstimate =
        forecastTarget
            ?.takeIf { it.remainingChapters > 0 }
            ?.let { target ->
                engine.estimateCatchUpTime(
                    seriesId = target.seriesId,
                    remainingChapters = target.remainingChapters,
                    remainingPages = target.remainingPages,
                    sessions = validSessions,
                )
            }

    return ReadingAnalyticsSummary(
        hasSessions = hasSessions,
        totalSessions = validSessions.size,
        currentStreakDays = rolling30.currentStreakDays,
        longestStreakDays = rolling30.longestStreakDays,
        pagesPerHour = pagesPerHour,
        peakHour = peakHour,
        peakHourLabel = peakHour?.let { hour -> String.format(Locale.US, "%02d:00", hour) },
        sevenDayDurationMs = rolling7.totalDurationInWindowMs,
        sevenDayDurationText = formatReadDuration(rolling7.totalDurationInWindowMs, blankValue = "0s"),
        sevenDayPages = rolling7.totalPagesInWindow,
        sevenDayActiveDays = rolling7.activeDaysInWindow,
        thirtyDayDurationMs = rolling30.totalDurationInWindowMs,
        thirtyDayDurationText = formatReadDuration(rolling30.totalDurationInWindowMs, blankValue = "0s"),
        thirtyDayPages = rolling30.totalPagesInWindow,
        thirtyDayActiveDays = rolling30.activeDaysInWindow,
        thirtyDayGoalMetDays = rolling30.goalMetDaysInWindow,
        completionForecastSeriesTitle = catchUpEstimate?.let { forecastTarget?.seriesTitle },
        completionForecastChapters = catchUpEstimate?.remainingChapters ?: 0,
        completionForecastDurationMs = catchUpEstimate?.estimatedDurationMs ?: 0L,
        completionForecastDurationText =
            catchUpEstimate
                ?.takeIf { it.estimatedDurationMs > 0L }
                ?.let { formatReadDuration(it.estimatedDurationMs, blankValue = "0s") },
        topGenre = periodReview.topGenres.firstOrNull()?.genre,
        recentDays = recentDays,
        roomSummary = roomSummary,
    )
}

class StatsPresenter(
    private val db: DatabaseHelper = AppGraph.get().databaseHelper,
    private val prefs: PreferencesHelper = AppGraph.get().preferencesHelper,
    private val trackManager: TrackManager = AppGraph.get().trackManager,
    private val downloadManager: DownloadManager = AppGraph.get().downloadManager,
    private val sourceManager: SourceManager = AppGraph.get().sourceManager,
    private val readingAnalyticsEngine: ReadingAnalyticsEngine = AppGraph.get().readingAnalyticsEngine,
    private val readingSessionDao: ReadingSessionDao = AppGraph.get().readingSessionDao,
    private val mangaRepository: MangaRepository = AppGraph.get().mangaRepository,
    private val chapterRepository: ChapterRepository = AppGraph.get().chapterRepository,
    private val categoryRepository: CategoryRepository = AppGraph.get().categoryRepository,
    private val historyRepository: HistoryRepository = AppGraph.get().historyRepository,
    private val trackRepository: TrackRepository = AppGraph.get().trackRepository,
    private val stubSourceRepository: StubSourceRepository = AppGraph.get().stubSourceRepository,
) {
    internal fun loadOverviewSnapshot(): StatsOverviewSnapshot {
        val library = db.getLibraryMangas().executeAsBlocking()
        val distinct = library.distinct()
        val tracksByManga = db.getTracks().executeAsBlocking().groupBy { it.manga_id }
        return StatsOverviewSnapshot(
            mangaDistinct = distinct,
            tracksByMangaId = tracksByManga,
            globalUpdateCount = getGlobalUpdateManga(library).count(),
            chaptersDownloaded = distinct.sumOf { downloadManager.getDownloadCount(it) },
            readDurationText = getReadDuration(),
            sourcesCount = getSources().count(),
            trackersCount = getLoggedTrackers().count(),
        )
    }

    internal suspend fun loadReadingAnalyticsSummary(
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ReadingAnalyticsSummary =
        withContext(Dispatchers.IO) {
            val sessions =
                readingSessionDao.getAll().map { entity ->
                    ReadingSession(
                        id = entity.id,
                        seriesId = entity.seriesId,
                        chapterId = entity.chapterId,
                        startedAt = entity.startedAt,
                        endedAt = entity.endedAt,
                        durationMs = entity.durationMs,
                        pagesTurned = entity.pagesTurned,
                    )
                }
            val favorites = mangaRepository.getFavorites()
            val chaptersBySeries = chapterRepository.getBySeriesIds(favorites.map { it.id })
            val categories = categoryRepository.getAll()
            val histories = historyRepository.getAll()
            val tracks = trackRepository.getAll()
            val stubSources = stubSourceRepository.getAll()

            val unreadBySeries = chaptersBySeries.mapValues { (_, chapters) -> chapters.filterNot { it.read } }
            val roomSummary =
                RoomRepositorySummary(
                    favoriteSeriesCount = favorites.size,
                    totalChaptersCount = chaptersBySeries.values.sumOf { it.size },
                    unreadChaptersCount = unreadBySeries.values.sumOf { it.size },
                    categoryCount = categories.size,
                    historyEntryCount = histories.size,
                    trackedSeriesCount = tracks.map { it.seriesId }.distinct().size,
                    stubSourceCount = stubSources.size,
                )

            buildReadingAnalyticsSummary(
                engine = readingAnalyticsEngine,
                sessions = sessions,
                roomSummary = roomSummary,
                seriesGenres = favorites.associate { it.id to it.genres },
                forecastTarget = selectCatchUpTarget(favorites, unreadBySeries, sessions),
                today = today,
                zoneId = zoneId,
            )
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

    fun getGlobalUpdateManga(libraryMangas: List<LibraryManga>): Map<Long?, List<LibraryManga>> {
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

    fun get10PointScore(track: Track): Float? {
        val service = trackManager.getService(track.sync_id)
        return service?.get10PointScore(track.score)
    }

    fun getReadDuration(): String {
        val chaptersTime = db.getTotalReadDuration()
        return chaptersTime.getReadDuration(prefs.context.getString(R.string.none))
    }
}
