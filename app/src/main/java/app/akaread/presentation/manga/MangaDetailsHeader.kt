package app.akaread.presentation.manga

import android.content.res.Configuration
import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.rounded.Star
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import app.akaread.R
import app.akaread.presentation.core.components.AkaDropdownMenu
import app.akaread.presentation.core.components.AkaDropdownMenuItem
import app.akaread.presentation.core.components.MangaCover
import app.akaread.ui.navigation.CoverTransitionOrigin
import app.akaread.ui.navigation.SeriesCoverSharedKey
import app.akaread.util.compose.AppComposeTheme
import java.util.Locale

private val CoverShape = RoundedCornerShape(12.dp)
private val GenreChipShape = RoundedCornerShape(16.dp)

@Composable
fun MangaDetailsHeader(
    state: MangaDetailsHeaderUiState,
    modifier: Modifier = Modifier,
    scrollOffsetPx: Float = 0f,
    collapsedProgress: Float = 0f,
    scrollOffsetProvider: () -> Float = { scrollOffsetPx },
    collapsedProgressProvider: () -> Float = { collapsedProgress },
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
    onSourceClick: (() -> Unit)? = null,
    onToggleDescription: (() -> Unit)? = null,
    onDescriptionLinkClick: ((String) -> Unit)? = null,
    onExternalLinkClick: ((String) -> Unit)? = null,
    onEditNotesClick: (() -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
    onTagAction: ((String, TagMenuAction) -> Unit)? = null,
    onScheduleClick: (() -> Unit)? = null,
    actionsContent: (@Composable () -> Unit)? = null,
) {
    MangaDetailsHeader(
        coverModel = state.coverModel,
        backdropModel = state.backdropModel,
        bannerModel = state.bannerModel,
        title = state.title,
        author = state.author,
        artist = state.artist,
        sourceText = state.sourceText,
        statusText = state.statusText,
        nextUpdateText = state.nextUpdateText,
        ratingText = state.ratingText,
        contentRatingLabel = state.contentRatingLabel,
        contentRatingSeverity = state.contentRatingSeverity,
        languageBadgeText = state.languageBadgeText,
        statsText = state.statsText,
        description = state.description,
        descriptionRaw = state.descriptionRaw,
        renderDescriptionImages = state.renderDescriptionImages,
        descriptionLabel = state.descriptionLabel,
        notes = state.notes,
        altTitles = state.altTitles,
        extraInfo = state.extraInfo,
        externalLinks = state.externalLinks,
        genres = state.genres,
        accentColor = state.accentColor,
        modifier = modifier,
        scrollOffsetPx = scrollOffsetPx,
        collapsedProgress = collapsedProgress,
        scrollOffsetProvider = scrollOffsetProvider,
        collapsedProgressProvider = collapsedProgressProvider,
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
        onSourceClick = onSourceClick,
        onToggleDescription = onToggleDescription,
        onDescriptionLinkClick = onDescriptionLinkClick,
        onExternalLinkClick = onExternalLinkClick,
        onEditNotesClick = onEditNotesClick,
        onTagClick = onTagClick,
        onTagAction = onTagAction,
        onScheduleClick = onScheduleClick,
        actionsContent = actionsContent,
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun MangaDetailsHeader(
    coverModel: Any?,
    title: String,
    modifier: Modifier = Modifier,
    backdropModel: Any? = coverModel,
    bannerModel: Any? = null,
    author: String? = null,
    artist: String? = null,
    sourceText: String? = null,
    statusText: String? = null,
    nextUpdateText: String? = null,
    ratingText: String? = null,
    contentRatingLabel: String? = null,
    contentRatingSeverity: ContentRatingSeverity = ContentRatingSeverity.None,
    languageBadgeText: String? = null,
    statsText: String? = null,
    description: String? = null,
    descriptionRaw: String? = null,
    renderDescriptionImages: Boolean = true,
    descriptionLabel: String? = null,
    notes: String = "",
    altTitles: List<String> = emptyList(),
    extraInfo: List<Pair<String, String>> = emptyList(),
    externalLinks: List<Pair<String, String>> = emptyList(),
    genres: List<String> = emptyList(),
    accentColor: Color? = null,
    scrollOffsetPx: Float = 0f,
    collapsedProgress: Float = 0f,
    scrollOffsetProvider: () -> Float = { scrollOffsetPx },
    collapsedProgressProvider: () -> Float = { collapsedProgress },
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
    onSourceClick: (() -> Unit)? = null,
    onToggleDescription: (() -> Unit)? = null,
    onDescriptionLinkClick: ((String) -> Unit)? = null,
    onExternalLinkClick: ((String) -> Unit)? = null,
    onEditNotesClick: (() -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
    onTagAction: ((String, TagMenuAction) -> Unit)? = null,
    onScheduleClick: (() -> Unit)? = null,
    actionsContent: (@Composable () -> Unit)? = null,
) {
    val background = backgroundColor ?: MaterialTheme.colorScheme.background
    val accent = accentColor ?: MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val uriHandler = LocalUriHandler.current
    val libraryLower = stringResource(R.string.library).lowercase(Locale.getDefault())
    val trimmedAuthor = author?.trim()?.takeIf { it.isNotEmpty() }
    val trimmedArtist = artist?.trim()?.takeIf { it.isNotEmpty() && it != trimmedAuthor }
    val titleColor = MaterialTheme.colorScheme.onBackground.hueShiftedToAccent(accentColor)
    val sectionTitleColor =
        MaterialTheme.colorScheme.onSurface.hueShiftedToAccent(accentColor)
    val secondaryColor =
        MaterialTheme.colorScheme.onSurfaceVariant.hueShiftedToAccent(accentColor)
    val openDescriptionUrl: (String) -> Unit =
        remember(onDescriptionLinkClick, uriHandler) {
            { url: String ->
                if (onDescriptionLinkClick != null) {
                    onDescriptionLinkClick(url)
                } else {
                    runCatching { uriHandler.openUri(url) }
                }
            }
        }
    val effectiveRawDescription = descriptionRaw?.takeIf { it.isNotBlank() } ?: description?.takeIf { it.isNotBlank() }
    val parsedDescription =
        remember(effectiveRawDescription) {
            effectiveRawDescription?.let(DescriptionMarkdownParser::parse).orEmpty()
        }
    val collapsedDescriptionText =
        remember(description, descriptionRaw) {
            val raw = description.orEmpty()
            if (descriptionRaw != null || raw.isBlank()) {
                raw
            } else {
                DescriptionMarkdownParser.toPlainText(raw).ifEmpty { raw }
            }
        }
    val descriptionHasRichContent =
        remember(parsedDescription) {
            DescriptionMarkdownParser.hasRichBlocks(parsedDescription)
        }
    val descriptionMenuText =
        remember(collapsedDescriptionText, effectiveRawDescription) {
            if (effectiveRawDescription != null) {
                DescriptionMarkdownParser.toPlainText(effectiveRawDescription).ifEmpty { collapsedDescriptionText }
            } else {
                collapsedDescriptionText
            }
        }
    var descriptionOverflows by remember(description, descriptionRaw) { mutableStateOf(false) }
    var descriptionMenuExpanded by remember(descriptionMenuText) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (descriptionExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "descriptionChevronRotation",
    )

    Box(modifier = modifier.fillMaxWidth()) {
        if (showBackdrop) {
            MangaDetailsBackdrop(
                model = backdropModel,
                height = topPadding + 240.dp,
                scrollOffsetProvider = scrollOffsetProvider,
                backgroundColor = background,
                bannerModel = bannerModel,
                accentColor = accentColor,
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
                        shape = CoverShape,
                        tonalElevation = 2.dp,
                        shadowElevation = 4.dp,
                        modifier =
                            Modifier
                                .width(104.dp)
                                .aspectRatio(0.67f),
                    ) {
                        val sharedCoverKey =
                            (coverModel as? app.akaread.data.database.models.Manga)?.id?.let { seriesId ->
                                SeriesCoverSharedKey(seriesId, CoverTransitionOrigin.Library)
                            }
                        MangaCover(
                            model = coverModel,
                            sharedElementKey = sharedCoverKey,
                            sharedClipShape = CoverShape,
                            modifier =
                                Modifier
                                    .clip(CoverShape)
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
                        AkaDropdownMenu(
                            expanded = coverMenuExpanded,
                            onDismissRequest = { coverMenuExpanded = false },
                        ) {
                            AkaDropdownMenuItem(
                                text = stringResource(android.R.string.copy),
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                onClick = {
                                    coverMenuExpanded = false
                                    onCoverMenuAction(CoverMenuAction.COPY)
                                },
                            )
                            if (coverMenuConfig.canPaste) {
                                AkaDropdownMenuItem(
                                    text = stringResource(android.R.string.paste),
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.ContentPaste,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
                                    onClick = {
                                        coverMenuExpanded = false
                                        onCoverMenuAction(CoverMenuAction.PASTE)
                                    },
                                )
                            }
                            if (coverMenuConfig.canEdit) {
                                AkaDropdownMenuItem(
                                    text = stringResource(R.string.edit),
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.Edit,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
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
                        style =
                            MaterialTheme.typography.titleLarge.copy(
                                fontSize = 20.sp,
                                lineHeight = 25.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        color = titleColor,
                        maxLines = 4,
                        textMenuConfig = textMenuConfig,
                        modifier =
                            Modifier.graphicsLayer {
                                alpha = 1f - collapsedProgressProvider().coerceIn(0f, 1f)
                            },
                        onClick = onTextMenuAction?.let { handler -> { handler(title, TextMenuAction.COPY) } },
                        onTextMenuAction = onTextMenuAction,
                    )
                    if (trimmedAuthor != null) {
                        MangaContextText(
                            text = trimmedAuthor,
                            style = MaterialTheme.typography.labelLarge,
                            color = secondaryColor,
                            maxLines = 2,
                            textMenuConfig = textMenuConfig,
                            onClick =
                                onTextMenuAction?.let { handler ->
                                    {
                                        handler(
                                            trimmedAuthor,
                                            if (textMenuConfig.canSearchLocal) {
                                                TextMenuAction.SEARCH_LOCAL
                                            } else {
                                                TextMenuAction.SEARCH_GLOBAL
                                            },
                                        )
                                    }
                                },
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
                            onClick =
                                onTextMenuAction?.let { handler ->
                                    {
                                        handler(
                                            trimmedArtist,
                                            if (textMenuConfig.canSearchLocal) {
                                                TextMenuAction.SEARCH_LOCAL
                                            } else {
                                                TextMenuAction.SEARCH_GLOBAL
                                            },
                                        )
                                    }
                                },
                            onTextMenuAction = onTextMenuAction,
                        )
                    }
                    if (!statusText.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!sourceText.isNullOrBlank()) {
                        MangaContextText(
                            text = sourceText,
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryColor,
                            maxLines = 2,
                            textMenuConfig = textMenuConfig,
                            onClick =
                                onSourceClick
                                    ?: onTextMenuAction?.let { handler ->
                                        {
                                            handler(
                                                sourceText,
                                                if (textMenuConfig.canSearchLocal) {
                                                    TextMenuAction.SEARCH_LOCAL
                                                } else {
                                                    TextMenuAction.SEARCH_GLOBAL
                                                },
                                            )
                                        }
                                    },
                            onTextMenuAction = onTextMenuAction,
                        )
                    }
                    if (!nextUpdateText.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .then(
                                        if (onScheduleClick != null) {
                                            Modifier.clickable(onClick = onScheduleClick)
                                        } else {
                                            Modifier
                                        },
                                    ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Event,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = nextUpdateText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = sectionTitleColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (!ratingText.isNullOrBlank() || !contentRatingLabel.isNullOrBlank() || !languageBadgeText.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (!ratingText.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border =
                                        BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                        ),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = ratingText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = sectionTitleColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            if (!contentRatingLabel.isNullOrBlank()) {
                                val (pillContainer, pillContent) =
                                    when (contentRatingSeverity) {
                                        ContentRatingSeverity.Suggestive ->
                                            MaterialTheme.colorScheme.tertiaryContainer to
                                                MaterialTheme.colorScheme.onTertiaryContainer
                                        ContentRatingSeverity.Mature,
                                        ContentRatingSeverity.Explicit,
                                        ->
                                            MaterialTheme.colorScheme.errorContainer to
                                                MaterialTheme.colorScheme.onErrorContainer
                                        ContentRatingSeverity.None ->
                                            MaterialTheme.colorScheme.surfaceContainerHigh to
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = pillContainer,
                                ) {
                                    Text(
                                        text = contentRatingLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                        color = pillContent,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            if (!languageBadgeText.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border =
                                        BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                        ),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Translate,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = languageBadgeText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = sectionTitleColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (!statsText.isNullOrBlank()) {
                        Text(
                            text = statsText,
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (actionsContent != null) {
                actionsContent()
            }

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            ) {
                val showDescription = !effectiveRawDescription.isNullOrBlank()
                if (showDescription) {
                    val canOpenDescriptionMenu = onTextMenuAction != null && descriptionMenuText.isNotBlank()
                    val descriptionModifier =
                        if (descriptionExpanded) {
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = onToggleDescription != null) {
                                    onToggleDescription?.invoke()
                                }.padding(horizontal = 16.dp, vertical = 6.dp)
                        } else {
                            Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    enabled = onToggleDescription != null || canOpenDescriptionMenu,
                                    onClick = { onToggleDescription?.invoke() },
                                    onLongClick =
                                        if (canOpenDescriptionMenu) {
                                            {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                descriptionMenuExpanded = true
                                            }
                                        } else {
                                            null
                                        },
                                ).padding(horizontal = 16.dp, vertical = 6.dp)
                        }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = descriptionModifier) {
                            Text(
                                text = descriptionLabel ?: stringResource(R.string.description),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = sectionTitleColor,
                                modifier =
                                    if (descriptionExpanded && canOpenDescriptionMenu) {
                                        Modifier.combinedClickable(
                                            onClick = { onToggleDescription?.invoke() },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                descriptionMenuExpanded = true
                                            },
                                        )
                                    } else {
                                        Modifier
                                    },
                            )
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                            ) {
                                if (descriptionExpanded) {
                                    SelectionContainer {
                                        if (parsedDescription.isNotEmpty()) {
                                            MangaDescriptionMarkdown(
                                                blocks = parsedDescription,
                                                textColor = secondaryColor,
                                                titleColor = sectionTitleColor,
                                                linkColor = accent,
                                                renderImages = renderDescriptionImages,
                                                onOpenUrl = openDescriptionUrl,
                                            )
                                        } else {
                                            Text(
                                                text = collapsedDescriptionText,
                                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                                                color = secondaryColor,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    }
                                } else {
                                    Text(
                                        text = collapsedDescriptionText,
                                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                                        color = secondaryColor,
                                        maxLines = 3,
                                        overflow = TextOverflow.Clip,
                                        onTextLayout = { result ->
                                            descriptionOverflows = result.hasVisualOverflow
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (onToggleDescription != null && (descriptionOverflows || descriptionHasRichContent)) {
                                        Row(
                                            modifier = Modifier.align(Alignment.BottomEnd),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier =
                                                    Modifier
                                                        .width(48.dp)
                                                        .height(20.dp)
                                                        .background(
                                                            Brush.horizontalGradient(
                                                                colors = listOf(Color.Transparent, background),
                                                            ),
                                                        ),
                                            )
                                            Row(
                                                modifier =
                                                    Modifier
                                                        .background(background)
                                                        .padding(start = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.more),
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                    color = accent,
                                                )
                                                Icon(
                                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                                    contentDescription = null,
                                                    tint = accent,
                                                    modifier =
                                                        Modifier
                                                            .size(18.dp)
                                                            .graphicsLayer { rotationZ = chevronRotation },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (canOpenDescriptionMenu) {
                            AkaDropdownMenu(
                                expanded = descriptionMenuExpanded,
                                onDismissRequest = { descriptionMenuExpanded = false },
                            ) {
                                AkaDropdownMenuItem(
                                    text = stringResource(R.string.copy_value),
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
                                    onClick = {
                                        descriptionMenuExpanded = false
                                        onTextMenuAction?.invoke(descriptionMenuText, TextMenuAction.COPY)
                                    },
                                )
                                if (textMenuConfig.canSearchLocal) {
                                    AkaDropdownMenuItem(
                                        text = stringResource(R.string.search_, libraryLower),
                                        leadingIcon = {
                                            Icon(
                                                Icons.Filled.Search,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        },
                                        onClick = {
                                            descriptionMenuExpanded = false
                                            onTextMenuAction?.invoke(descriptionMenuText, TextMenuAction.SEARCH_LOCAL)
                                        },
                                    )
                                }
                                AkaDropdownMenuItem(
                                    text = stringResource(R.string.label_global_search),
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
                                    onClick = {
                                        descriptionMenuExpanded = false
                                        onTextMenuAction?.invoke(descriptionMenuText, TextMenuAction.SEARCH_GLOBAL)
                                    },
                                )
                            }
                        }
                    }
                }

                if (notes.isNotBlank()) {
                    val parsedNotes = remember(notes) { DescriptionMarkdownParser.parse(notes) }
                    MangaNotesCard(
                        notes = notes,
                        parsedNotes = parsedNotes,
                        titleColor = sectionTitleColor,
                        textColor = secondaryColor,
                        accentColor = accent,
                        renderImages = renderDescriptionImages,
                        onOpenUrl = openDescriptionUrl,
                        onEditClick = onEditNotesClick,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(top = 8.dp, bottom = 4.dp),
                    )
                }

                if (genres.isNotEmpty()) {
                    if (descriptionExpanded) {
                        FlowRow(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 8.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            genres.forEach { genre ->
                                GenreChip(
                                    genre = genre,
                                    genresCount = genres.size,
                                    libraryLower = libraryLower,
                                    tagMenuConfig = tagMenuConfig,
                                    onTagClick = onTagClick,
                                    onTagAction = onTagAction,
                                )
                            }
                        }
                    } else {
                        LazyRow(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 4.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(genres) { genre ->
                                GenreChip(
                                    genre = genre,
                                    genresCount = genres.size,
                                    libraryLower = libraryLower,
                                    tagMenuConfig = tagMenuConfig,
                                    onTagClick = onTagClick,
                                    onTagAction = onTagAction,
                                )
                            }
                        }
                    }
                }

                if (descriptionExpanded && altTitles.isNotEmpty()) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(top = 8.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.alternative_titles),
                            style = MaterialTheme.typography.labelMedium,
                            color = secondaryColor,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            altTitles.forEach { altTitle ->
                                TextMenuChip(
                                    displayText = altTitle,
                                    menuText = altTitle,
                                    libraryLower = libraryLower,
                                    textMenuConfig = textMenuConfig,
                                    onTextMenuAction = onTextMenuAction,
                                )
                            }
                        }
                    }
                }

                if (extraInfo.isNotEmpty()) {
                    if (descriptionExpanded) {
                        FlowRow(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 8.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            extraInfo.forEach { (key, value) ->
                                ExtraInfoChip(
                                    infoKey = key,
                                    infoValue = value,
                                    titleColor = sectionTitleColor,
                                    libraryLower = libraryLower,
                                    textMenuConfig = textMenuConfig,
                                    onTextMenuAction = onTextMenuAction,
                                )
                            }
                        }
                    } else {
                        LazyRow(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 4.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(extraInfo) { (key, value) ->
                                ExtraInfoChip(
                                    infoKey = key,
                                    infoValue = value,
                                    titleColor = sectionTitleColor,
                                    libraryLower = libraryLower,
                                    textMenuConfig = textMenuConfig,
                                    onTextMenuAction = onTextMenuAction,
                                )
                            }
                        }
                    }
                }

                if (externalLinks.isNotEmpty()) {
                    val openExternalUrl: (String) -> Unit = onExternalLinkClick ?: openDescriptionUrl
                    if (descriptionExpanded) {
                        FlowRow(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 8.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            externalLinks.forEach { (name, url) ->
                                ExternalLinkChip(
                                    name = name,
                                    accentColor = accent,
                                    onClick = { openExternalUrl(url) },
                                )
                            }
                        }
                    } else {
                        LazyRow(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 4.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(externalLinks) { (name, url) ->
                                ExternalLinkChip(
                                    name = name,
                                    accentColor = accent,
                                    onClick = { openExternalUrl(url) },
                                )
                            }
                        }
                    }
                }

                val showLessButton = descriptionExpanded && onToggleDescription != null
                val hasExpandableMetadata = altTitles.isNotEmpty() || extraInfo.size > 2 || externalLinks.size > 2
                val showGenresMoreButton =
                    !descriptionExpanded &&
                        !descriptionOverflows &&
                        !descriptionHasRichContent &&
                        (genres.size > 4 || hasExpandableMetadata) &&
                        onToggleDescription != null
                if (showLessButton || showGenresMoreButton) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Row(
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onToggleDescription?.invoke() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(if (descriptionExpanded) R.string.less else R.string.more),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = accent,
                            )
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = null,
                                tint = accent,
                                modifier =
                                    Modifier
                                        .size(18.dp)
                                        .graphicsLayer { rotationZ = chevronRotation },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaNotesCard(
    notes: String,
    parsedNotes: List<DescriptionBlock>,
    titleColor: Color,
    textColor: Color,
    accentColor: Color,
    renderImages: Boolean,
    onOpenUrl: (String) -> Unit,
    onEditClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.EditNote,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.notes),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = titleColor,
                    )
                }
                if (onEditClick != null) {
                    IconButton(
                        onClick = onEditClick,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.action_edit_notes),
                            tint = accentColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            SelectionContainer {
                if (parsedNotes.isNotEmpty()) {
                    MangaDescriptionMarkdown(
                        blocks = parsedNotes,
                        textColor = textColor,
                        titleColor = titleColor,
                        linkColor = accentColor,
                        renderImages = renderImages,
                        onOpenUrl = onOpenUrl,
                    )
                } else {
                    Text(
                        text = notes,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                        color = textColor,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GenreChip(
    genre: String,
    genresCount: Int,
    libraryLower: String,
    tagMenuConfig: MangaTagMenuConfig,
    onTagClick: ((String) -> Unit)?,
    onTagAction: ((String, TagMenuAction) -> Unit)?,
) {
    val haptic = LocalHapticFeedback.current
    var tagMenuExpanded by remember(genre) { mutableStateOf(false) }
    Box {
        Surface(
            shape = GenreChipShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier =
                when {
                    onTagAction != null -> {
                        Modifier
                            .clip(GenreChipShape)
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
                            .clip(GenreChipShape)
                            .combinedClickable(onClick = { onTagClick(genre) })
                    }
                    else -> Modifier
                },
        ) {
            Text(
                text = genre,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        if (onTagAction != null) {
            AkaDropdownMenu(
                expanded = tagMenuExpanded,
                onDismissRequest = { tagMenuExpanded = false },
            ) {
                AkaDropdownMenuItem(
                    text = stringResource(R.string.copy_value),
                    leadingIcon = {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = {
                        tagMenuExpanded = false
                        onTagAction(genre, TagMenuAction.COPY)
                    },
                )
                if (tagMenuConfig.canSearchLocal) {
                    AkaDropdownMenuItem(
                        text = stringResource(R.string.search_, libraryLower),
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        onClick = {
                            tagMenuExpanded = false
                            onTagAction(genre, TagMenuAction.SEARCH_LOCAL)
                        },
                    )
                }
                if (tagMenuConfig.canSearchSource && !tagMenuConfig.sourceName.isNullOrBlank()) {
                    AkaDropdownMenuItem(
                        text = stringResource(R.string.search_, tagMenuConfig.sourceName),
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        onClick = {
                            tagMenuExpanded = false
                            onTagAction(genre, TagMenuAction.SEARCH_SOURCE)
                        },
                    )
                }
                AkaDropdownMenuItem(
                    text = stringResource(R.string.label_global_search),
                    leadingIcon = {
                        Icon(
                            Icons.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = {
                        tagMenuExpanded = false
                        onTagAction(genre, TagMenuAction.SEARCH_GLOBAL)
                    },
                )
                if (genresCount > 1) {
                    AkaDropdownMenuItem(
                        text = stringResource(R.string.select_all),
                        leadingIcon = {
                            Icon(
                                Icons.Filled.SelectAll,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TextMenuChip(
    displayText: String,
    menuText: String,
    libraryLower: String,
    textMenuConfig: MangaTextMenuConfig,
    onTextMenuAction: ((String, TextMenuAction) -> Unit)?,
) {
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember(menuText) { mutableStateOf(false) }
    Box {
        Surface(
            shape = GenreChipShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier =
                if (onTextMenuAction != null) {
                    Modifier
                        .clip(GenreChipShape)
                        .combinedClickable(
                            onClick = { menuExpanded = true },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuExpanded = true
                            },
                        )
                } else {
                    Modifier
                },
        ) {
            Text(
                text = displayText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        if (onTextMenuAction != null) {
            AkaDropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                AkaDropdownMenuItem(
                    text = stringResource(R.string.copy_value),
                    leadingIcon = {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onTextMenuAction(menuText, TextMenuAction.COPY)
                    },
                )
                if (textMenuConfig.canSearchLocal) {
                    AkaDropdownMenuItem(
                        text = stringResource(R.string.search_, libraryLower),
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onTextMenuAction(menuText, TextMenuAction.SEARCH_LOCAL)
                        },
                    )
                }
                AkaDropdownMenuItem(
                    text = stringResource(R.string.label_global_search),
                    leadingIcon = {
                        Icon(
                            Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onTextMenuAction(menuText, TextMenuAction.SEARCH_GLOBAL)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExtraInfoChip(
    infoKey: String,
    infoValue: String,
    titleColor: Color,
    libraryLower: String,
    textMenuConfig: MangaTextMenuConfig,
    onTextMenuAction: ((String, TextMenuAction) -> Unit)?,
) {
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember(infoKey, infoValue) { mutableStateOf(false) }
    val label =
        remember(infoKey, infoValue, titleColor) {
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = titleColor)) {
                    append(infoKey)
                    append(": ")
                }
                append(infoValue)
            }
        }
    Box {
        Surface(
            shape = GenreChipShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier =
                if (onTextMenuAction != null) {
                    Modifier
                        .clip(GenreChipShape)
                        .combinedClickable(
                            onClick = { menuExpanded = true },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuExpanded = true
                            },
                        )
                } else {
                    Modifier
                },
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        if (onTextMenuAction != null) {
            AkaDropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                AkaDropdownMenuItem(
                    text = stringResource(R.string.copy_value),
                    leadingIcon = {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onTextMenuAction(infoValue, TextMenuAction.COPY)
                    },
                )
                if (textMenuConfig.canSearchLocal) {
                    AkaDropdownMenuItem(
                        text = stringResource(R.string.search_, libraryLower),
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onTextMenuAction(infoValue, TextMenuAction.SEARCH_LOCAL)
                        },
                    )
                }
                AkaDropdownMenuItem(
                    text = stringResource(R.string.label_global_search),
                    leadingIcon = {
                        Icon(
                            Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onTextMenuAction(infoValue, TextMenuAction.SEARCH_GLOBAL)
                    },
                )
            }
        }
    }
}

@Composable
private fun ExternalLinkChip(
    name: String,
    accentColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = GenreChipShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier =
            Modifier
                .clip(GenreChipShape)
                .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
internal fun MangaDetailsBackdrop(
    model: Any?,
    height: Dp,
    scrollOffsetPx: Float = 0f,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    bannerModel: Any? = null,
    accentColor: Color? = null,
    scrollOffsetProvider: () -> Float = { scrollOffsetPx },
) {
    val context = LocalContext.current
    var bannerFailed by remember(bannerModel) { mutableStateOf(false) }
    val useBanner = bannerModel != null && !bannerFailed
    val bannerRequest =
        remember(context, bannerModel) {
            bannerModel?.let { data ->
                ImageRequest
                    .Builder(context)
                    .data(data)
                    .crossfade(true)
                    .build()
            }
        }
    val backdropRequest =
        remember(context, model) {
            model?.let {
                ImageRequest
                    .Builder(context)
                    .data(it)
                    .size(256)
                    .precision(Precision.INEXACT)
                    .crossfade(false)
                    .build()
            }
        }
    val blurEffect =
        remember {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                BlurEffect(
                    radiusX = 36f,
                    radiusY = 36f,
                    edgeTreatment = TileMode.Clamp,
                )
            } else {
                null
            }
        }
    val accentBrush =
        remember(accentColor) {
            accentColor?.let {
                Brush.verticalGradient(
                    colorStops =
                        arrayOf(
                            0f to it.copy(alpha = 0.14f),
                            0.65f to it.copy(alpha = 0.049f),
                            1f to Color.Transparent,
                        ),
                )
            }
        }
    val backgroundBrush =
        remember(backgroundColor) {
            Brush.verticalGradient(
                colorStops =
                    arrayOf(
                        0f to backgroundColor.copy(alpha = 0.20f),
                        0.5f to backgroundColor.copy(alpha = 0.55f),
                        1f to backgroundColor,
                    ),
            )
        }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .clipToBounds(),
    ) {
        if (useBanner && bannerRequest != null) {
            AsyncImage(
                model = bannerRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { bannerFailed = true },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(height)
                        .graphicsLayer {
                            val offset = scrollOffsetProvider()
                            val scrollFactor = (1f - (offset / 600f).coerceIn(0f, 1f)).coerceAtLeast(0f)
                            alpha = 0.62f * scrollFactor
                            translationY = -offset * 0.25f
                        },
            )
        } else if (backdropRequest != null) {
            AsyncImage(
                model = backdropRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(height)
                        .graphicsLayer {
                            val offset = scrollOffsetProvider()
                            val scrollFactor = (1f - (offset / 600f).coerceIn(0f, 1f)).coerceAtLeast(0f)
                            if (blurEffect != null) {
                                renderEffect = blurEffect
                            }
                            alpha = 0.30f * scrollFactor
                            translationY = -offset * 0.25f
                        },
            )
        }
        if (accentBrush != null) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(height)
                        .graphicsLayer {
                            val offset = scrollOffsetProvider()
                            alpha = (1f - (offset / 600f).coerceIn(0f, 1f)).coerceAtLeast(0f)
                        }.background(accentBrush),
            )
        }
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .background(backgroundBrush),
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
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onTextMenuAction: ((String, TextMenuAction) -> Unit)?,
) {
    val haptic = LocalHapticFeedback.current
    val libraryLower = stringResource(R.string.library).lowercase(Locale.getDefault())
    var menuExpanded by remember(text) { mutableStateOf(false) }

    Box(modifier = modifier) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier =
                if (onClick != null || onTextMenuAction != null) {
                    Modifier.combinedClickable(
                        onClick = { onClick?.invoke() },
                        onLongClick =
                            if (onTextMenuAction != null) {
                                {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    menuExpanded = true
                                }
                            } else {
                                null
                            },
                    )
                } else {
                    Modifier
                },
        )
        if (onTextMenuAction != null) {
            AkaDropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                AkaDropdownMenuItem(
                    text = stringResource(R.string.copy_value),
                    leadingIcon = {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onTextMenuAction(text, TextMenuAction.COPY)
                    },
                )
                if (textMenuConfig.canSearchLocal) {
                    AkaDropdownMenuItem(
                        text = stringResource(R.string.search_, libraryLower),
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onTextMenuAction(text, TextMenuAction.SEARCH_LOCAL)
                        },
                    )
                }
                AkaDropdownMenuItem(
                    text = stringResource(R.string.label_global_search),
                    leadingIcon = {
                        Icon(
                            Icons.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    },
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
            description = "A long series description used for preview purposes that spans multiple lines to show the fade behavior.",
            genres = listOf("Action", "Drama", "Fantasy", "Adventure", "Mystery"),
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
            description = "A long series description used for preview purposes that spans multiple lines to show the fade behavior.",
            genres = listOf("Action", "Drama", "Fantasy", "Adventure", "Mystery"),
            accentColor = Color(0xFF8E24AA),
            onToggleDescription = {},
        )
    }
}
