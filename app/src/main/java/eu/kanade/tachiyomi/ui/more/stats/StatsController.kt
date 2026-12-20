package eu.kanade.tachiyomi.ui.more.stats

import android.view.LayoutInflater
import android.view.View
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.LibraryManga
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.base.controller.BaseController
import eu.kanade.tachiyomi.ui.main.compose.mainShellState
import eu.kanade.tachiyomi.ui.main.compose.rememberShellContentPadding
import eu.kanade.tachiyomi.ui.more.stats.compose.ComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.StatsBarUi
import eu.kanade.tachiyomi.ui.more.stats.compose.StatsOverviewScreen
import eu.kanade.tachiyomi.ui.more.stats.compose.StatsOverviewUiState
import eu.kanade.tachiyomi.ui.more.stats.compose.createComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.setOwnersFrom
import eu.kanade.tachiyomi.ui.more.stats.details.StatsDetailsController
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.isLocal
import eu.kanade.tachiyomi.util.mapStatus
import eu.kanade.tachiyomi.util.system.roundToTwoDecimal
import eu.kanade.tachiyomi.util.view.withFadeTransaction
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
            val contentPadding =
                rememberShellContentPadding(
                    shellState = mainShellState,
                    includeTop = true,
                    includeBottom = true,
                    extraHorizontal = 12.dp,
                )
            AppComposeTheme {
                StatsOverviewScreen(
                    state = state,
                    contentPadding = contentPadding,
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

    private fun getScoresList(mangaTracks: List<Pair<LibraryManga, MutableList<Track>>>): List<Double> =
        mangaTracks
            .filter { it.second.isNotEmpty() }
            .map {
                it.second
                    .filter { track -> track.score > 0 }
                    .mapNotNull { track -> presenter.get10PointScore(track) }
                    .average()
            }.filter { it > 0.0 }

    private fun Manga.getTags(): List<String> = getGenres()?.map { it.uppercase() } ?: emptyList()

    class StatusDistributionItem(
        val status: String,
        val amount: Int,
        val color: Int,
    )
}
