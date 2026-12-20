package app.akaread.ui.more.stats.details

import android.content.Context
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.annotation.PluralsRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.core.util.Pair
import com.google.android.material.datepicker.MaterialDatePicker
import app.akaread.R
import app.akaread.data.database.models.Category
import app.akaread.presentation.browse.rememberShellScrollConnection
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.nameBasedOnEnabledLanguages
import app.akaread.ui.base.SmallToolbarInterface
import app.akaread.ui.base.controller.BaseCoroutineController
import app.akaread.ui.library.FilteredLibraryController
import app.akaread.ui.library.filter.FilterBottomSheet
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.more.stats.StatsHelper
import app.akaread.ui.more.stats.StatsHelper.getReadDuration
import app.akaread.ui.base.controller.compose.ComposeViewBinding
import app.akaread.ui.more.stats.compose.StatsBarUi
import app.akaread.ui.more.stats.compose.StatsDateRowUi
import app.akaread.ui.more.stats.compose.StatsDetailsItemUi
import app.akaread.ui.more.stats.compose.StatsDetailsScreen
import app.akaread.ui.more.stats.compose.StatsDetailsUiState
import app.akaread.ui.more.stats.compose.StatsFilterChipUi
import app.akaread.ui.more.stats.compose.StatsFilterKind
import app.akaread.ui.base.controller.compose.createComposeViewBinding
import app.akaread.ui.base.controller.compose.setOwnersFrom
import app.akaread.ui.more.stats.details.StatsDetailsPresenter.Stats
import app.akaread.ui.more.stats.details.StatsDetailsPresenter.StatsData
import app.akaread.ui.more.stats.details.StatsDetailsPresenter.StatsSort
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.launchIO
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.system.roundToTwoDecimal
import app.akaread.util.system.toLocalCalendar
import app.akaread.util.system.toUtcCalendar
import app.akaread.util.system.withIOContext
import app.akaread.util.view.setOnQueryTextChangeListener
import app.akaread.util.view.withFadeTransaction
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

