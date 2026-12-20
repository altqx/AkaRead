package eu.kanade.tachiyomi.presentation.manga

import android.content.res.Configuration
import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.MangaCover
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import java.util.Locale

@Composable
fun MangaDetailsHeader(
    state: MangaDetailsHeaderUiState,
    modifier: Modifier = Modifier,
    scrollOffsetPx: Float = 0f,
    collapsedProgress: Float = 0f,
    descriptionExpanded: Boolean = false,
    topPadding: Dp = 16.dp,
    showBackdrop: Boolean = true,
    backgroundColor: Color? = null,
    coverMenuConfig: MangaCoverMenuConfig = MangaCoverMenuConfig(),
    textMenuConfig: MangaTextMenuConfig = MangaTextMenuConfig(),
    tagMenuConfig: MangaTagMenuConfig = MangaTagMenuConfig(),
    onCoverClick: () -> Unit = {},
    onCoverMenuAction: ((CoverMenuAction) -> Unit)? = null,
    onTextMenuAction: ((String, TextMenuAction) -> Unit)? = null,
    onToggleDescription: (() -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
    onTagAction: ((String, TagMenuAction) -> Unit)? = null,
) {
    MangaDetailsHeader(
        coverModel = state.coverModel,
        backdropModel = state.backdropModel,
        title = state.title,
        author = state.author,
        artist = state.artist,
        sourceText = state.sourceText,
        statusText = state.statusText,
        description = state.description,
        descriptionLabel = state.descriptionLabel,
        genres = state.genres,
        accentColor = state.accentColor,
        modifier = modifier,
        scrollOffsetPx = scrollOffsetPx,
        collapsedProgress = collapsedProgress,
        descriptionExpanded = descriptionExpanded,
        topPadding = topPadding,
        showBackdrop = showBackdrop,
        backgroundColor = backgroundColor,
        coverMenuConfig = coverMenuConfig,
        textMenuConfig = textMenuConfig,
        tagMenuConfig = tagMenuConfig,
        onCoverClick = onCoverClick,
        onCoverMenuAction = onCoverMenuAction,
        onTextMenuAction = onTextMenuAction,
        onToggleDescription = onToggleDescription,
        onTagClick = onTagClick,
        onTagAction = onTagAction,
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun MangaDetailsHeader(
    coverModel: Any?,
    title: String,
    modifier: Modifier = Modifier,
    backdropModel: Any? = coverModel,
    author: String? = null,
    artist: String? = null,
    sourceText: String? = null,
    statusText: String? = null,
    description: String? = null,
    descriptionLabel: String? = null,
    genres: List<String> = emptyList(),
    accentColor: Color? = null,
    scrollOffsetPx: Float = 0f,
    collapsedProgress: Float = 0f,
    descriptionExpanded: Boolean = false,
    topPadding: Dp = 16.dp,
    showBackdrop: Boolean = true,
    backgroundColor: Color? = null,
    coverMenuConfig: MangaCoverMenuConfig = MangaCoverMenuConfig(),
    textMenuConfig: MangaTextMenuConfig = MangaTextMenuConfig(),
    tagMenuConfig: MangaTagMenuConfig = MangaTagMenuConfig(),
    onCoverClick: () -> Unit = {},
    onCoverMenuAction: ((CoverMenuAction) -> Unit)? = null,
    onTextMenuAction: ((String, TextMenuAction) -> Unit)? = null,
    onToggleDescription: (() -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
    onTagAction: ((String, TagMenuAction) -> Unit)? = null,
) {
    val background = backgroundColor ?: MaterialTheme.colorScheme.background
    val haptic = LocalHapticFeedback.current
    val trimmedAuthor = author?.trim()?.takeIf { it.isNotEmpty() }
    val trimmedArtist = artist?.trim()?.takeIf { it.isNotEmpty() && it != trimmedAuthor }
    val titleColor =
        MaterialTheme.colorScheme.onBackground
            .hueShiftedToAccent(accentColor)
            .copy(alpha = 1f - collapsedProgress.coerceIn(0f, 1f))
    val secondaryColor =
        MaterialTheme.colorScheme.onSurfaceVariant.hueShiftedToAccent(accentColor)
    var descriptionOverflows by remember(description) { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        if (showBackdrop) {
            MangaDetailsBackdrop(
                model = backdropModel,
                height = topPadding + 220.dp,
                scrollOffsetPx = scrollOffsetPx,
                backgroundColor = background,
            )
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.height(topPadding))
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
            ) {
                var coverMenuExpanded by remember { mutableStateOf(false) }
                Box {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        tonalElevation = 2.dp,
                        shadowElevation = 4.dp,
                        modifier =
                            Modifier
                                .width(114.dp)
                                .aspectRatio(0.68f),
                    ) {
                        MangaCover(
                            model = coverModel,
                            modifier =
                                Modifier
                                    .clip(MaterialTheme.shapes.medium)
                                    .combinedClickable(
                                        onClick = onCoverClick,
                                        onLongClick =
                                            if (onCoverMenuAction != null) {
                                                {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    coverMenuExpanded = true
                                                }
                                            } else {
                                                null
                                            },
                                    ),
                            contentDescription = stringResource(R.string.cover_of_image),
                        )
                    }
                    if (onCoverMenuAction != null) {
                        DropdownMenu(
                            expanded = coverMenuExpanded,
                            onDismissRequest = { coverMenuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(android.R.string.copy)) },
                                leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                                onClick = {
                                    coverMenuExpanded = false
                                    onCoverMenuAction(CoverMenuAction.COPY)
                                },
                            )
                            if (coverMenuConfig.canPaste) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(android.R.string.paste)) },
                                    leadingIcon = { Icon(Icons.Filled.ContentPaste, contentDescription = null) },
                                    onClick = {
                                        coverMenuExpanded = false
                                        onCoverMenuAction(CoverMenuAction.PASTE)
                                    },
                                )
                            }
                            if (coverMenuConfig.canEdit) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.edit)) },
                                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                    onClick = {
                                        coverMenuExpanded = false
                                        onCoverMenuAction(CoverMenuAction.EDIT)
                                    },
                                )
                            }
                        }
                    }
                }
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(start = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    MangaContextText(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = titleColor,
                        maxLines = 4,
                        textMenuConfig = textMenuConfig,
                        onTextMenuAction = onTextMenuAction,
                    )
                    if (trimmedAuthor != null) {
                        MangaContextText(
                            text = trimmedAuthor,
                            style = MaterialTheme.typography.labelLarge,
                            color = secondaryColor,
                            maxLines = 2,
                            textMenuConfig = textMenuConfig,
                            onTextMenuAction = onTextMenuAction,
                        )
                    }
                    if (trimmedArtist != null) {
                        MangaContextText(
                            text = trimmedArtist,
                            style = MaterialTheme.typography.labelLarge,
                            color = secondaryColor,
                            maxLines = 2,
                            textMenuConfig = textMenuConfig,
                            onTextMenuAction = onTextMenuAction,
                        )
                    }
                    val metaLine =
                        listOfNotNull(
                            statusText?.takeIf { it.isNotBlank() },
                            sourceText?.takeIf { it.isNotBlank() },
                        ).joinToString(" • ")
                    if (metaLine.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (!description.isNullOrBlank()) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .animateContentSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = descriptionLabel ?: stringResource(R.string.description),
                        style = MaterialTheme.typography.titleSmall,
                        color =
                            MaterialTheme.colorScheme.onSurface.hueShiftedToAccent(accentColor),
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color =
                            MaterialTheme.colorScheme.onSurface.hueShiftedToAccent(accentColor),
                        maxLines = if (descriptionExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result ->
                            if (!descriptionExpanded) {
                                descriptionOverflows = result.hasVisualOverflow
                            }
                        },
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    if (onToggleDescription != null && (descriptionExpanded || descriptionOverflows)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = onToggleDescription) {
                                Icon(
                                    imageVector =
                                        if (descriptionExpanded) {
                                            Icons.Filled.KeyboardArrowUp
                                        } else {
                                            Icons.Filled.KeyboardArrowDown
                                        },
                                    contentDescription = null,
                                )
                                Text(
                                    text =
                                        stringResource(
                                            if (descriptionExpanded) R.string.less else R.string.more,
                                        ),
                                )
                            }
                        }
                    }
                }
            }
            if (genres.isNotEmpty()) {
                val libraryLower = stringResource(R.string.library).lowercase(Locale.getDefault())
                FlowRow(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    genres.forEach { genre ->
                        var tagMenuExpanded by remember(genre) { mutableStateOf(false) }
                        Box {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier =
                                    when {
                                        onTagAction != null -> {
                                            Modifier
                                                .clip(CircleShape)
                                                .combinedClickable(
                                                    onClick = { tagMenuExpanded = true },
                                                    onLongClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        tagMenuExpanded = true
                                                    },
                                                )
                                        }
                                        onTagClick != null -> {
                                            Modifier
                                                .clip(CircleShape)
                                                .combinedClickable(onClick = { onTagClick(genre) })
                                        }
                                        else -> Modifier
                                    },
                            ) {
                                Text(
                                    text = genre,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                            if (onTagAction != null) {
                                DropdownMenu(
                                    expanded = tagMenuExpanded,
                                    onDismissRequest = { tagMenuExpanded = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.copy_value)) },
                                        leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                                        onClick = {
                                            tagMenuExpanded = false
                                            onTagAction(genre, TagMenuAction.COPY)
                                        },
                                    )
                                    if (tagMenuConfig.canSearchLocal) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.search_, libraryLower)) },
                                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                            onClick = {
                                                tagMenuExpanded = false
                                                onTagAction(genre, TagMenuAction.SEARCH_LOCAL)
                                            },
                                        )
                                    }
                                    if (tagMenuConfig.canSearchSource && !tagMenuConfig.sourceName.isNullOrBlank()) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.search_, tagMenuConfig.sourceName)) },
                                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                            onClick = {
                                                tagMenuExpanded = false
                                                onTagAction(genre, TagMenuAction.SEARCH_SOURCE)
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.label_global_search)) },
                                        leadingIcon = { Icon(Icons.Filled.OpenInNew, contentDescription = null) },
                                        onClick = {
                                            tagMenuExpanded = false
                                            onTagAction(genre, TagMenuAction.SEARCH_GLOBAL)
                                        },
                                    )
                                    if (genres.size > 1) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.select_all)) },
                                            leadingIcon = { Icon(Icons.Filled.SelectAll, contentDescription = null) },
                                            onClick = {
                                                tagMenuExpanded = false
                                                onTagAction(genre, TagMenuAction.SELECT_ALL)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MangaDetailsBackdrop(
    model: Any?,
    height: Dp,
    scrollOffsetPx: Float,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
) {
    val backdropAlpha = (0.32f * (1f - (scrollOffsetPx / 600f).coerceIn(0f, 1f))).coerceAtLeast(0f)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .clipToBounds(),
    ) {
        if (model != null && backdropAlpha > 0f) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(height)
                        .graphicsLayer {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                renderEffect =
                                    BlurEffect(
                                        radiusX = 28f,
                                        radiusY = 28f,
                                        edgeTreatment = TileMode.Clamp,
                                    )
                            }
                            alpha = backdropAlpha
                            translationY = -scrollOffsetPx * 0.25f
                        },
            )
        }
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .background(
                        Brush.verticalGradient(
                            colorStops =
                                arrayOf(
                                    0f to backgroundColor.copy(alpha = 0.25f),
                                    0.55f to backgroundColor.copy(alpha = 0.55f),
                                    1f to backgroundColor,
                                ),
                        ),
                    ),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MangaContextText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    maxLines: Int,
    textMenuConfig: MangaTextMenuConfig,
    onTextMenuAction: ((String, TextMenuAction) -> Unit)?,
) {
    val haptic = LocalHapticFeedback.current
    val libraryLower = stringResource(R.string.library).lowercase(Locale.getDefault())
    var menuExpanded by remember(text) { mutableStateOf(false) }

    Box {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier =
                if (onTextMenuAction != null) {
                    Modifier.combinedClickable(
                        onClick = {},
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuExpanded = true
                        },
                    )
                } else {
                    Modifier
                },
        )
        if (onTextMenuAction != null) {
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.copy_value)) },
                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onTextMenuAction(text, TextMenuAction.COPY)
                    },
                )
                if (textMenuConfig.canSearchLocal) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.search_, libraryLower)) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onTextMenuAction(text, TextMenuAction.SEARCH_LOCAL)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.label_global_search)) },
                    leadingIcon = { Icon(Icons.Filled.OpenInNew, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onTextMenuAction(text, TextMenuAction.SEARCH_GLOBAL)
                    },
                )
            }
        }
    }
}

@Preview(name = "MangaDetailsHeader", showBackground = true)
@Composable
private fun MangaDetailsHeaderPreview() {
    AppComposeTheme {
        MangaDetailsHeader(
            coverModel = null,
            backdropModel = null,
            title = "Example Series",
            author = "Author Name",
            artist = "Artist Name",
            sourceText = "Example Source (EN)",
            statusText = "Ongoing",
            description = "A long series description used for preview purposes.",
            genres = listOf("Action", "Drama", "Fantasy"),
            accentColor = Color(0xFF8E24AA),
            onToggleDescription = {},
        )
    }
}

@Preview(name = "MangaDetailsHeader (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun MangaDetailsHeaderNightPreview() {
    AppComposeTheme {
        MangaDetailsHeader(
            coverModel = null,
            backdropModel = null,
            title = "Example Series",
            author = "Author Name",
            artist = "Artist Name",
            sourceText = "Example Source (EN)",
            statusText = "Ongoing",
            description = "A long series description used for preview purposes.",
            genres = listOf("Action", "Drama", "Fantasy"),
            accentColor = Color(0xFF8E24AA),
            onToggleDescription = {},
        )
    }
}
