package app.akaread.presentation.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Dimension
import coil3.size.Precision
import coil3.size.Size
import app.akaread.R
import app.akaread.presentation.core.components.MangaCover
import app.akaread.presentation.core.components.sharedCoverBounds
import app.akaread.ui.library.LibraryGridColumns
import app.akaread.ui.navigation.CoverTransitionOrigin
import app.akaread.ui.navigation.SeriesCoverSharedKey

private val CoverShape = RoundedCornerShape(6.dp)
private val CoverAspectRatio = 15f / 22f

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryMangaGridItem(
    item: MangaItemUi,
    displayMode: LibraryDisplayMode,
    badgeConfig: LibraryBadgeConfig,
    outlineOnCovers: Boolean,
    hideStartReadingButton: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    staggered: Boolean = false,
    onClick: (MangaItemUi) -> Unit = {},
    onLongClick: (MangaItemUi) -> Unit = {},
    onStartReadingClick: ((MangaItemUi) -> Unit)? = null,
) {
    val compact = displayMode == LibraryDisplayMode.COMPACT_GRID
    val coverOnly = displayMode == LibraryDisplayMode.COVER_ONLY_GRID
    val showPlay = item.unreadCount > 0 && !hideStartReadingButton
    val showSourceBadge = badgeConfig.showSourceBadge && item.sourceIconModel != null
    val reserveTopEnd = selected || (showPlay && compact) || showSourceBadge

    Column(
        modifier =
            modifier.combinedClickable(
                onClick = { onClick(item) },
                onLongClick = { onLongClick(item) },
            ),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (staggered) {
                            Modifier.heightIn(min = 120.dp)
                        } else {
                            Modifier.aspectRatio(CoverAspectRatio)
                        },
                    ).clip(CoverShape)
                    .semantics { contentDescription = item.title },
        ) {
            LibraryCover(
                model = item.coverModel,
                title = item.title,
                showTitlePlaceholder = coverOnly,
                fillWidthForStaggered = staggered,
                targetWidthDp = 160.dp,
                targetHeightDp = if (staggered) null else 234.dp,
                modifier =
                    (if (staggered) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
                        .sharedCoverBounds(
                            sharedElementKey = SeriesCoverSharedKey(item.id, CoverTransitionOrigin.Library),
                            clipShape = CoverShape,
                        ),
            )
            if (compact) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.5f)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.76f)),
                            ),
                        ),
                )
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                )
            }
            MangaBadges(
                item = item,
                badgeConfig = badgeConfig,
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(
                            start = 4.dp,
                            top = 4.dp,
                            end = if (reserveTopEnd) 40.dp else 4.dp,
                        ),
            )
            if (selected) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shadowElevation = 2.dp,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            } else if ((showPlay && compact) || showSourceBadge) {
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp),
                ) {
                    if (showPlay && compact) {
                        StartReadingButton(onClick = { (onStartReadingClick ?: onClick)(item) })
                    }
                    if (showSourceBadge) {
                        MangaCover(
                            model = item.sourceIconModel,
                            modifier =
                                Modifier
                                    .padding(top = if (showPlay && compact) 4.dp else 0.dp)
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                            contentDescription = null,
                        )
                    }
                }
            }
            if (showPlay && !compact && !selected) {
                StartReadingButton(
                    onClick = { (onStartReadingClick ?: onClick)(item) },
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp),
                )
            }
            if (selected || outlineOnCovers) {
                Box(
                    Modifier
                        .matchParentSize()
                        .libraryCoverBorder(outlineOnCovers, selected, CoverShape),
                )
            }
        }
        if (displayMode == LibraryDisplayMode.COMFORTABLE_GRID) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp).padding(top = 4.dp),
            )
            if (!item.subtitle.isNullOrBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryMangaListItem(
    item: MangaItemUi,
    badgeConfig: LibraryBadgeConfig,
    outlineOnCovers: Boolean,
    hideStartReadingButton: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    onClick: (MangaItemUi) -> Unit = {},
    onLongClick: (MangaItemUi) -> Unit = {},
    onStartReadingClick: ((MangaItemUi) -> Unit)? = null,
) {
    Surface(
        shape = shape,
        color =
            if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        modifier =
            modifier.combinedClickable(
                onClick = { onClick(item) },
                onLongClick = { onLongClick(item) },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(width = 40.dp, height = 52.dp)
                        .clip(RoundedCornerShape(4.dp)),
            ) {
                LibraryCover(
                    model = item.coverModel,
                    title = item.title,
                    showTitlePlaceholder = false,
                    targetWidthDp = 40.dp,
                    targetHeightDp = 52.dp,
                    modifier = Modifier.fillMaxSize(),
                )
                if (selected) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    )
                }
                if (selected || outlineOnCovers) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .libraryCoverBorder(outlineOnCovers, selected, RoundedCornerShape(4.dp)),
                    )
                }
            }
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(start = 12.dp, end = 6.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!item.subtitle.isNullOrBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            MangaBadges(item = item, badgeConfig = badgeConfig)
            if (selected) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier =
                        Modifier
                            .padding(start = 6.dp)
                            .size(24.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else if (item.unreadCount > 0 && !hideStartReadingButton) {
                StartReadingButton(onClick = { (onStartReadingClick ?: onClick)(item) })
            }
        }
    }
}

