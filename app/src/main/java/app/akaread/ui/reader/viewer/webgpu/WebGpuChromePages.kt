package app.akaread.ui.reader.viewer.webgpu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.core.graphics.ColorUtils
import ca.mpreg.webgpuviewer.viewer.ComposePageSize
import ca.mpreg.webgpuviewer.viewer.ImagePage
import app.akaread.R
import app.akaread.presentation.reader.ChapterTransitionContent
import app.akaread.ui.reader.model.ReaderChapter
import app.akaread.ui.reader.settings.ReaderBackgroundColor
import app.akaread.ui.reader.viewer.calculateChapterDifference
import app.akaread.ui.reader.viewer.hasMissingChapters
import app.akaread.ui.webview.WebViewActivity
import app.akaread.util.chapter.ChapterUtil.Companion.preferredChapterName
import app.akaread.util.compose.AppComposeTheme

private const val TRANSITION_SIDE_PADDING = 64
private const val STRIP_TRANSITION_SIDE_PADDING = 32
private const val STRIP_TRANSITION_VERTICAL_PADDING = 128
private const val STRIP_ERROR_HEIGHT_FRACTION = 0.8f
private const val STRIP_PROGRESS_TOP_FRACTION = 0.25f

@Composable
private fun readerTextColor(viewer: WebGpuViewer): Color {
    val bgColor = viewer.readerBackgroundColor()
    val theme = ReaderBackgroundColor.fromPreference(viewer.activity.preferences.readerTheme().get())
    return if (theme.isSmartColor || theme.isAmbientEdge) {
        MaterialTheme.colorScheme.onBackground
    } else if (ColorUtils.calculateLuminance(bgColor) < 0.5) {
        Color.White
    } else {
        Color.Black
    }
}

abstract class ReaderComposePage(
    protected val viewer: WebGpuViewer,
    size: ComposePageSize = ComposePageSize.Auto,
) : ImagePage.Compose(size, viewer.readerBackgroundColor()) {
    @Composable
    final override fun BoxScope.Content() {
        AppComposeTheme {
            PageContent()
        }
    }

    @Composable
    protected abstract fun PageContent()
}

class ErrorPage internal constructor(
    viewer: WebGpuViewer,
    private val viewerPage: WebGpuViewer.ViewerReaderPage?,
    private val error: Throwable?,
) : ReaderComposePage(
        viewer,
        if (viewer is WebGpuViewerContinuous) ComposePageSize.Wrap else ComposePageSize.Auto,
    ) {
    @Composable
    override fun PageContent() {
        val context = LocalContext.current
        val textColor = readerTextColor(viewer)
        val openUrl =
            viewerPage?.page?.imageUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
                ?: viewerPage?.page?.url?.takeIf { it.startsWith("http", ignoreCase = true) }
                ?: viewer.activity.viewModel
                    .getChapterUrl(viewerPage?.page?.chapter?.chapter)
                    ?.takeIf { it.startsWith("http", ignoreCase = true) }
        val modifier =
            if (viewer is WebGpuViewerContinuous) {
                Modifier.fillMaxHeight(STRIP_ERROR_HEIGHT_FRACTION).wrapContentHeight()
            } else {
                Modifier
            }
        val message = error?.localizedMessage?.takeIf { it.isNotBlank() } ?: stringResource(R.string.decode_image_error)

        Box(
            modifier = modifier.fillMaxWidth().padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = { viewerPage?.let { viewer.retryLoad(it) } }) {
                    Text(text = stringResource(R.string.retry))
                }
                if (openUrl != null) {
                    OutlinedButton(
                        onClick = {
                            val sourceId =
                                viewer.activity.viewModel.manga
                                    ?.source
                            context.startActivity(WebViewActivity.newIntent(context, openUrl, sourceId))
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = textColor),
                        border = BorderStroke(1.dp, textColor.copy(alpha = 0.5f)),
                    ) {
                        Text(text = stringResource(R.string.open_in_webview))
                    }
                }
            }
        }
    }
}

class ProgressPage(
    viewer: WebGpuViewer,
) : ReaderComposePage(viewer) {
    init {
        isPlaceholder = true
    }

    var progress: Float
        get() = progressState
        set(value) {
            progressState = value.fastCoerceIn(0f, 1f)
        }

    private var progressState by mutableFloatStateOf(0f)

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    override fun PageContent() {
        val indicator: @Composable () -> Unit = {
            if (progress > 0f) {
                CircularProgressIndicator(progress = { progress })
            } else {
                LoadingIndicator()
            }
        }
        if (viewer !is WebGpuViewerContinuous) {
            indicator()
            return
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(top = maxHeight * STRIP_PROGRESS_TOP_FRACTION),
                contentAlignment = Alignment.Center,
            ) {
                indicator()
            }
        }
    }
}

