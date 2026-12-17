package eu.kanade.tachiyomi.presentation.manga

import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.MangaCover
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MangaDetailsHeader(
    state: MangaDetailsHeaderUiState,
    modifier: Modifier = Modifier,
    scrollOffsetPx: Float = 0f,
    collapsedProgress: Float = 0f,
    descriptionExpanded: Boolean = false,
    topPadding: Dp = 16.dp,
    onCoverClick: () -> Unit = {},
    onToggleDescription: (() -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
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
        onCoverClick = onCoverClick,
        onToggleDescription = onToggleDescription,
        onTagClick = onTagClick,
    )
}

@OptIn(ExperimentalLayoutApi::class)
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
    onCoverClick: () -> Unit = {},
    onToggleDescription: (() -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
) {
    val background = MaterialTheme.colorScheme.background
    val backdropLayer =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Modifier.graphicsLayer {
                renderEffect = BlurEffect(radiusX = 20f, radiusY = 20f, edgeTreatment = TileMode.Mirror)
                alpha = 0.2f
                translationY = scrollOffsetPx * 0.25f
            }
        } else {
            Modifier.graphicsLayer {
                alpha = 0.2f
                translationY = scrollOffsetPx * 0.25f
            }
        }
    val authorArtist =
        listOfNotNull(
            author?.trim()?.takeIf { it.isNotEmpty() },
            artist?.trim()?.takeIf { it.isNotEmpty() && it != author?.trim() },
        ).joinToString(", ")
    val titleColor =
        MaterialTheme.colorScheme.onBackground
            .hueShiftedToAccent(accentColor)
            .copy(alpha = 1f - collapsedProgress.coerceIn(0f, 1f))
    val secondaryColor =
        MaterialTheme.colorScheme.onSurfaceVariant.hueShiftedToAccent(accentColor)

    Box(modifier = modifier.fillMaxWidth()) {
        MangaCover(
            model = backdropModel,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .then(backdropLayer),
            contentDescription = null,
        )
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, background),
                        ),
                    ),
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.height(topPadding))
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
            ) {
                MangaCover(
                    model = coverModel,
                    modifier =
                        Modifier
                            .width(110.dp)
                            .aspectRatio(0.72f)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { onCoverClick() },
                    contentDescription = stringResource(R.string.cover_of_image),
                )
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(start = 12.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = titleColor,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (authorArtist.isNotBlank()) {
                        Text(
                            text = authorArtist,
                            style = MaterialTheme.typography.labelLarge,
                            color = secondaryColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!statusText.isNullOrBlank()) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!sourceText.isNullOrBlank()) {
                        Text(
                            text = sourceText,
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
                            .padding(horizontal = 16.dp, vertical = 8.dp),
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
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    if (onToggleDescription != null) {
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
                FlowRow(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    genres.forEach { genre ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier =
                                if (onTagClick != null) {
                                    Modifier.clickable { onTagClick.invoke(genre) }
                                } else {
                                    Modifier
                                },
                        ) {
                            Text(
                                text = genre,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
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
