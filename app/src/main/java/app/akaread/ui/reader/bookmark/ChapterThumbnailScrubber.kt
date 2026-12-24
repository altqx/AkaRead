package app.akaread.ui.reader.bookmark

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.akaread.R
import coil3.compose.AsyncImage
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

data class ThumbnailScrubberPage(
    val index: Int,
    val imageModel: Any? = null,
    val streamProvider: (() -> InputStream)? = null,
    val isBookmarked: Boolean = false,
    val bookmarkAccentColor: Int = 0,
)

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
    var scrubberState by remember(pages.size, currentPageIndex, isOffline) {
        mutableStateOf(
            ThumbnailScrubberState(
                totalPages = pages.size,
                activePageIndex = ThumbnailScrubberEngine.clampPageIndex(currentPageIndex, pages.size),
                isOffline = isOffline,
            ),
        )
    }
    val wheelState = rememberLazyListState(initialFirstVisibleItemIndex = scrubberState.displayedPageIndex)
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
            val streamBytes by produceState<ByteArray?>(initialValue = null, page.index, page.imageModel, page.streamProvider) {
                value =
                    if (page.imageModel == null && page.streamProvider != null) {
                        withContext(Dispatchers.IO) {
                            runCatching { page.streamProvider.invoke().use { it.readBytes() } }.getOrNull()
                        }
                    } else {
                        null
                    }
            }
            val resolvedModel: Any? = page.imageModel ?: streamBytes
            if (resolvedModel != null) {
                AsyncImage(
                    model = resolvedModel,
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
