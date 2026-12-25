package app.akaread.ui.setting.compose

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldDestinationItem
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.akaread.R

enum class SettingsHubGroup(
    @StringRes val titleRes: Int,
) {
    PERSONALIZATION(R.string.settings_group_personalization),
    COLLECTION(R.string.settings_group_collection),
    STORAGE(R.string.settings_group_storage),
    SYSTEM(R.string.settings_group_system),
}

enum class SettingsBadgeTone {
    PRIMARY,
    SECONDARY,
    TERTIARY,
    SYSTEM,
}

data class SettingsMainEntry(
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
    val summary: String? = null,
    val group: SettingsHubGroup = SettingsHubGroup.PERSONALIZATION,
    val badgeTone: SettingsBadgeTone = SettingsBadgeTone.PRIMARY,
    val onClick: () -> Unit,
)

@Composable
fun SettingsMainScreen(
    entries: List<SettingsMainEntry>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    twoPane: Boolean = false,
    selectedTitleRes: Int? = null,
    listPaneWidth: Dp = 280.dp,
    detailTitle: String? = null,
    detailContent: (@Composable () -> Unit)? = null,
) {
    val groupedSections =
        remember(entries) {
            SettingsHubGroup.entries.mapNotNull { group ->
                val groupEntries = entries.filter { it.group == group }
                if (groupEntries.isEmpty()) null else group to groupEntries
            }
        }
    val listState = rememberLazyListState()
    val keyToIndex =
        remember(groupedSections) {
            buildMap {
                groupedSections.forEachIndexed { lazyIndex, (_, sectionEntries) ->
                    sectionEntries.forEach { entry ->
                        put(entry.titleRes.toString(), lazyIndex)
                    }
                }
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val palette = rememberSettingsSurfacePalette()

    if (!twoPane || detailContent == null) {
        LazyColumn(
            state = listState,
            modifier = modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    top = contentPadding.calculateTopPadding() + 4.dp,
                    bottom = contentPadding.calculateBottomPadding() + 20.dp,
                ),
        ) {
            items(groupedSections, key = { it.first.name }) { (group, sectionEntries) ->
                SettingsHubSectionCard(
                    group = group,
                    entries = sectionEntries,
                    highlightedKey = highlightedKey,
                    selectedTitleRes = null,
                    compact = false,
                )
            }
        }
        return
    }

    val topPadding = contentPadding.calculateTopPadding()
    val bottomPadding = contentPadding.calculateBottomPadding()
    val adaptiveInfo = currentWindowAdaptiveInfo()
    val baseDirective = calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(adaptiveInfo)
    val scaffoldDirective =
        remember(baseDirective) {
            baseDirective.copy(
                maxHorizontalPartitions = maxOf(baseDirective.maxHorizontalPartitions, 2),
                horizontalPartitionSpacerSize = 8.dp,
            )
        }
    val navigator =
        rememberListDetailPaneScaffoldNavigator<Int>(
            scaffoldDirective = scaffoldDirective,
            initialDestinationHistory =
                listOf(
                    ThreePaneScaffoldDestinationItem(ListDetailPaneScaffoldRole.List),
                    ThreePaneScaffoldDestinationItem(ListDetailPaneScaffoldRole.Detail, selectedTitleRes),
                ),
        )
    val isDualPane =
        navigator.scaffoldValue[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Expanded &&
            navigator.scaffoldValue[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Expanded

    ListDetailPaneScaffold(
        directive = navigator.scaffoldDirective,
        value = navigator.scaffoldValue,
        modifier = modifier.fillMaxSize(),
        listPane = {
            AnimatedPane(
                modifier =
                    if (isDualPane) {
                        Modifier.preferredWidth(listPaneWidth)
                    } else {
                        Modifier.fillMaxWidth()
                    },
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding =
                        PaddingValues(
                            top = topPadding + 4.dp,
                            bottom = bottomPadding + 16.dp,
                        ),
                ) {
                    items(groupedSections, key = { it.first.name }) { (group, sectionEntries) ->
                        SettingsHubSectionCard(
                            group = group,
                            entries = sectionEntries,
                            highlightedKey = highlightedKey,
                            selectedTitleRes = selectedTitleRes,
                            compact = true,
                        )
                    }
                }
            }
        },
        detailPane = {
            AnimatedPane(modifier = Modifier.fillMaxSize()) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = palette.card,
                    border = palette.cardBorder?.let { BorderStroke(1.dp, it) },
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(
                                start = 4.dp,
                                end = 16.dp,
                                top = topPadding + 6.dp,
                                bottom = bottomPadding + 12.dp,
                            ),
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (!detailTitle.isNullOrBlank()) {
                            Text(
                                text = detailTitle,
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 18.dp),
                            )
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            )
                        }
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                        ) {
                            detailContent()
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun SettingsHubSectionCard(
    group: SettingsHubGroup,
    entries: List<SettingsMainEntry>,
    highlightedKey: String?,
    selectedTitleRes: Int?,
    compact: Boolean,
) {
    SegmentedPreferenceGroup(
        title = stringResource(group.titleRes),
    ) {
        entries.forEach { entry ->
            item { shapes ->
                val isSelected = selectedTitleRes != null && entry.titleRes == selectedTitleRes
                val (badgeBg, badgeFg, badgeShape) = resolveBadgeStyle(entry.badgeTone, isSelected)
                ClickPreferenceRow(
                    title = stringResource(entry.titleRes),
                    summary = if (compact) null else entry.summary,
                    icon = painterResource(entry.iconRes),
                    iconTint = badgeFg,
                    iconBadgeContainerColor = badgeBg,
                    iconBadgeShape = badgeShape,
                    showChevron = !compact,
                    selected = isSelected,
                    highlighted = highlightedKey == entry.titleRes.toString(),
                    shapes = shapes,
                    onClick = entry.onClick,
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(4.dp))
}

@Composable
private fun resolveBadgeStyle(
    tone: SettingsBadgeTone,
    selected: Boolean,
): Triple<Color, Color, Shape> {
    if (selected) {
        return Triple(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.onPrimary,
            if (tone == SettingsBadgeTone.SYSTEM) RoundedCornerShape(12.dp) else CircleShape,
        )
    }
    return when (tone) {
        SettingsBadgeTone.PRIMARY ->
            Triple(
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.onPrimaryContainer,
                CircleShape,
            )
        SettingsBadgeTone.SECONDARY ->
            Triple(
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.colorScheme.onSecondaryContainer,
                CircleShape,
            )
        SettingsBadgeTone.TERTIARY ->
            Triple(
                MaterialTheme.colorScheme.tertiaryContainer,
                MaterialTheme.colorScheme.onTertiaryContainer,
                CircleShape,
            )
        SettingsBadgeTone.SYSTEM ->
            Triple(
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.colorScheme.onSecondaryContainer,
                RoundedCornerShape(12.dp),
            )
    }
}
