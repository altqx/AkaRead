package app.akaread.ui.reader.bookmark

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.akaread.R
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.size.Precision
import okio.FileSystem
import okio.buffer
import okio.source
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

data class ThumbnailScrubberPage(
    val index: Int,
    val chapterId: Long = 0L,
    val imageModel: Any? = null,
    val streamProvider: (() -> InputStream)? = null,
    val isBookmarked: Boolean = false,
    val bookmarkAccentColor: Int = 0,
)

class ReaderPageThumbnail(
    val chapterId: Long,
    val pageIndex: Int,
    val streamProvider: () -> InputStream,
) {
    val cacheKey: String
        get() = memoryCacheKey(chapterId, pageIndex)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ReaderPageThumbnail) return false
        return chapterId == other.chapterId && pageIndex == other.pageIndex
    }

    override fun hashCode(): Int = 31 * chapterId.hashCode() + pageIndex

    companion object {
        const val THUMBNAIL_WIDTH_PX = 256
        const val THUMBNAIL_HEIGHT_PX = 360

        fun memoryCacheKey(
            chapterId: Long,
            pageIndex: Int,
        ): String = "thumb_${chapterId}_$pageIndex"
    }
}

class ReaderPageThumbnailKeyer : Keyer<ReaderPageThumbnail> {
    override fun key(
        data: ReaderPageThumbnail,
        options: Options,
    ): String = keyFor(data)

    companion object {
        fun keyFor(data: ReaderPageThumbnail): String = data.cacheKey
    }
}

