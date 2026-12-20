package app.akaread.ui.more.stats

import android.view.LayoutInflater
import android.view.View
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.Track
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.presentation.browse.scrollOffsetFromTopPx
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.ui.base.controller.BaseController
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.base.controller.compose.ComposeViewBinding
import app.akaread.ui.more.stats.compose.StatsBarUi
import app.akaread.ui.more.stats.compose.StatsOverviewScreen
import app.akaread.ui.more.stats.compose.StatsOverviewUiState
import app.akaread.ui.base.controller.compose.createComposeViewBinding
import app.akaread.ui.base.controller.compose.setOwnersFrom
import app.akaread.ui.more.stats.details.StatsDetailsController
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.isLocal
import app.akaread.util.mapStatus
import app.akaread.util.system.roundToTwoDecimal
import app.akaread.util.view.withFadeTransaction
import kotlin.math.roundToInt

class StatsController : BaseController<ComposeViewBinding>() {
    val presenter = StatsPresenter()

    private val mangaDistinct = presenter.mangaDistinct
    private var scoresList = emptyList<Double>()

    override fun getTitle() = resources?.getString(R.string.statistics)

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        val state = buildUiState()
        binding.composeView.setContent {
            val shellState = mainShellState
            val contentPadding =
                rememberShellContentPadding(
                    shellState = shellState,
                    includeTop = true,
                    includeBottom = true,
                    extraHorizontal = 12.dp,
                )
            AppComposeTheme {
                val listState = rememberLazyListState()
                val scrollConnection =
                    rememberShellScrollConnection(
                        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
                        setAppBarProgress = ::recordAppBarScrollProgress,
                        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
                        setBottomBarProgress = ::recordBottomBarHiddenProgress,
                        appBarRangePxProvider = { shellState?.actualAppBarHeightPx?.toFloat() ?: 0f },
                        twoStageAppBarProvider = { shellState?.hasMorphingHeader == true },
                        scrollOffsetFromTopPx = { listState.scrollOffsetFromTopPx() },
                    )
                StatsOverviewScreen(
                    state = state,
                    modifier = Modifier.nestedScroll(scrollConnection),
                    contentPadding = contentPadding,
                    listState = listState,
                    onViewDetailsClick = {
                        router.pushController(StatsDetailsController().withFadeTransaction())
                    },
                )
            }
        }
    }

    private fun buildUiState(): StatsOverviewUiState {
        val context = activity ?: binding.composeView.context
        val mangaTracks = mangaDistinct.map { it to presenter.getTracks(it) }
        scoresList = getScoresList(mangaTracks)
        val hasScores = scoresList.isNotEmpty()
        val hasManga = mangaDistinct.isNotEmpty()

        val statusDistribution =
            if (hasManga) {
                StatsHelper.STATUS_COLOR_MAP.mapNotNull { (status, color) ->
                    val libraryCount = mangaDistinct.count { it.status == status }
                    if (status == SManga.UNKNOWN && libraryCount == 0) return@mapNotNull null
                    StatsBarUi(
                        label = context.mapStatus(status),
                        value = libraryCount.toFloat(),
                        valueText = libraryCount.toString(),
                        colorArgb = color,
                    )
                }
            } else {
                emptyList()
            }

        val scoreDistribution =
            if (hasScores) {
                val userScoreList =
                    scoresList
                        .groupingBy { it.roundToInt().coerceIn(1..10) }
                        .eachCount()
                        .toSortedMap()
                StatsHelper.SCORE_COLOR_MAP.entries
                    .sortedBy { it.key }
                    .map { (score, color) ->
                        val amount = userScoreList[score] ?: 0
                        StatsBarUi(
                            label = score.toString(),
                            value = amount.toFloat(),
                            valueText = amount.toString(),
                            colorArgb = color,
                        )
                    }
            } else {
                emptyList()
            }

        return StatsOverviewUiState(
            showDetailsButton = hasManga,
            showStatusDistribution = hasManga,
            showScoreDistribution = hasScores,
            totalManga = mangaDistinct.count(),
            totalChapters = mangaDistinct.sumOf { it.totalChapters },
            chaptersRead = mangaDistinct.sumOf { it.read },
            meanScoreText =
                if (!hasScores) {
                    context.getString(R.string.none)
                } else {
                    scoresList.average().roundToTwoDecimal().toString()
                },
            showMeanScoreStar = hasScores,
            trackedManga = mangaTracks.count { it.second.isNotEmpty() },
            globalUpdateManga = presenter.getGlobalUpdateManga().count(),
            chaptersDownloaded = mangaDistinct.sumOf { presenter.getDownloadCount(it) },
            readDurationText = presenter.getReadDuration(),
            readDurationTooltip = context.getString(R.string.read_duration_info),
            localManga = mangaDistinct.count { it.isLocal() },
            totalTags =
                mangaDistinct
                    .flatMap { it.getTags() }
                    .distinct()
                    .count(),
            sourcesCount = presenter.getSources().count(),
            trackersCount = presenter.getLoggedTrackers().count(),
            statusDistribution = statusDistribution,
            scoreDistribution = scoreDistribution,
        )
    }

    private fun getScoresList(mangaTracks: List<Pair<LibraryManga, List<Track>>>): List<Double> =
        mangaTracks
            .filter { it.second.isNotEmpty() }
            .map {
                it.second
                    .filter { track -> track.score > 0 }
                    .mapNotNull { track -> presenter.get10PointScore(track) }
                    .average()
            }.filter { it > 0.0 }

    private fun Manga.getTags(): List<String> = genres.map { it.uppercase() }

    class StatusDistributionItem(
        val status: String,
        val amount: Int,
        val color: Int,
    )
}