class StatsDetailsController :
    BaseCoroutineController<ComposeViewBinding, StatsDetailsPresenter>(),
    SmallToolbarInterface {
    override val presenter = StatsDetailsPresenter()
    private var query = ""
    lateinit var searchView: SearchView
    lateinit var searchItem: MenuItem

    private val defaultStat = Stats.SERIES_TYPE
    private val defaultSort = StatsSort.COUNT_DESC

    private var highlightedDay: Calendar? = null
    private var jobReadDuration: Job? = null
    private var scrollResetToken = 0

    private var uiState by mutableStateOf<StatsDetailsUiState?>(null)

    override fun getTitle() = resources?.getString(R.string.statistics_details)

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        setHasOptionsMenu(true)

        if (presenter.selectedStat == null) {
            resetFilters(init = true)
        }
        resetAndSetup()

        binding.composeView.setContent {
            val shellState = mainShellState
            val contentPadding =
                rememberShellContentPadding(
                    shellState = shellState,
                    includeTop = true,
                    includeBottom = true,
                )
            AppComposeTheme {
                val scrollConnection =
                    rememberShellScrollConnection(
                        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
                        setAppBarProgress = ::recordAppBarScrollProgress,
                        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
                        setBottomBarProgress = ::recordBottomBarHiddenProgress,
                        appBarRangePxProvider = { shellState?.actualAppBarHeightPx?.toFloat() ?: 0f },
                    )
                StatsDetailsScreen(
                    state = uiState ?: StatsDetailsUiState(isLoading = true),
                    modifier = Modifier.nestedScroll(scrollConnection),
                    contentPadding = contentPadding,
                    onChipClick = ::onChipClick,
                    onChipClear = ::onChipClear,
                    onClearFiltersClick = ::onClearFiltersClick,
                    onSortClick = ::showSortDialog,
                    onItemClick = ::onItemClicked,
                    onChartBarClick = ::onReadDurationBarClicked,
                    onPreviousPeriodClick = { changePeriod(-1, presenter.startDate) },
                    onNextPeriodClick = { changePeriod(1, presenter.endDate) },
                    onDateTextClick = ::showReadDurationDatePicker,
                )
            }
        }
    }

    fun updateLibrary() {
        presenter.libraryMangas = presenter.getLibrary()
    }

    fun updateStats(keepAdapter: Boolean = false) {
        val currentStats = presenter.currentStats
        val hasNoData = currentStats.isNullOrEmpty() || currentStats.all { it.count == 0 }
        if (hasNoData) {
            presenter.currentStats?.removeAll { it.count == 0 }
            highlightedDay = null
        }
        uiState = buildUiState(isLoading = false, hasNoData = hasNoData)
    }

    private fun rebuildUiState(isLoading: Boolean) {
        val currentStats = presenter.currentStats
        val hasNoData = currentStats.isNullOrEmpty() || currentStats.all { it.count == 0 }
        uiState = buildUiState(isLoading = isLoading, hasNoData = hasNoData)
    }

    private fun resetAndSetup(keepAdapter: Boolean = false) {
        if (keepAdapter) {
            scrollResetToken++
        }
        rebuildUiState(isLoading = true)
        presenter.getStatisticData(keepAdapter)
    }

    private fun buildUiState(
        isLoading: Boolean,
        hasNoData: Boolean,
    ): StatsDetailsUiState {
        val context = activity ?: binding.composeView.context
        val stat = presenter.selectedStat ?: defaultStat
        val sort = presenter.selectedStatsSort ?: defaultSort

        val mainItems = presenter.currentStats?.filterEmptyFor(stat) ?: emptyList()
        val displayed =
            if (query.isEmpty()) {
                mainItems
            } else {
                mainItems.filter { it.label?.contains(query, ignoreCase = true) == true }
            }

        val sumCount = displayed.sumOf { it.count.toDouble() }.coerceAtLeast(1.0)
        val sumChaptersRead = displayed.sumOf { it.chaptersRead.toDouble() }
        val items =
            displayed.mapIndexed { index, item ->
                buildItemUi(item, stat, index + 1, sumCount, sumChaptersRead, context)
            }

        val (chartBars, chartBarsClickable) = buildChartBars(stat, sort)
        val dateRow =
            if (stat == Stats.READ_DURATION) {
                StatsDateRowUi(
                    dateText =
                        highlightedDay?.let { presenter.convertCalendarToLongString(it) }
                            ?: presenter.getPeriodString(),
                    totalDurationText = displayed.sumOf { it.readDuration }.getReadDuration().toString(),
                )
            } else {
                null
            }

        return StatsDetailsUiState(
            isLoading = isLoading,
            hasNoData = hasNoData,
            chips = buildChips(context, stat),
            showClearFilters = hasActiveFilters(),
            showSort = stat !in listOf(Stats.SCORE, Stats.LENGTH, Stats.START_YEAR, Stats.READ_DURATION),
            sortText = context.getString(sort.resourceId),
            chartBars = chartBars,
            chartBarsClickable = chartBarsClickable,
            dateRow = dateRow,
            items = items,
            scrollResetToken = scrollResetToken,
        )
    }

    private fun Iterable<StatsData>.filterEmptyFor(stat: Stats): List<StatsData> =
        filter {
            when (stat) {
                Stats.SCORE, Stats.LENGTH -> it.count > 0
                else -> true
            }
        }

    private fun buildItemUi(
        item: StatsData,
        stat: Stats,
        rank: Int,
        sumCount: Double,
        sumChaptersRead: Double,
        context: Context,
    ): StatsDetailsItemUi {
        val noneText = context.getString(R.string.none)
        val displayLabel =
            when (stat) {
                Stats.SCORE -> {
                    (item.label?.uppercase() ?: "") + if (item.label?.toIntOrNull() != null) "★" else ""
                }
                Stats.LENGTH -> {
                    val label =
                        item.label?.let {
                            val max = item.id?.toInt() ?: 0
                            context.resources.getQuantityString(R.plurals.chapters_plural, max, it)
                        } ?: ""
                    label.uppercase()
                }
                else -> item.label?.uppercase() ?: ""
            }

        val scoreText = item.meanScore?.roundToTwoDecimal()?.toString() ?: ""
        val (showMeanScore, meanScoreText, showStar) =
            when (stat) {
                Stats.SCORE -> Triple(false, "", false)
                Stats.READ_DURATION -> Triple(true, item.readDuration.getReadDuration(noneText).toString(), false)
                else -> Triple(scoreText.isNotBlank(), scoreText, true)
            }

        val countPercentage = (item.count / sumCount * 100).roundToTwoDecimal()
        val progressText =
            if (item.totalChapters != 0) {
                "${item.chaptersRead} / ${item.totalChapters}"
            } else {
                item.chaptersRead.toString()
            }
        val progressPercentage =
            if (item.chaptersRead == 0) {
                "(0%)"
            } else {
                val percentage = (item.chaptersRead / sumChaptersRead * 100).roundToTwoDecimal()
                "($percentage%)"
            }

        return StatsDetailsItemUi(
            id = item.id,
            label = displayLabel,
            clickLabel = item.label,
            subLabel = if (stat == Stats.READ_DURATION) item.subLabel else null,
            colorArgb = item.color,
            rankText =
                when (stat) {
                    Stats.TAG, Stats.SOURCE, Stats.READ_DURATION -> String.format("%02d.", rank)
                    else -> null
                },
            iconRes =
                when (stat) {
                    Stats.SCORE, Stats.TAG, Stats.SOURCE, Stats.READ_DURATION -> null
                    else -> item.iconRes
                },
            iconBgColorArgb = if (stat == Stats.SOURCE) null else item.iconBGColor,
            iconDrawable = if (stat == Stats.SOURCE) item.icon else null,
            showMeanScore = showMeanScore,
            meanScoreText = meanScoreText,
            showStar = showStar,
            showData = stat != Stats.READ_DURATION,
            countText = item.count.toString(),
            countPercentageText = "($countPercentage%)",
            progressText = progressText,
            progressPercentageText = progressPercentage,
            readDurationText = item.readDuration.getReadDuration(noneText).toString(),
        )
    }

    private fun buildChips(
        context: Context,
        stat: Stats,
    ): List<StatsFilterChipUi> {
        val chips = mutableListOf<StatsFilterChipUi>()

        chips +=
            StatsFilterChipUi(
                kind = StatsFilterKind.STAT,
                label = context.getString((presenter.selectedStat ?: defaultStat).resourceId),
                active = (presenter.selectedStat ?: defaultStat) != defaultStat,
                iconRes = R.drawable.ic_query_stats_24dp,
            )

        if (stat != Stats.CATEGORY && stat != Stats.READ_DURATION && presenter.categoriesStats.size > 1) {
            chips +=
                StatsFilterChipUi(
                    kind = StatsFilterKind.CATEGORY,
                    label = chipLabel(presenter.selectedCategory, R.string.category, R.plurals.category_plural, context),
                    active = presenter.selectedCategory.isNotEmpty(),
                    iconRes = R.drawable.ic_label_outline_24dp,
                )
        }
        if (stat !in listOf(Stats.LANGUAGE, Stats.SOURCE, Stats.READ_DURATION) && presenter.selectedLanguage.isEmpty()) {
            chips +=
                StatsFilterChipUi(
                    kind = StatsFilterKind.SOURCE,
                    label = chipLabel(presenter.selectedSource, R.string.source, R.plurals._sources, context),
                    active = presenter.selectedSource.isNotEmpty(),
                )
        }
        if (stat !in listOf(Stats.STATUS, Stats.READ_DURATION)) {
            chips +=
                StatsFilterChipUi(
                    kind = StatsFilterKind.STATUS,
                    label = chipLabel(presenter.selectedStatus, R.string.status, R.plurals._statuses, context),
                    active = presenter.selectedStatus.isNotEmpty(),
                    iconRes = R.drawable.ic_progress_clock_24dp,
                )
        }
        if (stat !in listOf(Stats.SERIES_TYPE, Stats.READ_DURATION)) {
            chips +=
                StatsFilterChipUi(
                    kind = StatsFilterKind.SERIES_TYPE,
                    label = chipLabel(presenter.selectedSeriesType, R.string.series_type, R.plurals._series_types, context),
                    active = presenter.selectedSeriesType.isNotEmpty(),
                    iconRes = R.drawable.ic_style_24dp,
                )
        }
        if (stat !in listOf(Stats.LANGUAGE, Stats.READ_DURATION) &&
            (stat == Stats.SOURCE || presenter.selectedSource.isEmpty())
        ) {
            chips +=
                StatsFilterChipUi(
                    kind = StatsFilterKind.LANGUAGE,
                    label = chipLabel(presenter.selectedLanguage, R.string.language, R.plurals._languages, context),
                    active = presenter.selectedLanguage.isNotEmpty(),
                    iconRes = R.drawable.ic_translate_24dp,
                )
        }
        return chips
    }

    private fun <T> chipLabel(
        selectedValues: Set<T>,
        resourceId: Int,
        @PluralsRes resourceIdPlural: Int,
        context: Context,
    ): String =
        when (selectedValues.size) {
            0 -> context.getString(resourceId)
            1 -> {
                when (val firstValue = selectedValues.first()) {
                    is Category -> firstValue.name
                    is Source ->
                        firstValue.nameBasedOnEnabledLanguages(
                            presenter.enabledLanguages,
                            presenter.extensionManager,
                        )
                    else -> firstValue.toString()
                }
            }
            else -> context.resources.getQuantityString(resourceIdPlural, selectedValues.size, selectedValues.size)
        }

    private fun buildChartBars(
        stat: Stats,
        sort: StatsSort,
    ): kotlin.Pair<List<StatsBarUi>?, Boolean> =
        when (stat) {
            Stats.SERIES_TYPE, Stats.STATUS, Stats.LANGUAGE, Stats.TRACKER, Stats.CATEGORY -> {
                if (sort == StatsSort.MEAN_SCORE_DESC) {
                    null to false
                } else {
                    val items = presenter.currentStats?.filterEmptyFor(stat) ?: emptyList()
                    val values = items.map { if (sort == StatsSort.COUNT_DESC) it.count.toFloat() else it.chaptersRead.toFloat() }
                    if (values.isEmpty() || values.all { it == 0f }) {
                        null to false
                    } else {
                        items.mapIndexed { index, item ->
                            val value = values[index]
                            StatsBarUi(
                                label = item.label ?: "",
                                value = value,
                                valueText = value.toInt().toString(),
                                colorArgb = item.color,
                            )
                        } to false
                    }
                }
            }
            Stats.SCORE -> {
                val items = presenter.currentStats ?: emptyList()
                val bars =
                    StatsHelper.SCORE_COLOR_MAP.entries.sortedBy { it.key }.map { (score, color) ->
                        val amount = items.find { it.label == score.toString() }?.count ?: 0
                        StatsBarUi(
                            label = score.toString(),
                            value = amount.toFloat(),
                            valueText = amount.toString(),
                            colorArgb = color,
                        )
                    }
                if (bars.all { it.value == 0f }) null to false else bars to false
            }
            Stats.LENGTH -> {
                val items = presenter.currentStats ?: emptyList()
                if (items.isEmpty()) {
                    null to false
                } else {
                    items.map { item ->
                        StatsBarUi(
                            label = item.label ?: "",
                            value = item.count.toFloat(),
                            valueText = item.count.toString(),
                            colorArgb = item.color,
                        )
                    } to false
                }
            }
            Stats.SOURCE, Stats.TAG -> null to false
            Stats.START_YEAR -> {
                val bars =
                    (presenter.currentStats ?: emptyList())
                        .filterNot { it.label?.toFloatOrNull() == null }
                        .sortedBy { it.label?.toFloatOrNull() ?: Float.MIN_VALUE }
                        .map { item ->
                            StatsBarUi(
                                label = item.label ?: "",
                                value = item.count.toFloat(),
                                valueText = item.count.toString(),
                                colorArgb = item.color,
                            )
                        }
                if (bars.isEmpty()) null to false else bars to false
            }
            Stats.READ_DURATION -> {
                val bars =
                    presenter.historyByDayAndManga.entries.mapIndexed { index, entry ->
                        val total =
                            entry.value.values
                                .sumOf { it.sumOf { h -> h.time_read } }
                                .toFloat()
                        val calendar = entry.key
                        val selected =
                            highlightedDay?.let {
                                it.get(Calendar.DAY_OF_YEAR) == calendar.get(Calendar.DAY_OF_YEAR) &&
                                    it.get(Calendar.YEAR) == calendar.get(Calendar.YEAR)
                            } ?: false
                        StatsBarUi(
                            label = presenter.getCalendarShortDay(calendar),
                            value = total,
                            valueText = total.toLong().getReadDuration().toString(),
                            colorArgb = StatsHelper.PIE_CHART_COLOR_LIST[1],
                            dayIndex = index,
                            selected = selected,
                        )
                    }
                if (bars.isEmpty() || bars.all { it.value == 0f }) null to false else bars to true
            }
        }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.stats_bar, menu)
        searchItem = menu.findItem(R.id.action_search)
        searchView = searchItem.actionView as SearchView
        searchView.queryHint = activity?.getString(R.string.search_, activity?.getString(R.string.statistics)?.lowercase(Locale.ROOT))
        if (query.isNotBlank() && (!searchItem.isActionViewExpanded || searchView.query != query)) {
            searchItem.expandActionView()
            setSearchViewListener(searchView)
            searchView.setQuery(query, true)
            searchView.clearFocus()
        } else {
            setSearchViewListener(searchView)
        }

        searchItem.fixExpand(onExpand = { invalidateMenuOnExpand() })
    }

    private fun setSearchViewListener(searchView: SearchView?) {
        setOnQueryTextChangeListener(searchView) {
            query = it ?: ""
            rebuildUiState(isLoading = uiState?.isLoading ?: false)
            true
        }
    }

    private fun onChipClick(kind: StatsFilterKind) {
        when (kind) {
            StatsFilterKind.STAT -> showStatDialog()
            StatsFilterKind.CATEGORY -> {
                showMultiChoiceDialog(
                    presenter.categoriesStats,
                    presenter.selectedCategory,
                    R.string.category,
                )
            }
            StatsFilterKind.SOURCE -> {
                showMultiChoiceDialog(
                    presenter.sources.toTypedArray(),
                    presenter.selectedSource,
                    R.string.source,
                )
            }
            StatsFilterKind.STATUS -> {
                showMultiChoiceDialog(
                    presenter.statusStats,
                    presenter.selectedStatus,
                    R.string.status,
                )
            }
            StatsFilterKind.SERIES_TYPE -> {
                showMultiChoiceDialog(
                    presenter.seriesTypeStats,
                    presenter.selectedSeriesType,
                    R.string.series_type,
                )
            }
            StatsFilterKind.LANGUAGE -> {
                showMultiChoiceDialog(
                    presenter.languagesStats.values.toTypedArray(),
                    presenter.selectedLanguage,
                    R.string.language,
                )
            }
        }
    }

    private fun onChipClear(kind: StatsFilterKind) {
        when (kind) {
            StatsFilterKind.CATEGORY -> {
                if (presenter.selectedCategory.isNotEmpty()) {
                    presenter.selectedCategory = mutableSetOf()
                    resetAndSetup(keepAdapter = true)
                } else {
                    onChipClick(kind)
                }
            }
            StatsFilterKind.SOURCE -> {
                if (presenter.selectedSource.isNotEmpty()) {
                    presenter.selectedSource = mutableSetOf()
                    resetAndSetup(keepAdapter = true)
                } else {
                    onChipClick(kind)
                }
            }
            StatsFilterKind.STATUS -> {
                if (presenter.selectedStatus.isNotEmpty()) {
                    presenter.selectedStatus = mutableSetOf()
                    resetAndSetup(keepAdapter = true)
                } else {
                    onChipClick(kind)
                }
            }
            StatsFilterKind.SERIES_TYPE -> {
                if (presenter.selectedSeriesType.isNotEmpty()) {
                    presenter.selectedSeriesType = mutableSetOf()
                    resetAndSetup(keepAdapter = true)
                } else {
                    onChipClick(kind)
                }
            }
            StatsFilterKind.LANGUAGE -> {
                if (presenter.selectedLanguage.isNotEmpty()) {
                    presenter.selectedLanguage = mutableSetOf()
                    resetAndSetup(keepAdapter = true)
                } else {
                    onChipClick(kind)
                }
            }
            StatsFilterKind.STAT -> onChipClick(kind)
        }
    }

    private fun onClearFiltersClick() {
        resetFilters()
        if (::searchView.isInitialized) {
            searchView.clearFocus()
        }
        if (::searchItem.isInitialized) {
            searchItem.collapseActionView()
        }
        resetAndSetup(keepAdapter = true)
    }

    private fun showStatDialog() {
        val activity = activity ?: return
        if (::searchView.isInitialized) {
            searchView.clearFocus()
        }
        activity
            .materialAlertDialog()
            .setTitle(R.string.stat)
            .setSingleChoiceItems(
                presenter.getStatsArray(),
                Stats.entries.indexOf(presenter.selectedStat),
            ) { dialog, which ->
                val newSelection = Stats.entries[which]
                if (newSelection == presenter.selectedStat) return@setSingleChoiceItems
                presenter.selectedStat = newSelection
                dialog.dismiss()
                if (::searchItem.isInitialized) {
                    searchItem.collapseActionView()
                }
                highlightedDay = null
                scrollResetToken++
                resetAndSetup()
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showSortDialog() {
        val activity = activity ?: return
        if (::searchView.isInitialized) {
            searchView.clearFocus()
        }
        activity
            .materialAlertDialog()
            .setTitle(R.string.sort_by)
            .setSingleChoiceItems(
                presenter.getSortDataArray(),
                StatsSort.entries.indexOf(presenter.selectedStatsSort),
            ) { dialog, which ->
                val newSelection = StatsSort.entries[which]
                if (newSelection == presenter.selectedStatsSort) return@setSingleChoiceItems
                presenter.selectedStatsSort = newSelection
                dialog.dismiss()
                presenter.sortCurrentStats()
                rebuildUiState(isLoading = false)
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun <T> showMultiChoiceDialog(
        statsList: Array<T>,
        selectedValues: MutableSet<T>,
        resourceId: Int,
    ) {
        val activity = activity ?: return
        val tempValues = selectedValues.toMutableSet()
        val items =
            statsList
                .map {
                    when (it) {
                        is Category -> it.name
                        is Source ->
                            it.nameBasedOnEnabledLanguages(
                                presenter.enabledLanguages,
                                presenter.extensionManager,
                            )
                        else -> it.toString()
                    }
                }.toTypedArray()
        if (::searchView.isInitialized) {
            searchView.clearFocus()
        }
        activity
            .materialAlertDialog()
            .setTitle(resourceId)
            .setMultiChoiceItems(
                items,
                statsList.map { it in selectedValues }.toBooleanArray(),
            ) { _, which, checked ->
                val newSelection = statsList[which]
                if (checked) {
                    tempValues.add(newSelection)
                } else {
                    tempValues.remove(newSelection)
                }
            }.setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                selectedValues.clear()
                selectedValues.addAll(tempValues)
                resetAndSetup(keepAdapter = true)
            }.show()
    }

    private fun resetFilters(init: Boolean = false) {
        if (init) {
            presenter.selectedStat = defaultStat
            presenter.selectedStatsSort = defaultSort
        }
        presenter.selectedSeriesType = mutableSetOf()
        presenter.selectedSource = mutableSetOf()
        presenter.selectedStatus = mutableSetOf()
        presenter.selectedLanguage = mutableSetOf()
        presenter.selectedCategory = mutableSetOf()
    }

    private fun hasActiveFilters() =
        with(presenter) {
            listOf(selectedSeriesType, selectedSource, selectedStatus, selectedLanguage, selectedCategory).any {
                it.isNotEmpty()
            }
        }

    fun onItemClicked(
        id: Long?,
        name: String?,
    ) {
        name ?: return
        val context = activity ?: binding.composeView.context
        val statuses = presenter.selectedStatus.map { presenter.statusStats.indexOf(it) + 1 }.toTypedArray()
        val seriesTypes = presenter.selectedSeriesType.map { presenter.seriesTypeStats.indexOf(it) + 1 }.toTypedArray()
        val languages =
            presenter.selectedLanguage
                .mapNotNull { lang ->
                    presenter.languagesStats.firstNotNullOfOrNull { if (it.value == lang) it.key else null }
                }.toTypedArray()
        val categories = presenter.selectedCategory.mapNotNull { it.id }.toTypedArray()
        val sources = presenter.selectedSource.map { it.id }.toTypedArray()
        when (val selectedStat = presenter.selectedStat) {
            Stats.SOURCE, Stats.TAG, Stats.STATUS, Stats.SERIES_TYPE, Stats.SCORE, Stats.START_YEAR, Stats.LANGUAGE, Stats.CATEGORY -> {
                router.pushController(
                    FilteredLibraryController(
                        if (selectedStat == Stats.SCORE) {
                            name + if (name.toIntOrNull() != null) "★" else ""
                        } else {
                            name
                        },
                        filterMangaType =
                            when (selectedStat) {
                                Stats.SERIES_TYPE -> arrayOf(presenter.seriesTypeStats.indexOf(name) + 1)
                                else -> seriesTypes
                            },
                        filterStatus =
                            when (selectedStat) {
                                Stats.STATUS -> arrayOf(presenter.statusStats.indexOf(name) + 1)
                                else -> statuses
                            },
                        filterSources =
                            when (selectedStat) {
                                Stats.SOURCE -> arrayOf(id!!)
                                Stats.LANGUAGE -> emptyArray()
                                else -> sources
                            },
                        filterLanguages =
                            when (selectedStat) {
                                Stats.LANGUAGE -> {
                                    val language =
                                        presenter.languagesStats.firstNotNullOfOrNull {
                                            if (it.value == name) it.key else null
                                        }
                                    listOfNotNull(language).toTypedArray()
                                }
                                else -> languages
                            },
                        filterCategories =
                            when (selectedStat) {
                                Stats.CATEGORY -> arrayOf(id!!.toInt())
                                else -> categories
                            },
                        filterTags = if (selectedStat == Stats.TAG) arrayOf(name) else emptyArray(),
                        filterTrackingScore = if (selectedStat == Stats.SCORE) id?.toInt() ?: 0 else -1,
                        filterStartYear = if (selectedStat == Stats.START_YEAR) id?.toInt() ?: -1 else 0,
                    ).withFadeTransaction(),
                )
            }
            Stats.TRACKER -> {
                val serviceName: String? =
                    id?.let { serviceId ->
                        val loggedServices = presenter.trackManager.services.filter { it.isLogged }
                        val service = loggedServices.find { it.id == serviceId.toInt() } ?: return
                        context.getString(service.nameRes())
                    }
                router.pushController(
                    FilteredLibraryController(
                        serviceName ?: name,
                        filterMangaType = seriesTypes,
                        filterStatus = statuses,
                        filterSources = sources,
                        filterLanguages = languages,
                        filterCategories = categories,
                        filterTracked =
                            if (serviceName == null) {
                                FilterBottomSheet.STATE_EXCLUDE
                            } else {
                                FilterBottomSheet.STATE_INCLUDE
                            },
                        filterTrackerName = serviceName,
                    ).withFadeTransaction(),
                )
            }
            Stats.LENGTH -> {
                val range: IntRange =
                    if (name.contains("-")) {
                        val values = name.split("-").map { it.toInt() }
                        IntRange(values.min(), values.max())
                    } else if (name.contains("+")) {
                        val values = name.split("+").mapNotNull { it.toIntOrNull() }
                        IntRange(values[0], Int.MAX_VALUE)
                    } else {
                        IntRange(name.toInt(), name.toInt())
                    }
                router.pushController(
                    FilteredLibraryController(
                        context.resources.getQuantityString(R.plurals.chapters_plural, range.last, name),
                        filterMangaType = seriesTypes,
                        filterStatus = statuses,
                        filterSources = sources,
                        filterLanguages = languages,
                        filterCategories = categories,
                        filterLength = range,
                    ).withFadeTransaction(),
                )
            }
            Stats.READ_DURATION -> {
                id?.let {
                    router.pushController(MangaDetailsController(id).withFadeTransaction())
                }
            }
            else -> {
                return
            }
        }
    }

    private fun onReadDurationBarClicked(index: Int) {
        val days = presenter.historyByDayAndManga.keys.toTypedArray()
        val day = days.getOrNull(index) ?: return
        val current = highlightedDay
        val isSameDay =
            current?.get(Calendar.DAY_OF_YEAR) == day.get(Calendar.DAY_OF_YEAR) &&
                current?.get(Calendar.YEAR) == day.get(Calendar.YEAR)
        if (isSameDay) {
            highlightedDay = null
            presenter.setupReadDuration(null)
        } else {
            highlightedDay = day
            presenter.setupReadDuration(day)
        }
        rebuildUiState(isLoading = false)
    }

    private fun changeReadDurationPeriod(toAdd: Int) {
        presenter.changeReadDurationPeriod(toAdd)
        rebuildUiState(isLoading = true)
        jobReadDuration =
            viewScope.launchIO {
                presenter.updateMangaHistory()
                presenter.getStatisticData()
            }
    }

    private fun changePeriod(
        toAdd: Int,
        referenceDate: Calendar,
    ) {
        jobReadDuration?.cancel()
        val currentHighlighted = highlightedDay
        if (currentHighlighted == null) {
            changeReadDurationPeriod(toAdd)
            return
        }
        val daySelected = currentHighlighted.get(Calendar.DAY_OF_YEAR)
        val endDay = referenceDate.get(Calendar.DAY_OF_YEAR)
        if (daySelected == endDay) {
            highlightedDay = null
            changeReadDurationPeriod(toAdd)
        } else {
            highlightedDay =
                Calendar.getInstance().apply {
                    timeInMillis = currentHighlighted.timeInMillis
                    add(Calendar.DAY_OF_YEAR, toAdd)
                }
            presenter.setupReadDuration(highlightedDay)
            rebuildUiState(isLoading = false)
        }
    }

    private fun showReadDurationDatePicker() {
        val activity = activity as? AppCompatActivity ?: return
        val dialog =
            MaterialDatePicker.Builder
                .dateRangePicker()
                .setTitleText(R.string.read_duration)
                .setSelection(
                    Pair(
                        presenter.startDate.timeInMillis
                            .toUtcCalendar()
                            ?.timeInMillis,
                        presenter.endDate.timeInMillis
                            .toUtcCalendar()
                            ?.timeInMillis,
                    ),
                ).build()

        dialog.addOnPositiveButtonClickListener { utcMillis ->
            rebuildUiState(isLoading = true)
            viewScope.launch {
                presenter.updateReadDurationPeriod(
                    utcMillis.first.toLocalCalendar()?.timeInMillis ?: utcMillis.first,
                    utcMillis.second.toLocalCalendar()?.timeInMillis
                        ?: utcMillis.second,
                )
                withIOContext { presenter.updateMangaHistory() }
                highlightedDay = null
                presenter.getStatisticData()
            }
        }
        dialog.show(activity.supportFragmentManager, activity.getString(R.string.read_duration))
    }
}
