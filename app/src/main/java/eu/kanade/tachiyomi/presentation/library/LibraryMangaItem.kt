package eu.kanade.tachiyomi.presentation.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.MangaCover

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
    onClick: (MangaItemUi) -> Unit = {},
    onLongClick: (MangaItemUi) -> Unit = {},
    onStartReadingClick: ((MangaItemUi) -> Unit)? = null,
) {
    val compact = displayMode == LibraryDisplayMode.COMPACT_GRID
    val coverOnly = displayMode == LibraryDisplayMode.COVER_ONLY_GRID
    val showPlay = item.unreadCount > 0 && !hideStartReadingButton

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
                    .aspectRatio(CoverAspectRatio)
                    .clip(CoverShape)
                    .libraryCoverBorder(outlineOnCovers, selected)
                    .semantics { contentDescription = item.title },
        ) {
            LibraryCover(
                model = item.coverModel,
                title = item.title,
                showTitlePlaceholder = coverOnly,
                modifier = Modifier.fillMaxSize(),
            )
            if (compact) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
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
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }
            MangaBadges(
                item = item,
                badgeConfig = badgeConfig,
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(3.dp),
            )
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
                if (badgeConfig.showSourceBadge && item.sourceIconModel != null) {
                    MangaCover(
                        model = item.sourceIconModel,
                        modifier =
                            Modifier
                                .size(20.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .padding(top = if (showPlay && compact) 4.dp else 0.dp),
                        contentDescription = null,
                    )
                }
            }
            if (showPlay && !compact) {
                StartReadingButton(
                    onClick = { (onStartReadingClick ?: onClick)(item) },
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp),
                )
            }
            if (selected) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .border(3.dp, MaterialTheme.colorScheme.primary, CoverShape),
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
        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                        .clip(RoundedCornerShape(4.dp))
                        .libraryCoverBorder(outlineOnCovers, selected, RoundedCornerShape(4.dp)),
            ) {
                LibraryCover(
                    model = item.coverModel,
                    title = item.title,
                    showTitlePlaceholder = false,
                    modifier = Modifier.fillMaxSize(),
                )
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
            if (item.unreadCount > 0 && !hideStartReadingButton) {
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
                .size(38.dp)
                .semantics { contentDescription = description },
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = description,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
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
    val downloadText =
        if (badgeConfig.showDownloadBadge) {
            item.downloadCount?.takeIf { it > 0 }?.toString()
        } else {
            null
        }

    if (unreadText == null &&
        !showUnreadDot &&
        downloadText == null &&
        item.downloadState != MangaDownloadState.DOWNLOADING &&
        !(badgeConfig.showLanguageBadge && !item.languageLabel.isNullOrBlank())
    ) {
        return
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        if (badgeConfig.showLanguageBadge && !item.languageLabel.isNullOrBlank()) {
            BadgePill(
                text = item.languageLabel.uppercase(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (downloadText != null) {
            BadgePill(
                text = downloadText,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        } else if (badgeConfig.showDownloadBadge && item.downloadState == MangaDownloadState.DOWNLOADING) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Icon(
                    Icons.Filled.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp).size(13.dp),
                )
            }
        }
        if (unreadText != null) {
            BadgePill(
                text = unreadText,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        } else if (showUnreadDot) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(RoundedCornerShape(50))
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
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun LibraryCover(
    model: Any?,
    title: String,
    showTitlePlaceholder: Boolean,
    modifier: Modifier = Modifier,
) {
    if (model != null) {
        MangaCover(model = model, modifier = modifier, contentDescription = title)
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (showTitlePlaceholder) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(4.dp),
                )
            }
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
        selected -> border(3.dp, MaterialTheme.colorScheme.primary, shape)
        outlineOnCovers -> border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
        else -> this
    }
