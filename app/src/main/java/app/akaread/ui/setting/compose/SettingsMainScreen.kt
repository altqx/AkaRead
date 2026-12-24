package app.akaread.ui.setting.compose

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
    onSearchClick: (() -> Unit)? = null,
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
    val hasSearchHeader = onSearchClick != null
    val listState = rememberLazyListState()
    val keyToIndex =
        remember(groupedSections, hasSearchHeader) {
            buildMap {
                var lazyIndex = if (hasSearchHeader) 1 else 0
                groupedSections.forEach { (_, sectionEntries) ->
                    sectionEntries.forEach { entry ->
                        put(entry.titleRes.toString(), lazyIndex)
                    }
                    lazyIndex++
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
            if (onSearchClick != null) {
                item(key = "settings_search_pill") {
                    SettingsSearchPill(
                        onClick = onSearchClick,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }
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

    Row(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .width(listPaneWidth)
                    .fillMaxHeight(),
            contentPadding =
                PaddingValues(
                    top = topPadding + 4.dp,
                    bottom = bottomPadding + 16.dp,
                ),
        ) {
            if (onSearchClick != null) {
                item(key = "settings_search_pill") {
                    SettingsSearchPill(
                        onClick = onSearchClick,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }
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

        Surface(
            shape = RoundedCornerShape(28.dp),
            color = palette.card,
            border = palette.cardBorder?.let { BorderStroke(1.dp, it) },
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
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
}

@Composable
private fun SettingsSearchPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = rememberSettingsSurfacePalette()
    val shape = CircleShape
    Surface(
        shape = shape,
        color = palette.cardElevated,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        border = palette.cardBorder?.let { BorderStroke(1.dp, it) },
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .clip(shape)
                    .clickable(role = Role.Button, onClick = onClick)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.search_settings),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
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
