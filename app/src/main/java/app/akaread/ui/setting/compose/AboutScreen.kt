package app.akaread.ui.setting.compose

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import app.akaread.R
import app.akaread.data.updater.GITHUB_URL
import app.akaread.data.updater.RELEASE_URL

enum class AboutUpdateStatus {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
}

enum class AboutUpdateEvent {
    START_CHECK,
    FOUND_UPDATE,
    NO_UPDATE,
    FAILED,
    RESET,
}

fun nextAboutUpdateStatus(
    current: AboutUpdateStatus,
    event: AboutUpdateEvent,
): AboutUpdateStatus =
    when (event) {
        AboutUpdateEvent.START_CHECK ->
            if (current == AboutUpdateStatus.CHECKING) current else AboutUpdateStatus.CHECKING
        AboutUpdateEvent.FOUND_UPDATE -> AboutUpdateStatus.UPDATE_AVAILABLE
        AboutUpdateEvent.NO_UPDATE -> AboutUpdateStatus.UP_TO_DATE
        AboutUpdateEvent.FAILED, AboutUpdateEvent.RESET -> AboutUpdateStatus.IDLE
    }

private class MorphPolygonShape(
    private val morph: Morph,
    private val progress: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val path = morph.toPath(progress = progress, path = Path())
        val matrix = Matrix().apply { scale(size.width, size.height) }
        path.transform(matrix)
        return Outline.Generic(path)
    }
}

@Composable
fun AboutScreen(
    versionSummary: String,
    channelLabel: String,
    buildTimeSummary: String,
    commitSha: String,
    showCheckForUpdates: Boolean,
    updateStatus: AboutUpdateStatus,
    onWhatsNewClick: () -> Unit,
    onCheckForUpdatesClick: () -> Unit,
    onVersionClick: () -> Unit,
    onReportIssueClick: () -> Unit,
    onOssLicensesClick: () -> Unit,
    onUpstreamCreditsClick: () -> Unit,
    onLinkClick: (String) -> Unit,
    onShareClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val listState = rememberLazyListState()
    val keyToIndex =
        remember {
            buildMap {
                put("about_hero", 0)
                put("pref_whats_new", 1)
                put("pref_check_for_updates", 1)
                put("pref_version", 2)
                put("pref_build_time", 2)
                put("pref_about_report_issue", 3)
                put("pref_oss", 3)
                put("pref_about_credits", 3)
                put("pref_about_links", 4)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val buildTimeDisplay =
        remember(buildTimeSummary, commitSha) {
            val shortSha = commitSha.trim().take(8)
            if (shortSha.isNotEmpty() && !buildTimeSummary.contains(shortSha)) {
                "$buildTimeSummary • $shortSha"
            } else {
                buildTimeSummary
            }
        }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
    ) {
        item(key = "about_hero") {
            AboutHeroHeader(
                versionSummary = versionSummary,
                channelLabel = channelLabel,
                onVersionClick = onVersionClick,
            )
        }

        item(key = "about_actions") {
            AboutPrimaryActionRow(
                showCheckForUpdates = showCheckForUpdates,
                updateStatus = updateStatus,
                onCheckForUpdatesClick = onCheckForUpdatesClick,
                onWhatsNewClick = onWhatsNewClick,
            )
        }

        item(key = "about_build_group") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.about_build_details),
            ) {
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.version),
                        summary = stringResource(R.string.about_tap_to_copy_debug_info, versionSummary),
                        highlighted = highlightedKey == "pref_version",
                        shapes = shapes,
                        trailingContent = {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.about_copy_debug_info),
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = onVersionClick,
                    )
                }
                item { shapes ->
                    TextPreferenceRow(
                        title = stringResource(R.string.build_time),
                        value = buildTimeDisplay,
                        highlighted = highlightedKey == "pref_build_time",
                        shapes = shapes,
                    )
                }
            }
        }

        item(key = "about_project_group") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.about_project_and_legal),
            ) {
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.about_report_issue),
                        summary = stringResource(R.string.about_report_issue_summary),
                        highlighted = highlightedKey == "pref_about_report_issue",
                        shapes = shapes,
                        trailingContent = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = onReportIssueClick,
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.open_source_licenses),
                        summary = stringResource(R.string.about_open_source_licenses_summary),
                        highlighted = highlightedKey == "pref_oss",
                        shapes = shapes,
                        showChevron = true,
                        onClick = onOssLicensesClick,
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.about_upstream_credits),
                        summary = stringResource(R.string.about_upstream_credits_summary),
                        highlighted = highlightedKey == "pref_about_credits",
                        shapes = shapes,
                        showChevron = true,
                        onClick = onUpstreamCreditsClick,
                    )
                }
            }
        }

        item(key = "pref_about_links") {
            Spacer(modifier = Modifier.height(14.dp))
            AboutLinksCard(
                onLinkClick = onLinkClick,
                onShareClick = onShareClick,
            )
        }
    }
}