class ReaderPageThumbnailFetcher(
    private val data: ReaderPageThumbnail,
    private val options: Options,
) : Fetcher {
    override suspend fun fetch(): FetchResult = fetchSource(data, options.fileSystem)

    class Factory : Fetcher.Factory<ReaderPageThumbnail> {
        override fun create(
            data: ReaderPageThumbnail,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = ReaderPageThumbnailFetcher(data, options)

        override fun equals(other: Any?): Boolean = other is Factory

        override fun hashCode(): Int = javaClass.hashCode()
    }

    companion object {
        internal fun fetchSource(
            data: ReaderPageThumbnail,
            fileSystem: FileSystem,
        ): SourceFetchResult {
            val source = data.streamProvider.invoke().source().buffer()
            return SourceFetchResult(
                source = ImageSource(source = source, fileSystem = fileSystem),
                mimeType = null,
                dataSource = DataSource.DISK,
            )
        }
    }
}

internal data class ThumbnailRequestSpec(
    val data: Any,
    val memoryCacheKey: String,
    val widthPx: Int,
    val heightPx: Int,
    val usesStreamFetcher: Boolean,
)

internal fun resolveThumbnailRequestSpec(page: ThumbnailScrubberPage): ThumbnailRequestSpec? {
    val cacheKey = ReaderPageThumbnail.memoryCacheKey(page.chapterId, page.index)
    val imageModel = page.imageModel
    if (imageModel != null) {
        return ThumbnailRequestSpec(
            data = imageModel,
            memoryCacheKey = cacheKey,
            widthPx = ReaderPageThumbnail.THUMBNAIL_WIDTH_PX,
            heightPx = ReaderPageThumbnail.THUMBNAIL_HEIGHT_PX,
            usesStreamFetcher = false,
        )
    }
    val streamProvider = page.streamProvider ?: return null
    val thumbnail =
        ReaderPageThumbnail(
            chapterId = page.chapterId,
            pageIndex = page.index,
            streamProvider = streamProvider,
        )
    return ThumbnailRequestSpec(
        data = thumbnail,
        memoryCacheKey = cacheKey,
        widthPx = ReaderPageThumbnail.THUMBNAIL_WIDTH_PX,
        heightPx = ReaderPageThumbnail.THUMBNAIL_HEIGHT_PX,
        usesStreamFetcher = true,
    )
}

private val thumbnailFetcherFactory = ReaderPageThumbnailFetcher.Factory()

internal fun buildThumbnailImageRequest(
    context: Context,
    page: ThumbnailScrubberPage,
): ImageRequest? {
    val spec = resolveThumbnailRequestSpec(page) ?: return null
    val builder =
        ImageRequest
            .Builder(context)
            .data(spec.data)
            .size(spec.widthPx, spec.heightPx)
            .precision(Precision.INEXACT)
            .memoryCacheKey(spec.memoryCacheKey)
    if (spec.usesStreamFetcher) {
        builder.fetcherFactory(thumbnailFetcherFactory, ReaderPageThumbnail::class)
    }
    return builder.build()
}

data class ThumbnailScrubberState(
    val totalPages: Int,
    val activePageIndex: Int,
    val previewPageIndex: Int = activePageIndex,
    val isScrubbing: Boolean = false,
    val isOffline: Boolean = false,
    val expandedGrid: Boolean = false,
) {
    val displayedPageIndex: Int
        get() = if (isScrubbing) previewPageIndex else activePageIndex
}

data class ScrubberTransition(
    val state: ThumbnailScrubberState,
    val seekTargetPageIndex: Int? = null,
)

object ThumbnailScrubberEngine {
    fun clampPageIndex(
        pageIndex: Int,
        totalPages: Int,
    ): Int {
        if (totalPages <= 0) return 0
        return pageIndex.coerceIn(0, totalPages - 1)
    }

    fun clampGoToPageInput(
        rawInput: String,
        totalPages: Int,
    ): Int? {
        if (totalPages <= 0) return null
        val parsed = rawInput.trim().toIntOrNull() ?: return null
        return (parsed - 1).coerceIn(0, totalPages - 1)
    }

    fun onScrubChange(
        current: ThumbnailScrubberState,
        candidatePageIndex: Int,
    ): ScrubberTransition {
        val clamped = clampPageIndex(candidatePageIndex, current.totalPages)
        return if (current.isOffline) {
            val shouldSeek = clamped != current.activePageIndex
            ScrubberTransition(
                state =
                    current.copy(
                        activePageIndex = clamped,
                        previewPageIndex = clamped,
                        isScrubbing = true,
                    ),
                seekTargetPageIndex = if (shouldSeek) clamped else null,
            )
        } else {
            ScrubberTransition(
                state =
                    current.copy(
                        previewPageIndex = clamped,
                        isScrubbing = true,
                    ),
                seekTargetPageIndex = null,
            )
        }
    }

    fun onScrubRelease(current: ThumbnailScrubberState): ScrubberTransition {
        val target = clampPageIndex(current.previewPageIndex, current.totalPages)
        val shouldSeek = !current.isOffline && target != current.activePageIndex
        return ScrubberTransition(
            state =
                current.copy(
                    activePageIndex = target,
                    previewPageIndex = target,
                    isScrubbing = false,
                ),
            seekTargetPageIndex = if (shouldSeek) target else null,
        )
    }

    fun onScrubCancel(current: ThumbnailScrubberState): ScrubberTransition =
        ScrubberTransition(
            state =
                current.copy(
                    previewPageIndex = current.activePageIndex,
                    isScrubbing = false,
                ),
            seekTargetPageIndex = null,
        )

    fun onDirectSelect(
        current: ThumbnailScrubberState,
        pageIndex: Int,
    ): ScrubberTransition {
        val target = clampPageIndex(pageIndex, current.totalPages)
        return ScrubberTransition(
            state =
                current.copy(
                    activePageIndex = target,
                    previewPageIndex = target,
                    isScrubbing = false,
                ),
            seekTargetPageIndex = target,
        )
    }

    fun wheelScaleForOffset(normalizedOffset: Float): Float {
        val clamped = abs(normalizedOffset).coerceIn(0f, 1f)
        return 0.78f + 0.22f * cos(clamped * (Math.PI / 2.0)).toFloat()
    }

    fun wheelCurveDropDp(normalizedOffset: Float): Float {
        val clamped = abs(normalizedOffset).coerceIn(0f, 1f)
        return clamped * clamped * 14f
    }
}

@Composable
fun ChapterThumbnailScrubberSheetContent(
    pages: List<ThumbnailScrubberPage>,
    currentPageIndex: Int,
    isOffline: Boolean,
    gridColumns: Int,
    onSeekToPage: (Int) -> Unit,
    onOpenGoToPage: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var scrubberState by remember {
        mutableStateOf(
            ThumbnailScrubberState(
                totalPages = pages.size,
                activePageIndex = ThumbnailScrubberEngine.clampPageIndex(currentPageIndex, pages.size),
                isOffline = isOffline,
            ),
        )
    }
    LaunchedEffect(pages.size, currentPageIndex, isOffline) {
        val clampedCurrent = ThumbnailScrubberEngine.clampPageIndex(currentPageIndex, pages.size)
        scrubberState =
            if (scrubberState.isScrubbing) {
                scrubberState.copy(
                    totalPages = pages.size,
                    activePageIndex = clampedCurrent,
                    previewPageIndex = ThumbnailScrubberEngine.clampPageIndex(scrubberState.previewPageIndex, pages.size),
                    isOffline = isOffline,
                )
            } else {
                scrubberState.copy(
                    totalPages = pages.size,
                    activePageIndex = clampedCurrent,
                    previewPageIndex = clampedCurrent,
                    isOffline = isOffline,
                )
            }
    }
    val wheelState = rememberLazyListState(initialFirstVisibleItemIndex = scrubberState.displayedPageIndex)
    LaunchedEffect(scrubberState.displayedPageIndex, scrubberState.expandedGrid, pages.size) {
        if (!scrubberState.expandedGrid && pages.isNotEmpty()) {
            val target = scrubberState.displayedPageIndex.coerceIn(0, pages.lastIndex)
            if (scrubberState.isScrubbing) {
                wheelState.scrollToItem(target)
            } else {
                wheelState.animateScrollToItem(target)
            }
        }
    }
    val maxIndex = (pages.size - 1).coerceAtLeast(1)

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = stringResource(R.string.chapter_thumbnail_scrubber_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text =
                        stringResource(
                            if (scrubberState.isOffline) {
                                R.string.chapter_thumbnail_scrubber_live_preview
                            } else {
                                R.string.chapter_thumbnail_scrubber_seek_on_release
                            },
                            scrubberState.displayedPageIndex + 1,
                            pages.size.coerceAtLeast(1),
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenGoToPage) {
                    Text(text = stringResource(R.string.go_to_page))
                }
                TextButton(
                    onClick = {
                        scrubberState = scrubberState.copy(expandedGrid = !scrubberState.expandedGrid)
                    },
                ) {
                    Text(
                        text =
                            stringResource(
                                if (scrubberState.expandedGrid) {
                                    R.string.chapter_thumbnail_scrubber_wheel_mode
                                } else {
                                    R.string.chapter_thumbnail_scrubber_grid_mode
                                },
                            ),
                    )
                }
            }
        }

        if (pages.size > 1) {
            Slider(
                value = scrubberState.displayedPageIndex.toFloat(),
                valueRange = 0f..maxIndex.toFloat(),
                onValueChange = { rawValue ->
                    val transition =
                        ThumbnailScrubberEngine.onScrubChange(
                            current = scrubberState,
                            candidatePageIndex = rawValue.roundToInt(),
                        )
                    scrubberState = transition.state
                    transition.seekTargetPageIndex?.let(onSeekToPage)
                },
                onValueChangeFinished = {
                    val transition = ThumbnailScrubberEngine.onScrubRelease(scrubberState)
                    scrubberState = transition.state
                    transition.seekTargetPageIndex?.let(onSeekToPage)
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (scrubberState.expandedGrid) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns.coerceIn(2, 5)),
                contentPadding = PaddingValues(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(360.dp),
            ) {
                items(pages, key = { it.index }) { page ->
                    ThumbnailPageCard(
                        page = page,
                        selected = page.index == scrubberState.displayedPageIndex,
                        onClick = {
                            val transition = ThumbnailScrubberEngine.onDirectSelect(scrubberState, page.index)
                            scrubberState = transition.state
                            transition.seekTargetPageIndex?.let(onSeekToPage)
                            onDismiss()
                        },
                    )
                }
            }
        } else {
            LazyRow(
                state = wheelState,
                flingBehavior = rememberSnapFlingBehavior(lazyListState = wheelState),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(152.dp),
            ) {
                items(pages, key = { it.index }) { page ->
                    val distance = (page.index - scrubberState.displayedPageIndex) / 3f
                    val scale = ThumbnailScrubberEngine.wheelScaleForOffset(distance)
                    val dropDp = ThumbnailScrubberEngine.wheelCurveDropDp(distance)
                    Box(
                        modifier =
                            Modifier
                                .width(84.dp)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationY = dropDp.dp.toPx()
                                },
                    ) {
                        ThumbnailPageCard(
                            page = page,
                            selected = page.index == scrubberState.displayedPageIndex,
                            onClick = {
                                val transition = ThumbnailScrubberEngine.onDirectSelect(scrubberState, page.index)
                                scrubberState = transition.state
                                transition.seekTargetPageIndex?.let(onSeekToPage)
                                onDismiss()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThumbnailPageCard(
    page: ThumbnailScrubberPage,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor =
        if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant
        }
    Surface(
        shape = RoundedCornerShape(10.dp),
        tonalElevation = if (selected) 4.dp else 1.dp,
        modifier =
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.7f)
                .clip(RoundedCornerShape(10.dp))
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(10.dp),
                ).clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val context = LocalContext.current
            val imageRequest =
                remember(page.chapterId, page.index, page.imageModel, page.streamProvider) {
                    buildThumbnailImageRequest(context, page)
                }
            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = stringResource(R.string.page_number_label, page.index + 1),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    Text(
                        text = (page.index + 1).toString(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (page.isBookmarked) {
                val dotColor =
                    if (page.bookmarkAccentColor != 0) {
                        Color(page.bookmarkAccentColor)
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                )
            }

            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(vertical = 2.dp),
            ) {
                Text(
                    text = (page.index + 1).toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
fun GoToPageDialog(
    currentPageIndex: Int,
    totalPages: Int,
    onConfirmPageIndex: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    var inputText by remember(currentPageIndex, safeTotal) {
        mutableStateOf((currentPageIndex + 1).coerceIn(1, safeTotal).toString())
    }
    val parsedTarget = ThumbnailScrubberEngine.clampGoToPageInput(inputText, safeTotal)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.go_to_page)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.go_to_page_range_hint, safeTotal),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { next ->
                        inputText = next.filter { it.isDigit() }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    keyboardActions =
                        KeyboardActions(
                            onDone = {
                                parsedTarget?.let { target ->
                                    onConfirmPageIndex(target)
                                    onDismiss()
                                }
                            },
                        ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = parsedTarget != null,
                onClick = {
                    parsedTarget?.let { target ->
                        onConfirmPageIndex(target)
                        onDismiss()
                    }
                },
            ) {
                Text(text = stringResource(R.string.go_to_page_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }
        },
    )
}
