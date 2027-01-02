package app.akaread.ui.more.stats.details

import android.graphics.drawable.Drawable
import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import app.akaread.R
import app.akaread.core.database.dao.MangaHistoryStatsRow
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.History
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaChapterHistory
import app.akaread.data.database.models.Track
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.track.TrackManager
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import app.akaread.source.LocalSource
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.SourceManager
import app.akaread.source.icon
import app.akaread.source.nameBasedOnEnabledLanguages
import app.akaread.ui.base.presenter.BaseCoroutinePresenter
import app.akaread.ui.more.stats.StatsHelper
import app.akaread.util.isLocal
import app.akaread.util.mapSeriesType
import app.akaread.util.mapStatus
import app.akaread.util.system.LocaleHelper
import app.akaread.util.system.launchIO
import app.akaread.util.system.roundToTwoDecimal
import app.akaread.util.system.withUIContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

class StatsDetailsPresenter(
    private val db: DatabaseHelper = AppGraph.get().databaseHelper,
    private val prefs: PreferencesHelper = AppGraph.get().preferencesHelper,
    val trackManager: TrackManager = AppGraph.get().trackManager,
    private val sourceManager: SourceManager = AppGraph.get().sourceManager,
) : BaseCoroutinePresenter<StatsDetailsController>() {
    private val context
        get() = view?.view?.context ?: prefs.context
    @Volatile
    var libraryMangas: List<LibraryManga> = emptyList()
        set(value) {
            field = value
            mangasDistinct = field.distinct()
            sources = computeEnabledSources()
            categoriesCache = null
            tracksByMangaId = null
            historyStatsByMangaId = null
            libraryLoaded = true
        }
    @Volatile
    private var mangasDistinct: List<LibraryManga> = emptyList()
    @Volatile
    var sources: List<Source> = emptyList()
        private set
    val extensionManager by fromAppGraph { it.extensionManager }
    val enabledLanguages = prefs.enabledLanguages().get()

    @Volatile
    private var libraryLoaded = false
    private var historyLoaded = false
    @Volatile
    private var categoriesCache: List<Category>? = null
    @Volatile
    private var tracksByMangaId: Map<Long, List<Track>>? = null
    @Volatile
    private var historyStatsByMangaId: Map<Long, MangaHistoryStatsRow>? = null
    private var statisticDataJob: Job? = null

    var selectedStat: Stats? = null
    var selectedSeriesType = mutableSetOf<String>()
    var selectedSource = mutableSetOf<Source>()
    var selectedStatus = mutableSetOf<String>()
    var selectedLanguage = mutableSetOf<String>()
    var selectedCategory = mutableSetOf<Category>()
    var selectedStatsSort: StatsSort? = null

    var startDate: Calendar =
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
            set(Calendar.HOUR_OF_DAY, 0)
            clear(Calendar.MINUTE)
            clear(Calendar.SECOND)
            clear(Calendar.MILLISECOND)
        }
    var endDate: Calendar =
        Calendar.getInstance().apply {
            timeInMillis = startDate.timeInMillis - 1
            add(Calendar.WEEK_OF_YEAR, 1)
        }
    private var daysRange = getDaysRange()
    var history: Map<Calendar, List<MangaChapterHistory>> = emptyMap()
    var historyByDayAndManga = emptyMap<Calendar, Map<Manga, List<History>>>()

    var currentStats: ArrayList<StatsData>? = null
    val seriesTypeStats by lazy {
        arrayOf(
            context.getString(R.string.manga),
            context.getString(R.string.manhwa),
            context.getString(R.string.manhua),
            context.getString(R.string.comic),
            context.getString(R.string.webtoon),
        )
    }
    val statusStats by lazy {
        arrayOf(
            context.getString(R.string.ongoing),
            context.getString(R.string.completed),
            context.getString(R.string.licensed),
            context.getString(R.string.publishing_finished),
            context.getString(R.string.cancelled),
            context.getString(R.string.on_hiatus),
            context.getString(R.string.dropped),
            context.getString(R.string.upcoming),
        )
    }
    val categoriesStats: Array<Category>
        get() {
            val cachedCategories = categoriesCache ?: return emptyArray()
            val hasDefault = libraryMangas.any { it.category == 0 }
            return if (hasDefault) {
                arrayOf(Category.createDefault(context)) + cachedCategories.toTypedArray()
            } else {
                cachedCategories.toTypedArray()
            }
        }
    val languagesStats by lazy {
        prefs
            .enabledLanguages()
            .get()
            .associateWith { lang -> LocaleHelper.getSourceDisplayName(lang, context) }
            .toSortedMap()
    }
    private val pieColorList = StatsHelper.PIE_CHART_COLOR_LIST

    private fun ensureBaseDataLoaded() {
        if (!libraryLoaded) {
            libraryMangas = getLibrary()
        }
        if (categoriesCache == null) {
            categoriesCache = getCategories()
        }
        if (tracksByMangaId == null) {
            tracksByMangaId = db.getTracks().executeAsBlocking().groupBy { it.manga_id }
        }
        if (historyStatsByMangaId == null) {
            historyStatsByMangaId =
                db.roomDb
                    .historyDao()
                    .getFavoriteMangaHistoryStatsBlocking()
                    .associateBy { it.mangaId }
        }
    }

    fun cancelStatisticData() {
        statisticDataJob?.cancel()
        statisticDataJob = null
    }

    /**
     * Get the data of the selected stat
     */
    fun getStatisticData(keepAdapter: Boolean = false) {
        val stat = selectedStat ?: return
        val sort = selectedStatsSort ?: return

        statisticDataJob?.cancel()
        val snapshot =
            StatsQuerySnapshot(
                stat = stat,
                sort = sort,
                selectedSeriesType = selectedSeriesType.toSet(),
                selectedSource = selectedSource.toSet(),
                selectedStatus = selectedStatus.toSet(),
                selectedLanguage = selectedLanguage.toSet(),
                selectedCategory = selectedCategory.toSet(),
                startDateMillis = startDate.timeInMillis,
                endDateMillis = endDate.timeInMillis,
                daysRange = daysRange,
                existingHistory = history,
                historyLoaded = historyLoaded,
            )

        statisticDataJob =
            presenterScope.launchIO {
                ensureBaseDataLoaded()
                var loadedHistory: Map<Calendar, List<MangaChapterHistory>>? = null
                var groupedHistory: Map<Calendar, Map<Manga, List<History>>>? = null
                val computedStats =
                    when (snapshot.stat) {
                        Stats.SERIES_TYPE -> setupSeriesType(snapshot)
                        Stats.STATUS -> setupStatus(snapshot)
                        Stats.SCORE -> setupScores(snapshot)
                        Stats.LANGUAGE -> setupLanguages(snapshot)
                        Stats.LENGTH -> setupLength(snapshot)
                        Stats.TRACKER -> setupTrackers(snapshot)
                        Stats.SOURCE -> setupSources(snapshot)
                        Stats.CATEGORY -> setupCategories(snapshot)
                        Stats.TAG -> setupTags(snapshot)
                        Stats.START_YEAR -> setupStartYear(snapshot)
                        Stats.READ_DURATION -> {
                            val historyForPeriod =
                                if (snapshot.historyLoaded) {
                                    snapshot.existingHistory
                                } else {
                                    getMangaHistoryGroupedByDay(
                                        snapshot.startDateMillis,
                                        snapshot.endDateMillis,
                                        snapshot.daysRange,
                                    )
                                }
                            val grouped = buildHistoryByDayAndManga(historyForPeriod)
                            loadedHistory = historyForPeriod
                            groupedHistory = grouped
                            buildReadDurationStats(grouped, day = null, enabledSources = sources)
                        }
                    }
                withUIContext {
                    ensureActive()
                    if (snapshot.stat == Stats.READ_DURATION && loadedHistory != null && groupedHistory != null) {
                        history = loadedHistory
                        historyLoaded = true
                        historyByDayAndManga = groupedHistory
                    }
                    currentStats = computedStats
                    view?.updateStats(keepAdapter = keepAdapter)
                }
            }
    }

    private fun setupSeriesType(snapshot: StatsQuerySnapshot): ArrayList<StatsData> {
        val stats = ArrayList<StatsData>()
        val libraryFormat = mangasDistinct.filterByChip(snapshot).groupBy { it.seriesType() }

        libraryFormat.forEach { (seriesType, mangaList) ->
            stats.add(
                StatsData(
                    color = pieColorList[stats.size % pieColorList.size],
                    count = mangaList.count(),
                    meanScore = mangaList.getMeanScoreRounded(),
                    chaptersRead = mangaList.sumOf { it.read },
                    totalChapters = mangaList.sumOf { it.totalChapters },
                    label = context.mapSeriesType(seriesType),
                    readDuration = mangaList.getReadDuration(),
                ),
            )
        }
        sortStats(stats, snapshot.sort)
        return stats
    }

    private fun setupStatus(snapshot: StatsQuerySnapshot): ArrayList<StatsData> {
        val stats = ArrayList<StatsData>()
        val libraryFormat = mangasDistinct.filterByChip(snapshot).groupBy { it.status }

        libraryFormat.forEach { (status, mangaList) ->
            stats.add(
                StatsData(
                    color = StatsHelper.STATUS_COLOR_MAP[status],
                    count = mangaList.count(),
                    meanScore = mangaList.getMeanScoreRounded(),
                    chaptersRead = mangaList.sumOf { it.read },
                    totalChapters = mangaList.sumOf { it.totalChapters },
                    label = context.mapStatus(status),
                    readDuration = mangaList.getReadDuration(),
                ),
            )
        }
        sortStats(stats, snapshot.sort)
        return stats
    }

    private fun setupScores(snapshot: StatsQuerySnapshot): ArrayList<StatsData> {
        val stats = ArrayList<StatsData>()
        val libraryFormat = mangasDistinct.filterByChip(snapshot).groupBy { it.getMeanScoreToInt() }
        val scoreMap = StatsHelper.SCORE_COLOR_MAP.plus(null to pieColorList[1])

        scoreMap.forEach { (score, color) ->
            val mangaList = libraryFormat[score]
            stats.add(
                StatsData(
                    color = color,
                    count = mangaList?.count() ?: 0,
                    meanScore = score?.toDouble() ?: 0.0,
                    chaptersRead = mangaList?.sumOf { it.read } ?: 0,
                    totalChapters = mangaList?.sumOf { it.totalChapters } ?: 0,
                    label = score?.toString() ?: context.getString(R.string.not_rated),
                    readDuration = mangaList?.getReadDuration() ?: 0L,
                    id = score?.toLong(),
                ),
            )
        }
        return stats
    }

    private fun setupLanguages(snapshot: StatsQuerySnapshot): ArrayList<StatsData> {
        val stats = ArrayList<StatsData>()
        val libraryFormat = mangasDistinct.filterByChip(snapshot).groupBy { it.getLanguage() }

        libraryFormat.forEach { (language, mangaList) ->
            stats.add(
                StatsData(
                    color = pieColorList[stats.size % 12],
                    count = mangaList.count(),
                    meanScore = mangaList.getMeanScoreRounded(),
                    chaptersRead = mangaList.sumOf { it.read },
                    totalChapters = mangaList.sumOf { it.totalChapters },
                    label = language,
                    readDuration = mangaList.getReadDuration(),
                ),
            )
        }
        sortStats(stats, snapshot.sort)
        return stats
    }

    private fun setupLength(snapshot: StatsQuerySnapshot): ArrayList<StatsData> {
        val stats = ArrayList<StatsData>()
        var mangaFiltered = mangasDistinct.filterByChip(snapshot)
        StatsHelper.STATS_LENGTH.forEach { range ->
            val (min, max) = range.first to range.last.takeIf { it != Int.MAX_VALUE }
            val (match, unmatch) = mangaFiltered.partition { it.totalChapters in range }
            mangaFiltered = unmatch
            stats.add(
                StatsData(
                    color = StatsHelper.SCORE_COLOR_LIST[stats.size],
                    count = match.count(),
                    meanScore = match.getMeanScoreRounded(),
                    chaptersRead = match.sumOf { it.read },
                    totalChapters = match.sumOf { it.totalChapters },
                    label =
                        if (min == max) {
                            min.toString()
                        } else {
                            listOf(min.toString(), max?.toString())
                                .joinToString("-")
                                .replace("-null", "+")
                        },
                    readDuration = match.getReadDuration(),
                    id = range.last.toLong(),
                ),
            )
        }
        return stats
    }

    private fun setupTrackers(snapshot: StatsQuerySnapshot): ArrayList<StatsData> {
        val stats = ArrayList<StatsData>()
        val libraryFormat =
            mangasDistinct
                .filterByChip(snapshot)
                .map { it to getTracks(it).ifEmpty { listOf(null) } }
                .flatMap { it.second.map { track -> it.first to track } }
        val loggedServices = trackManager.services.filter { it.isLogged }

        val serviceWithTrackedManga = libraryFormat.groupBy { it.second?.sync_id }

        serviceWithTrackedManga.forEach { (serviceId, mangaAndTrack) ->
            val service = loggedServices.find { it.id == serviceId }
            val label = context.getString(service?.nameRes() ?: R.string.not_tracked)
            stats.add(
                StatsData(
                    color = service?.getTrackerColor() ?: pieColorList.first(),
                    count = mangaAndTrack.count(),
                    meanScore = mangaAndTrack.map { it.second }.getMeanScoreByTracker()?.roundToTwoDecimal(),
                    chaptersRead = mangaAndTrack.sumOf { it.first.read },
                    totalChapters = mangaAndTrack.sumOf { it.first.totalChapters },
                    label = label,
                    iconRes = service?.getLogo(),
                    iconBGColor = service?.getLogoColor(),
                    readDuration = mangaAndTrack.map { it.first }.getReadDuration(),
                    id = service?.id?.toLong(),
                ),
            )
        }
        sortStats(stats, snapshot.sort)
        return stats
    }

    private fun setupSources(snapshot: StatsQuerySnapshot): ArrayList<StatsData> {
        val stats = ArrayList<StatsData>()
        val libraryFormat = mangasDistinct.filterByChip(snapshot).groupBy { it.source }

        libraryFormat.forEach { (sourceId, mangaList) ->
            val source = sourceManager.getOrStub(sourceId)
            stats.add(
                StatsData(
                    color = pieColorList[1],
                    count = mangaList.count(),
                    meanScore = mangaList.getMeanScoreRounded(),
                    chaptersRead = mangaList.sumOf { it.read },
                    totalChapters = mangaList.sumOf { it.totalChapters },
                    label = source.nameBasedOnEnabledLanguages(enabledLanguages, extensionManager),
                    icon = source.icon(),
                    readDuration = mangaList.getReadDuration(),
                    id = sourceId,
                ),
            )
        }
        sortStats(stats, snapshot.sort)
        return stats
    }

    private fun setupCategories(snapshot: StatsQuerySnapshot): ArrayList<StatsData> {
        val stats = ArrayList<StatsData>()
        val libraryFormat = libraryMangas.filterByChip(snapshot).groupBy { it.category }
        val categories = categoriesCache ?: getCategories().also { categoriesCache = it }

        libraryFormat.forEach { (category, mangaList) ->
            val label = categories.find { it.id == category }?.name ?: context.getString(R.string.default_value)
            stats.add(
                StatsData(
                    color = pieColorList[stats.size % pieColorList.size],
                    count = mangaList.count(),
                    meanScore = mangaList.getMeanScoreRounded(),
                    chaptersRead = mangaList.sumOf { it.read },
                    totalChapters = mangaList.sumOf { it.totalChapters },
                    label = label,
                    readDuration = mangaList.getReadDuration(),
                    id = category.toLong(),
                ),
            )
        }
        sortStats(stats, snapshot.sort)
        return stats
    }

    private fun setupTags(snapshot: StatsQuerySnapshot): ArrayList<StatsData> {
        val stats = ArrayList<StatsData>()
        val mangaFiltered = mangasDistinct.filterByChip(snapshot)
        val libraryFormat = groupMangasByTag(mangaFiltered)

        libraryFormat.forEach { (tag, mangaList) ->
            stats.add(
                StatsData(
                    color = pieColorList[1],
                    count = mangaList.count(),
                    meanScore = mangaList.getMeanScoreRounded(),
                    chaptersRead = mangaList.sumOf { it.read },
                    totalChapters = mangaList.sumOf { it.totalChapters },
                    label = tag,
                    readDuration = mangaList.getReadDuration(),
                ),
            )
        }
        sortStats(stats, snapshot.sort)
        return ArrayList(stats.take(100))
    }

    private fun setupStartYear(snapshot: StatsQuerySnapshot): ArrayList<StatsData> {
        val stats = ArrayList<StatsData>()
        val calendar = Calendar.getInstance()
        val statsMap = getHistoryStatsMap()
        val libraryFormat =
            mangasDistinct.filterByChip(snapshot).groupBy { manga ->
                resolveStartYear(
                    hasRead = manga.hasRead,
                    firstReadAt = manga.id?.let { statsMap[it]?.firstReadAt },
                    calendar = calendar,
                )
            }

        libraryFormat.forEach { (year, mangaList) ->
            stats.add(
                StatsData(
                    color = if (year == null) pieColorList[0] else pieColorList[1],
                    count = mangaList.count(),
                    meanScore = mangaList.getMeanScoreRounded(),
                    chaptersRead = mangaList.sumOf { it.read },
                    totalChapters = mangaList.sumOf { it.totalChapters },
                    label = year?.toString() ?: context.getString(R.string.not_started),
                    readDuration = mangaList.getReadDuration(),
                    id = year?.toLong(),
                ),
            )
        }
        return stats
    }

    fun setupReadDuration(day: Calendar? = null) {
        val grouped = buildHistoryByDayAndManga(history)
        historyByDayAndManga = grouped
        currentStats = buildReadDurationStats(grouped, day, sources)
    }

    private fun buildHistoryByDayAndManga(
        historyMap: Map<Calendar, List<MangaChapterHistory>>,
    ): Map<Calendar, Map<Manga, List<History>>> =
        historyMap.mapValues { h ->
            h.value.groupBy { it.manga }.mapValues { m -> m.value.map { it.history } }
        }

    private fun buildReadDurationStats(
        groupedHistory: Map<Calendar, Map<Manga, List<History>>>,
        day: Calendar?,
        enabledSources: List<Source>,
    ): ArrayList<StatsData> {
        val stats = ArrayList<StatsData>()
        val libraryFormat =
            if (day == null) {
                groupedHistory.values
                    .flatMap { it.entries }
                    .groupBy { it.key }
                    .mapValues { it.value.flatMap { h -> h.value } }
            } else {
                groupedHistory[day]
            }

        libraryFormat?.forEach { (manga, historyEntries) ->
            stats.add(
                StatsData(
                    color = pieColorList[1],
                    count = 1,
                    label = manga.title,
                    subLabel = enabledSources.find { it.id == manga.source }?.toString(),
                    readDuration = historyEntries.sumOf { it.time_read },
                    id = manga.id,
                ),
            )
        }
        stats.sortByDescending { it.readDuration }
        return stats
    }

    /**
     * Filter the stat data according to the chips selected
     */
    private fun List<LibraryManga>.filterByChip(snapshot: StatsQuerySnapshot): List<LibraryManga> =
        this
            .filterByCategory(snapshot, snapshot.stat == Stats.CATEGORY)
            .filterBySeriesType(snapshot, snapshot.stat == Stats.SERIES_TYPE)
            .filterByStatus(snapshot, snapshot.stat == Stats.STATUS)
            .filterByLanguage(
                snapshot,
                snapshot.stat == Stats.LANGUAGE || (snapshot.stat != Stats.SOURCE && snapshot.selectedSource.isNotEmpty()),
            ).filterBySource(
                snapshot,
                snapshot.stat in listOf(Stats.SOURCE, Stats.LANGUAGE) || snapshot.selectedLanguage.isNotEmpty(),
            )

    private fun List<LibraryManga>.filterBySeriesType(
        snapshot: StatsQuerySnapshot,
        noFilter: Boolean = false,
    ): List<LibraryManga> =
        if (noFilter || snapshot.selectedSeriesType.isEmpty()) {
            this
        } else {
            filter { manga ->
                context.mapSeriesType(manga.seriesType()) in snapshot.selectedSeriesType
            }
        }

    private fun List<LibraryManga>.filterByStatus(
        snapshot: StatsQuerySnapshot,
        noFilter: Boolean = false,
    ): List<LibraryManga> =
        if (noFilter || snapshot.selectedStatus.isEmpty()) {
            this
        } else {
            filter { manga ->
                context.mapStatus(manga.status) in snapshot.selectedStatus
            }
        }

    private fun List<LibraryManga>.filterByLanguage(
        snapshot: StatsQuerySnapshot,
        noFilter: Boolean = false,
    ): List<LibraryManga> =
        if (noFilter || snapshot.selectedLanguage.isEmpty()) {
            this
        } else {
            filter { manga ->
                manga.getLanguage() in snapshot.selectedLanguage
            }
        }

    private fun List<LibraryManga>.filterBySource(
        snapshot: StatsQuerySnapshot,
        noFilter: Boolean = false,
    ): List<LibraryManga> =
        if (noFilter || snapshot.selectedSource.isEmpty()) {
            this
        } else {
            val selectedIds = snapshot.selectedSource.mapTo(HashSet(snapshot.selectedSource.size)) { it.id }
            filter { manga -> manga.source in selectedIds }
        }

    private fun List<LibraryManga>.filterByCategory(
        snapshot: StatsQuerySnapshot,
        noFilter: Boolean = false,
    ): List<LibraryManga> =
        if (noFilter || snapshot.selectedCategory.isEmpty()) {
            this
        } else {
            val selectedIds = snapshot.selectedCategory.mapNotNullTo(HashSet(snapshot.selectedCategory.size)) { it.id }
            libraryMangas
                .filter { manga -> manga.category in selectedIds }
                .distinct()
        }

    fun sortCurrentStats() {
        val stats = currentStats ?: return
        sortStats(stats, selectedStatsSort)
    }

    private fun sortStats(
        stats: ArrayList<StatsData>,
        sort: StatsSort?,
    ) {
        when (sort) {
            StatsSort.COUNT_DESC ->
                stats.sortWith(
                    compareByDescending<StatsData> { it.count }
                        .thenByDescending { it.chaptersRead }
                        .thenByDescending { it.meanScore },
                )
            StatsSort.MEAN_SCORE_DESC ->
                stats.sortWith(
                    compareByDescending<StatsData> { it.meanScore }
                        .thenByDescending { it.count }
                        .thenByDescending { it.chaptersRead },
                )
            StatsSort.PROGRESS_DESC ->
                stats.sortWith(
                    compareByDescending<StatsData> { it.chaptersRead }
                        .thenByDescending { it.count }
                        .thenByDescending { it.meanScore },
                )
            else -> {}
        }
    }

    private fun Manga.getTags(): List<String> = genres

    /**
     * Get language name of a manga
     */
    private fun LibraryManga.getLanguage(): String {
        val code =
            if (isLocal()) {
                LocalSource.getMangaLang(this, context)
            } else {
                sourceManager.get(source)?.lang
            } ?: return context.getString(R.string.unknown)
        return LocaleHelper.getDisplayName(code)
    }

    /**
     * Get mean score rounded to two decimal of a list of manga
     */
    private fun List<LibraryManga>.getMeanScoreRounded(): Double? {
        val mangaTracks = this.map { it to getTracks(it) }
        val scoresList =
            mangaTracks
                .filter { it.second.isNotEmpty() }
                .mapNotNull { it.second.getMeanScoreByTracker() }
        return if (scoresList.isEmpty()) null else scoresList.average().roundToTwoDecimal()
    }

    /**
     * Get mean score rounded to int of a single manga
     */
    private fun LibraryManga.getMeanScoreToInt(): Int? {
        val mangaTracks = getTracks(this)
        val scoresList =
            mangaTracks
                .filter { it.score > 0 }
                .mapNotNull { it.get10PointScore() }
        return if (scoresList.isEmpty()) null else scoresList.average().roundToInt().coerceIn(1..10)
    }

    /**
     * Get mean score of a tracker
     */
    private fun List<Track?>.getMeanScoreByTracker(): Double? {
        val scoresList =
            this
                .filter { (it?.score ?: 0f) > 0 }
                .mapNotNull { it?.get10PointScore() }
        return if (scoresList.isEmpty()) null else scoresList.average()
    }

    /**
     * Convert the score to a 10 point score
     */
    private fun Track.get10PointScore(): Float? {
        val service = trackManager.getService(this.sync_id)
        return service?.get10PointScore(this.score)
    }

    private fun getTracksByMangaId(): Map<Long, List<Track>> =
        tracksByMangaId ?: db.getTracks().executeAsBlocking().groupBy { it.manga_id }.also { tracksByMangaId = it }

    private fun getHistoryStatsMap(): Map<Long, MangaHistoryStatsRow> =
        historyStatsByMangaId ?: db.roomDb
            .historyDao()
            .getFavoriteMangaHistoryStatsBlocking()
            .associateBy { it.mangaId }
            .also { historyStatsByMangaId = it }

    fun getStatsArray(): Array<String> = Stats.entries.map { context.getString(it.resourceId) }.toTypedArray()

    private fun computeEnabledSources(): List<Source> =
        mangasDistinct
            .mapNotNull { sourceManager.get(it.source) }
            .distinct()
            .sortedBy { it.name }

    fun getSortDataArray(): Array<String> =
        StatsSort.entries
            .sorted()
            .map { context.getString(it.resourceId) }
            .toTypedArray()

    fun getTracks(manga: Manga): List<Track> = manga.id?.let { getTracksByMangaId()[it] }.orEmpty()

    fun getLibrary(): List<LibraryManga> = db.getLibraryMangas().executeAsBlocking()

    private fun getCategories(): List<Category> = db.getCategories().executeAsBlocking()

    private fun List<LibraryManga>.getReadDuration(): Long {
        val statsMap = getHistoryStatsMap()
        return sumOf { manga -> manga.id?.let { statsMap[it]?.totalReadDuration } ?: 0L }
    }

    /**
     * Get the manga and history grouped by day during the selected period
     */
    fun getMangaHistoryGroupedByDay(): Map<Calendar, List<MangaChapterHistory>> =
        getMangaHistoryGroupedByDay(startDate.timeInMillis, endDate.timeInMillis, daysRange)

    private fun getMangaHistoryGroupedByDay(
        startMillis: Long,
        endMillis: Long,
        range: Long,
    ): Map<Calendar, List<MangaChapterHistory>> {
        val history = db.getHistoryPerPeriod(startMillis, endMillis).executeAsBlocking()
        val calendar =
            Calendar.getInstance().apply {
                timeInMillis = startMillis
            }

        return (0 until range).associate { _ ->
            Calendar.getInstance().apply { timeInMillis = calendar.timeInMillis } to
                history
                    .filter {
                        val calH = Calendar.getInstance().apply { timeInMillis = it.history.last_read }
                        calH.get(Calendar.DAY_OF_YEAR) == calendar.get(Calendar.DAY_OF_YEAR) &&
                            calH.get(Calendar.YEAR) == calendar.get(Calendar.YEAR)
                    }.also { calendar.add(Calendar.DAY_OF_WEEK, 1) }
        }
    }

    fun getCalendarShortDay(calendar: Calendar): String =
        if (history.size > 14) {
            ""
        } else {
            calendar.getDisplayName(
                Calendar.DAY_OF_WEEK,
                Calendar.SHORT,
                Locale.getDefault(),
            )
        } ?: context.getString(R.string.unknown)

    fun changeReadDurationPeriod(toAdd: Int) {
        startDate.add(Calendar.DAY_OF_YEAR, toAdd * daysRange.toInt())
        endDate.add(Calendar.DAY_OF_YEAR, toAdd * daysRange.toInt())
        historyLoaded = false
    }

    private fun getDaysRange(): Long {
        val start =
            LocalDate.of(
                startDate.get(Calendar.YEAR),
                startDate.get(Calendar.MONTH) + 1,
                startDate.get(Calendar.DAY_OF_MONTH),
            )
        val end =
            LocalDate.of(
                endDate.get(Calendar.YEAR),
                endDate.get(Calendar.MONTH) + 1,
                endDate.get(Calendar.DAY_OF_MONTH),
            )
        return ChronoUnit.DAYS.between(start, end) + 1
    }

    /**
     * Update the start date and end date according to time selected
     */
    fun updateReadDurationPeriod(
        startMillis: Long,
        endMillis: Long,
    ) {
        startDate =
            Calendar.getInstance().apply {
                timeInMillis = startMillis
                set(Calendar.HOUR_OF_DAY, 0)
                clear(Calendar.MINUTE)
                clear(Calendar.SECOND)
                clear(Calendar.MILLISECOND)
            }
        endDate =
            Calendar.getInstance().apply {
                timeInMillis = endMillis
                set(Calendar.HOUR_OF_DAY, 0)
                clear(Calendar.MINUTE)
                clear(Calendar.SECOND)
                clear(Calendar.MILLISECOND)
                add(Calendar.DAY_OF_YEAR, 1)
                timeInMillis -= 1
            }
        daysRange = getDaysRange()
        historyLoaded = false
    }

    fun updateMangaHistory() {
        history = getMangaHistoryGroupedByDay()
        historyLoaded = true
    }

    fun convertCalendarToLongString(calendar: Calendar): String {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val showYear = calendar.get(Calendar.YEAR) != currentYear
        val flagYear = if (showYear) DateUtils.FORMAT_ABBREV_MONTH else 0
        val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or flagYear
        return DateUtils.formatDateTime(context, calendar.timeInMillis, flags)
    }

    fun convertCalendarToString(
        calendar: Calendar,
        showYear: Boolean,
    ): String {
        val flagYear = if (showYear) DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_YEAR else 0
        val flags = DateUtils.FORMAT_SHOW_DATE or flagYear
        return DateUtils.formatDateTime(context, calendar.timeInMillis, flags)
    }

    fun getPeriodString(): String {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val showYear = listOf(startDate, endDate).any { it.get(Calendar.YEAR) != currentYear }
        val startDateString = convertCalendarToString(startDate, showYear)
        val endDateString = convertCalendarToString(endDate, showYear)
        return "$startDateString - $endDateString"
    }

    enum class Stats(
        val resourceId: Int,
    ) {
        SERIES_TYPE(R.string.series_type),
        STATUS(R.string.status),
        READ_DURATION(R.string.read_duration),
        SCORE(R.string.score),
        LENGTH(R.string.length),
        LANGUAGE(R.string.language),
        SOURCE(R.string.source),
        TRACKER(R.string.tracker),
        CATEGORY(R.string.category),
        TAG(R.string.tag),
        START_YEAR(R.string.start_year),
    }

    enum class StatsSort(
        val resourceId: Int,
    ) {
        COUNT_DESC(R.string.most_entries),
        PROGRESS_DESC(R.string.chapters_read),
        MEAN_SCORE_DESC(R.string.mean_tracking_score),
    }

    class StatsData(
        var color: Int? = null,
        val count: Int = 0,
        val meanScore: Double? = null,
        val chaptersRead: Int = 0,
        val totalChapters: Int = 0,
        var label: String? = null,
        @DrawableRes
        var iconRes: Int? = null,
        var iconBGColor: Int? = null,
        var icon: Drawable? = null,
        var subLabel: String? = null,
        var readDuration: Long = 0,
        var id: Long? = null,
    )

    private data class StatsQuerySnapshot(
        val stat: Stats,
        val sort: StatsSort,
        val selectedSeriesType: Set<String>,
        val selectedSource: Set<Source>,
        val selectedStatus: Set<String>,
        val selectedLanguage: Set<String>,
        val selectedCategory: Set<Category>,
        val startDateMillis: Long,
        val endDateMillis: Long,
        val daysRange: Long,
        val existingHistory: Map<Calendar, List<MangaChapterHistory>>,
        val historyLoaded: Boolean,
    )
}

internal fun groupMangasByTag(mangas: List<LibraryManga>): List<Pair<String, List<LibraryManga>>> {
    if (mangas.isEmpty()) return emptyList()
    val buckets = LinkedHashMap<String, Pair<String, ArrayList<LibraryManga>>>()
    for (manga in mangas) {
        for (tag in manga.genres) {
            val key = tag.uppercase()
            val entry = buckets.getOrPut(key) { tag to ArrayList() }
            if (entry.second.lastOrNull() !== manga) {
                entry.second.add(manga)
            }
        }
    }
    return buckets.values.map { it.first to it.second }
}

internal fun resolveStartYear(
    hasRead: Boolean,
    firstReadAt: Long?,
    calendar: Calendar = Calendar.getInstance(),
): Int? {
    if (!hasRead || firstReadAt == null || firstReadAt <= 0L) return null
    calendar.timeInMillis = firstReadAt
    return calendar.get(Calendar.YEAR)
}