@Composable
private fun StartReadingButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.start_reading)
    IconButton(
        onClick = onClick,
        modifier =
            modifier
                .size(36.dp)
                .semantics { contentDescription = description },
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            shadowElevation = 2.dp,
            modifier = Modifier.size(34.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun MangaBadges(
    item: MangaItemUi,
    badgeConfig: LibraryBadgeConfig,
    modifier: Modifier = Modifier,
) {
    val unreadText: String? =
        when {
            item.showTotalBadge -> item.totalChapters?.takeIf { it > 0 }?.toString()
            badgeConfig.unreadBadgeType == 2 -> item.unreadCount.takeIf { it > 0 }?.toString()
            else -> null
        }
    val showUnreadDot =
        !item.showTotalBadge && badgeConfig.unreadBadgeType == 1 && item.unreadCount > 0
    val isLocalBadge =
        LibraryGridColumns.shouldShowLocalBadge(
            downloadCount = item.downloadCount,
            showLocalBadge = badgeConfig.showLocalBadge,
        )
    val downloadText =
        when {
            isLocalBadge -> stringResource(R.string.local)
            badgeConfig.showDownloadBadge -> item.downloadCount?.takeIf { it > 0 }?.toString()
            else -> null
        }
    val showDownloadingBadge =
        downloadText == null &&
            badgeConfig.showDownloadBadge &&
            item.downloadState == MangaDownloadState.DOWNLOADING
    val languageBadgeText =
        item.languageLabel
            ?.takeIf { badgeConfig.showLanguageBadge && it.isNotBlank() }
            ?.uppercase()

    if (unreadText == null &&
        !showUnreadDot &&
        downloadText == null &&
        !showDownloadingBadge &&
        languageBadgeText == null
    ) {
        return
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        if (languageBadgeText != null) {
            BadgePill(
                text = languageBadgeText,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (downloadText != null) {
            BadgePill(
                text = downloadText,
                containerColor = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary,
            )
        } else if (showDownloadingBadge) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = MaterialTheme.colorScheme.tertiary,
            ) {
                Icon(
                    Icons.Filled.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiary,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp).size(13.dp),
                )
            }
        }
        if (unreadText != null) {
            BadgePill(
                text = unreadText,
                containerColor =
                    if (item.showTotalBadge) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                contentColor =
                    if (item.showTotalBadge) {
                        MaterialTheme.colorScheme.onSecondary
                    } else {
                        MaterialTheme.colorScheme.onPrimary
                    },
            )
        } else if (showUnreadDot) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun BadgePill(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(shape = RoundedCornerShape(4.dp), color = containerColor) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun LibraryCover(
    model: Any?,
    title: String,
    showTitlePlaceholder: Boolean,
    fillWidthForStaggered: Boolean = false,
    targetWidthDp: Dp = 160.dp,
    targetHeightDp: Dp? = 234.dp,
    modifier: Modifier = Modifier,
) {
    var loadFailed by remember(model) { mutableStateOf(model == null) }
    val context = LocalContext.current
    val density = LocalDensity.current
    val widthPx = remember(density, targetWidthDp) { with(density) { targetWidthDp.roundToPx() }.coerceAtLeast(1) }
    val heightPx =
        remember(density, targetHeightDp) {
            targetHeightDp?.let { with(density) { it.roundToPx() }.coerceAtLeast(1) }
        }
    val imageRequest =
        remember(context, model, widthPx, heightPx) {
            if (model == null) {
                null
            } else {
                ImageRequest
                    .Builder(context)
                    .data(model)
                    .size(
                        Size(
                            width = Dimension.Pixels(widthPx),
                            height = heightPx?.let(Dimension::Pixels) ?: Dimension.Undefined,
                        ),
                    ).precision(Precision.INEXACT)
                    .crossfade(false)
                    .build()
            }
        }

    Box(
        modifier =
            modifier
                .then(if (fillWidthForStaggered) Modifier.heightIn(min = 120.dp) else Modifier)
                .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (imageRequest != null && !loadFailed) {
            AsyncImage(
                model = imageRequest,
                contentDescription = title,
                contentScale = if (fillWidthForStaggered) ContentScale.FillWidth else ContentScale.Crop,
                onState = { state ->
                    if (state is AsyncImagePainter.State.Error) {
                        loadFailed = true
                    }
                },
                modifier = if (fillWidthForStaggered) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
            )
        } else if (showTitlePlaceholder || model != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(6.dp),
            )
        }
    }
}

@Composable
private fun Modifier.libraryCoverBorder(
    outlineOnCovers: Boolean,
    selected: Boolean,
    shape: Shape = CoverShape,
): Modifier =
    when {
        selected -> border(2.5.dp, MaterialTheme.colorScheme.primary, shape)
        outlineOnCovers -> border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
        else -> this
    }