@Composable
private fun AboutHeroHeader(
    versionSummary: String,
    channelLabel: String,
    onVersionClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotionEnabled()
    val morph = remember { Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Sunny) }
    var morphed by remember { mutableStateOf(false) }
    val morphProgress by animateFloatAsState(
        targetValue = if (morphed && !reducedMotion) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "aboutHeroMorph",
    )
    val badgeRotation by animateFloatAsState(
        targetValue = if (morphed && !reducedMotion) 24f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "aboutHeroRotation",
    )

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(96.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (!reducedMotion) {
                                morphed = !morphed
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                    ),
        ) {
            Surface(
                shape = MorphPolygonShape(morph = morph, progress = morphProgress),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = badgeRotation },
            ) {}
            Image(
                painter = painterResource(R.drawable.ic_akaread_foreground),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier.size(84.dp),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.about_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))

        val pillShape = CircleShape
        Surface(
            shape = pillShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier =
                Modifier
                    .clip(pillShape)
                    .clickable(role = Role.Button) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onVersionClick()
                    },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                )
                Text(
                    text = "$versionSummary • $channelLabel",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                )
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.about_copy_debug_info),
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun AboutPrimaryActionRow(
    showCheckForUpdates: Boolean,
    updateStatus: AboutUpdateStatus,
    onCheckForUpdatesClick: () -> Unit,
    onWhatsNewClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showCheckForUpdates) {
            Button(
                onClick = onCheckForUpdatesClick,
                enabled = updateStatus != AboutUpdateStatus.CHECKING,
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp),
            ) {
                AnimatedContent(
                    targetState = updateStatus,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "updateCheckAction",
                ) { status ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when (status) {
                            AboutUpdateStatus.CHECKING -> {
                                LoadingIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(R.string.about_checking_updates),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            AboutUpdateStatus.UP_TO_DATE -> {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.about_up_to_date),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            AboutUpdateStatus.UPDATE_AVAILABLE -> {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.about_update_available),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            AboutUpdateStatus.IDLE -> {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.check_for_updates),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        FilledTonalButton(
            onClick = onWhatsNewClick,
            shapes = ButtonDefaults.shapes(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.whats_new_this_release),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AboutLinksCard(
    onLinkClick: (String) -> Unit,
    onShareClick: () -> Unit,
) {
    val palette = rememberSettingsSurfacePalette()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.card,
        border = palette.cardBorder?.let { BorderStroke(1.dp, it) },
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AboutTonalDrawableLinkButton(
                iconRes = R.drawable.ic_github_24dp,
                description = "GitHub",
                onClick = { onLinkClick(GITHUB_URL) },
            )
            AboutTonalVectorLinkButton(
                icon = Icons.Rounded.LocalOffer,
                description = stringResource(R.string.about_releases),
                onClick = { onLinkClick("$GITHUB_URL/releases") },
            )
            AboutTonalVectorLinkButton(
                icon = Icons.Rounded.Description,
                description = stringResource(R.string.about_changelog),
                onClick = { onLinkClick(RELEASE_URL) },
            )
            AboutTonalVectorLinkButton(
                icon = Icons.Rounded.Share,
                description = stringResource(R.string.share),
                onClick = onShareClick,
            )
        }
    }
}

@Composable
private fun AboutTonalDrawableLinkButton(
    iconRes: Int,
    description: String,
    onClick: () -> Unit,
) {
    val tooltipState = rememberTooltipState()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(description) } },
        state = tooltipState,
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = description,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun AboutTonalVectorLinkButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    val tooltipState = rememberTooltipState()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(description) } },
        state = tooltipState,
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
