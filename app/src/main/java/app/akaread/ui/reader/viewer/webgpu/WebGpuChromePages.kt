package app.akaread.ui.reader.viewer.webgpu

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import ca.mpreg.webgpuviewer.viewer.ComposePageSize
import ca.mpreg.webgpuviewer.viewer.ImagePage
import app.akaread.R
import app.akaread.presentation.reader.ChapterTransitionContent
import app.akaread.ui.reader.model.ReaderChapter
import app.akaread.ui.webview.WebViewActivity
import app.akaread.util.chapter.ChapterUtil.Companion.preferredChapterName
import app.akaread.util.compose.AppComposeTheme

private const val TRANSITION_SIDE_PADDING = 64
private const val STRIP_TRANSITION_SIDE_PADDING = 32
private const val STRIP_TRANSITION_VERTICAL_PADDING = 128
private const val STRIP_ERROR_HEIGHT_FRACTION = 0.8f
private const val STRIP_PROGRESS_TOP_FRACTION = 0.25f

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
        val imageUrl = viewerPage?.page?.imageUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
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
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = { viewerPage?.let { viewer.retryLoad(it) } }) {
                    Text(text = stringResource(R.string.retry))
                }
                if (imageUrl != null) {
                    OutlinedButton(
                        onClick = {
                            val sourceId =
                                viewer.activity.viewModel.manga
                                    ?.source
                            context.startActivity(WebViewActivity.newIntent(context, imageUrl, sourceId))
                        },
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
) : ReaderComposePage(viewer, ComposePageSize.Wrap) {
    @Composable
    override fun PageContent() {
        val context = LocalContext.current
        val manga = viewer.activity.viewModel.manga
        val preferences = viewer.activity.preferences

        val prevTitle =
            prevChapter?.let { chapter ->
                if (manga != null) {
                    chapter.chapter.preferredChapterName(context, manga, preferences)
                } else {
                    chapter.chapter.name
                }
            }
        val nextTitle =
            nextChapter?.let { chapter ->
                if (manga != null) {
                    chapter.chapter.preferredChapterName(context, manga, preferences)
                } else {
                    chapter.chapter.name
                }
            }

        val padding =
            if (viewer is WebGpuViewerContinuous) {
                Modifier.padding(
                    horizontal = STRIP_TRANSITION_SIDE_PADDING.dp,
                    vertical = STRIP_TRANSITION_VERTICAL_PADDING.dp,
                )
            } else {
                Modifier.padding(horizontal = TRANSITION_SIDE_PADDING.dp)
            }

        Box(modifier = padding.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            ChapterTransitionContent(
                prevChapterTitle = prevTitle,
                nextChapterTitle = nextTitle,
                noPreviousText = if (prevChapter == null) stringResource(R.string.theres_no_previous_chapter) else null,
                noNextText = if (nextChapter == null) stringResource(R.string.theres_no_next_chapter) else null,
            )
        }
    }
}