class TransitionPage(
    viewer: WebGpuViewer,
    val prevChapter: ReaderChapter?,
    val nextChapter: ReaderChapter?,
) : ReaderComposePage(
        viewer,
        if (viewer is WebGpuViewerContinuous) ComposePageSize.Wrap else ComposePageSize.Auto,
    ) {
    @Composable
    override fun PageContent() {
        val context = LocalContext.current
        val density = LocalDensity.current
        val viewModelState by viewer.activity.viewModel.state.collectAsState()
        val manga = viewModelState.manga
        val preferences = viewer.activity.preferences
        val currChapter = viewModelState.viewerChapters?.currChapter ?: viewer.viewerChapters?.currChapter
        val textColor = readerTextColor(viewer)

        val isPrevTransition = prevChapter == null || (nextChapter != null && nextChapter == currChapter)
        val fromChapter = if (isPrevTransition) nextChapter else prevChapter
        val toChapter = if (isPrevTransition) prevChapter else nextChapter

        fun chapterTitle(chapter: ReaderChapter?): String? =
            chapter?.let {
                if (manga != null) {
                    it.chapter.preferredChapterName(context, manga, preferences)
                } else {
                    it.chapter.name
                }
            }

        val isFromDownloaded =
            manga != null && fromChapter != null && viewer.downloadManager.isChapterDownloaded(fromChapter.chapter, manga)
        val isToDownloaded =
            manga != null && toChapter != null && viewer.downloadManager.isChapterDownloaded(toChapter.chapter, manga)
        val toDownloadIconRes =
            if (manga != null && fromChapter != null && toChapter != null && isToDownloaded != isFromDownloaded) {
                if (isToDownloaded) R.drawable.ic_file_download_24dp else R.drawable.ic_cloud_24dp
            } else {
                null
            }

        val missingCount =
            if (prevChapter != null && nextChapter != null && hasMissingChapters(nextChapter, prevChapter)) {
                calculateChapterDifference(nextChapter, prevChapter).toInt().coerceAtLeast(0)
            } else {
                0
            }

        val toState = toChapter?.stateFlow?.collectAsState()?.value
        val isLoading = toState is ReaderChapter.State.Loading
        val errorMessage = (toState as? ReaderChapter.State.Error)?.let { it.error.message.orEmpty() }
        val showDiscussions = preferences.showChapterDiscussions().get() && manga != null && fromChapter != null
        val onOpenDiscussions: (() -> Unit)? =
            if (showDiscussions) {
                { viewer.activity.openChapterDiscussions(fromChapter.chapter) }
            } else {
                null
            }

        val containerModifier =
            if (viewer is WebGpuViewerContinuous) {
                Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = STRIP_TRANSITION_SIDE_PADDING.dp,
                        vertical = STRIP_TRANSITION_VERTICAL_PADDING.dp,
                    )
            } else {
                val hingeGap = viewer.hingeGapSize
                val startPadding =
                    if (hingeGap > 0) {
                        val fullWidth =
                            viewer.activity.window
                                ?.decorView
                                ?.width
                                ?.takeIf { it > 0 }
                                ?: context.resources.displayMetrics.widthPixels
                        TRANSITION_SIDE_PADDING.dp + with(density) { (fullWidth / 2 + hingeGap).toDp() }
                    } else {
                        TRANSITION_SIDE_PADDING.dp
                    }
                Modifier
                    .fillMaxSize()
                    .padding(start = startPadding, end = TRANSITION_SIDE_PADDING.dp)
            }

        Box(modifier = containerModifier, contentAlignment = Alignment.Center) {
            when {
                isPrevTransition && toChapter == null -> {
                    ChapterTransitionContent(
                        emptyMessage = stringResource(R.string.theres_no_previous_chapter),
                        textColor = textColor,
                    )
                }
                !isPrevTransition && toChapter == null -> {
                    ChapterTransitionContent(
                        emptyMessage = stringResource(R.string.theres_no_next_chapter),
                        textColor = textColor,
                        showDiscussions = showDiscussions,
                        onOpenDiscussions = onOpenDiscussions,
                    )
                }
                isPrevTransition -> {
                    ChapterTransitionContent(
                        upperHeader = stringResource(R.string.previous_title),
                        upperTitle = chapterTitle(toChapter),
                        upperDownloadIconRes = toDownloadIconRes,
                        lowerHeader = stringResource(R.string.current_chapter),
                        lowerTitle = chapterTitle(fromChapter),
                        missingChaptersCount = missingCount,
                        textColor = textColor,
                        isLoading = isLoading,
                        errorMessage = errorMessage,
                        onRetry = toChapter?.let { ch -> { viewer.activity.requestPreloadChapter(ch) } },
                    )
                }
                else -> {
                    ChapterTransitionContent(
                        upperHeader = stringResource(R.string.finished_chapter),
                        upperTitle = chapterTitle(fromChapter),
                        lowerHeader = stringResource(R.string.next_title),
                        lowerTitle = chapterTitle(toChapter),
                        lowerDownloadIconRes = toDownloadIconRes,
                        missingChaptersCount = missingCount,
                        textColor = textColor,
                        isLoading = isLoading,
                        errorMessage = errorMessage,
                        onRetry = toChapter?.let { ch -> { viewer.activity.requestPreloadChapter(ch) } },
                        showDiscussions = showDiscussions,
                        onOpenDiscussions = onOpenDiscussions,
                    )
                }
            }
        }
    }
}
