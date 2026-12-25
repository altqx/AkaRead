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
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class StatsDetailsPresenter(
    private val db: DatabaseHelper = AppGraph.get().databaseHelper,
    private val prefs: PreferencesHelper = AppGraph.get().preferencesHelper,
    val trackManager: TrackManager = AppGraph.get().trackManager,
    private val sourceManager: SourceManager = AppGraph.get().sourceManager,
) : BaseCoroutinePresenter<StatsDetailsController>() {
    private val context
        get() = view?.view?.context ?: prefs.context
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
    private var mangasDistinct: List<LibraryManga> = emptyList()
    var sources: List<Source> = emptyList()
        private set
    val extensionManager by fromAppGraph { it.extensionManager }
    val enabledLanguages = prefs.enabledLanguages().get()

    private var libraryLoaded = false
    private var historyLoaded = false
    private var categoriesCache: List<Category>? = null
    private var tracksByMangaId: Map<Long, List<Track>>? = null
    private var historyStatsByMangaId: Map<Long, MangaHistoryStatsRow>? = null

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

    /**
     * Get the data of the selected stat
     */
    fun getStatisticData(keepAdapter: Boolean = false) {
        if (selectedStat == null || selectedStatsSort == null) {
            return
        }

        presenterScope.launchIO {
            ensureBaseDataLoaded()
            if (selectedStat == Stats.READ_DURATION && !historyLoaded) {
                history = getMangaHistoryGroupedByDay()
                historyLoaded = true
            }
            when (selectedStat) {
                Stats.SERIES_TYPE -> setupSeriesType()
                Stats.STATUS -> setupStatus()
                Stats.SCORE -> setupScores()
                Stats.LANGUAGE -> setupLanguages()
                Stats.LENGTH -> setupLength()
                Stats.TRACKER -> setupTrackers()
                Stats.SOURCE -> setupSources()
                Stats.CATEGORY -> setupCategories()
                Stats.TAG -> setupTags()
                Stats.START_YEAR -> setupStartYear()
                Stats.READ_DURATION -> setupReadDuration()
                else -> {}
            }
            withUIContext { view?.updateStats(keepAdapter = keepAdapter) }
        }
    }

    private fun setupSeriesType() {
        currentStats = ArrayList()
        val libraryFormat = mangasDistinct.filterByChip().groupBy { it.seriesType() }

        libraryFormat.forEach { (seriesType, mangaList) ->
            currentStats?.add(
                StatsData(
                    color = pieColorList[currentStats?.size!!],
                    count = mangaList.count(),
                    meanScore = mangaList.getMeanScoreRounded(),
                    chaptersRead = mangaList.sumOf { it.read },
                    totalChapters = mangaList.sumOf { it.totalChapters },
                    label = context.mapSeriesType(seriesType),
                    readDuration = mangaList.getReadDuration(),
                ),
            )
        }
        sortCurrentStats()
    }

    private fun setupStatus() {
        currentStats = ArrayList()
        val libraryFormat = mangasDistinct.filterByChip().groupBy { it.status }

        libraryFormat.forEach { (status, mangaList) ->
            currentStats?.add(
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
        sortCurrentStats()
    }

    private fun setupScores() {
        currentStats = ArrayList()
        val libraryFormat = mangasDistinct.filterByChip().groupBy { it.getMeanScoreToInt() }
        val scoreMap = StatsHelper.SCORE_COLOR_MAP.plus(null to pieColorList[1])

        scoreMap.forEach { (score, color) ->
            val mangaList = libraryFormat[score]
            currentStats?.add(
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
    }

    private fun setupLanguages() {
        currentStats = ArrayList()
        val libraryFormat = mangasDistinct.filterByChip().groupBy { it.getLanguage() }

        libraryFormat.forEach { (language, mangaList) ->
            currentStats?.add(
                StatsData(
                    color = pieColorList[currentStats?.size!! % 12],
                    count = mangaList.count(),
                    meanScore = mangaList.getMeanScoreRounded(),
                    chaptersRead = mangaList.sumOf { it.read },
                    totalChapters = mangaList.sumOf { it.totalChapters },
                    label = language,
                    readDuration = mangaList.getReadDuration(),
                ),
            )
        }
        sortCurrentStats()
    }

    private fun setupLength() {
        currentStats = ArrayList()
        var mangaFiltered = mangasDistinct.filterByChip()
        StatsHelper.STATS_LENGTH.forEach { range ->
            val (min, max) = range.first to range.last.takeIf { it != Int.MAX_VALUE }
            val (match, unmatch) = mangaFiltered.partition { it.totalChapters in range }
            mangaFiltered = unmatch
            currentStats?.add(
                StatsData(
                    color = StatsHelper.SCORE_COLOR_LIST[currentStats?.size!!],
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
    }

    private fun setupTrackers() {
        currentStats = ArrayList()
        val libraryFormat =
            mangasDistinct
                .filterByChip()
                .map { it to getTracks(it).ifEmpty { listOf(null) } }
                .flatMap { it.second.map { track -> it.first to track } }
        val loggedServices = trackManager.services.filter { it.isLogged }

        val serviceWithTrackedManga = libraryFormat.groupBy { it.second?.sync_id }

        serviceWithTrackedManga.forEach { (serviceId, mangaAndTrack) ->
            val service = loggedServices.find { it.id == serviceId }
            val label = context.getString(service?.nameRes() ?: R.string.not_tracked)
            currentStats?.add(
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
        sortCurrentStats()
    }

    private fun setupSources() {
        currentStats = ArrayList()
        val libraryFormat = mangasDistinct.filterByChip().groupBy { it.source }

        libraryFormat.forEach { (sourceId, mangaList) ->
            val source = sourceManager.getOrStub(sourceId)
            currentStats?.add(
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
        sortCurrentStats()
    }

    private fun setupCategories() {
        currentStats = ArrayList()
        val libraryFormat = libraryMangas.filterByChip().groupBy { it.category }
        val categories = categoriesCache ?: getCategories().also { categoriesCache = it }

        libraryFormat.forEach { (category, mangaList) ->
            val label = categories.find { it.id == category }?.name ?: context.getString(R.string.default_value)
            currentStats?.add(
                StatsData(
                    color = pieColorList[currentStats?.size!! % pieColorList.size],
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
        sortCurrentStats()
    }

    private fun setupTags() {
        currentStats = ArrayList()
        val mangaFiltered = mangasDistinct.filterByChip()
        val libraryFormat = groupMangasByTag(mangaFiltered)

        libraryFormat.forEach { (tag, mangaList) ->
            currentStats?.add(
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
        sortCurrentStats()
        currentStats = currentStats?.take(100)?.let { ArrayList(it) }
    }

    private fun setupStartYear() {
        currentStats = ArrayList()
        val calendar = Calendar.getInstance()
        val statsMap = getHistoryStatsMap()
        val libraryFormat =
            mangasDistinct.filterByChip().groupBy { manga ->
                resolveStartYear(
                    hasRead = manga.hasRead,
                    firstReadAt = manga.id?.let { statsMap[it]?.firstReadAt },
                    calendar = calendar,
                )
            }

        libraryFormat.forEach { (year, mangaList) ->
            currentStats?.add(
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
    }

    fun setupReadDuration(day: Calendar? = null) {
        currentStats = ArrayList()

        historyByDayAndManga =
            history.mapValues { h ->
                h.value.groupBy { it.manga }.mapValues { m -> m.value.map { it.history } }
            }
        val libraryFormat =
            if (day == null) {
                historyByDayAndManga.values
                    .flatMap { it.entries }
                    .groupBy { it.key }
                    .mapValues { it.value.flatMap { h -> h.value } }
            } else {
                historyByDayAndManga[day]
            }

        libraryFormat?.forEach { (manga, history) ->
            currentStats?.add(
                StatsData(
                    color = pieColorList[1],
                    count = 1,
                    label = manga.title,
                    subLabel = sources.find { it.id == manga.source }?.toString(),
                    readDuration = history.sumOf { it.time_read },
                    id = manga.id,
                ),
            )
        }
        currentStats?.sortByDescending { it.readDuration }
    }

    /**
     * Filter the stat data according to the chips selected
     */
    private fun List<LibraryManga>.filterByChip(): List<LibraryManga> =
        this
            .filterByCategory(selectedStat == Stats.CATEGORY)
            .filterBySeriesType(selectedStat == Stats.SERIES_TYPE)
            .filterByStatus(selectedStat == Stats.STATUS)
            .filterByLanguage(selectedStat == Stats.LANGUAGE || (selectedStat != Stats.SOURCE && selectedSource.isNotEmpty()))
            .filterBySource(selectedStat in listOf(Stats.SOURCE, Stats.LANGUAGE) || selectedLanguage.isNotEmpty())

    private fun List<LibraryManga>.filterBySeriesType(noFilter: Boolean = false): List<LibraryManga> =
        if (noFilter || selectedSeriesType.isEmpty()) {
            this
        } else {
            filter { manga ->
                context.mapSeriesType(manga.seriesType()) in selectedSeriesType
            }
        }

    private fun List<LibraryManga>.filterByStatus(noFilter: Boolean = false): List<LibraryManga> =
        if (noFilter || selectedStatus.isEmpty()) {
            this
        } else {
            filter { manga ->
                context.mapStatus(manga.status) in selectedStatus
            }
        }

    private fun List<LibraryManga>.filterByLanguage(noFilter: Boolean = false): List<LibraryManga> =
        if (noFilter || selectedLanguage.isEmpty()) {
            this
        } else {
            filter { manga ->
                manga.getLanguage() in selectedLanguage
            }
        }

    private fun List<LibraryManga>.filterBySource(noFilter: Boolean = false): List<LibraryManga> =
        if (noFilter || selectedSource.isEmpty()) {
            this
        } else {
            val selectedIds = selectedSource.mapTo(HashSet(selectedSource.size)) { it.id }
            filter { manga -> manga.source in selectedIds }
        }

    private fun List<LibraryManga>.filterByCategory(noFilter: Boolean = false): List<LibraryManga> =
        if (noFilter || selectedCategory.isEmpty()) {
            this
        } else {
            val selectedIds = selectedCategory.mapNotNullTo(HashSet(selectedCategory.size)) { it.id }
            libraryMangas
                .filter { manga -> manga.category in selectedIds }
                .distinct()
        }

    fun sortCurrentStats() {
        when (selectedStatsSort) {
            StatsSort.COUNT_DESC ->
                currentStats?.sortWith(
                    compareByDescending<StatsData> { it.count }
                        .thenByDescending { it.chaptersRead }
                        .thenByDescending { it.meanScore },
                )
            StatsSort.MEAN_SCORE_DESC ->
                currentStats?.sortWith(
                    compareByDescending<StatsData> { it.meanScore }
                        .thenByDescending { it.count }
                        .thenByDescending { it.chaptersRead },
                )
            StatsSort.PROGRESS_DESC ->
                currentStats?.sortWith(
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
    fun getMangaHistoryGroupedByDay(): Map<Calendar, List<MangaChapterHistory>> {
        val history = db.getHistoryPerPeriod(startDate.timeInMillis, endDate.timeInMillis).executeAsBlocking()
        val calendar =
            Calendar.getInstance().apply {
                timeInMillis = startDate.timeInMillis
            }

        return (0 until daysRange).associate { _ ->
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
    }

    private fun getDaysRange(): Long = TimeUnit.MILLISECONDS.toDays(endDate.timeInMillis - startDate.timeInMillis) + 1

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
