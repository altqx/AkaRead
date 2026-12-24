package app.akaread.ui.setting.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.presentation.core.components.HostWindowBlurEffect
import app.akaread.ui.main.compose.rememberBlurBarsEnabled
import com.fredporciuncula.flow.preferences.Preference as FlowPreference
import kotlin.math.abs

@Composable
fun <T> FlowPreference<T>.collectAsState(): State<T> = asFlow().collectAsState(initial = get())

class SegmentedGroupScope {
    internal val items = mutableListOf<@Composable (ListItemShapes) -> Unit>()

    fun item(content: @Composable (ListItemShapes) -> Unit) {
        items.add(content)
    }
}

@Composable
fun SegmentedPreferenceGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    isDanger: Boolean = false,
    headerHighlighted: Boolean = false,
    content: SegmentedGroupScope.() -> Unit,
) {
    val scope = SegmentedGroupScope().apply(content)
    if (scope.items.isEmpty()) return

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
    ) {
        if (!title.isNullOrBlank()) {
            CategoryHeader(
                title = title,
                isDanger = isDanger,
                highlighted = headerHighlighted,
            )
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            val count = scope.items.size
            scope.items.forEachIndexed { index, itemContent ->
                itemContent(ListItemDefaults.segmentedShapes(index = index, count = count))
            }
        }
    }
}

@Composable
fun expressiveSegmentedColors(
    highlighted: Boolean = false,
    destructive: Boolean = false,
    selected: Boolean = false,
): ListItemColors {
    val palette = rememberSettingsSurfacePalette()
    val targetContainer =
        when {
            highlighted -> MaterialTheme.colorScheme.primaryContainer
            destructive -> MaterialTheme.colorScheme.errorContainer
            selected -> MaterialTheme.colorScheme.secondaryContainer
            else -> palette.card
        }
    val containerColor by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "segmentedContainerColor",
    )
    val contentColor =
        when {
            highlighted -> MaterialTheme.colorScheme.onPrimaryContainer
            destructive -> MaterialTheme.colorScheme.onErrorContainer
            selected -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        }
    val supportingColor =
        when {
            highlighted -> MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
            destructive -> MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.82f)
            selected -> MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    return ListItemDefaults.segmentedColors(
        containerColor = containerColor,
        contentColor = contentColor,
        leadingContentColor = if (destructive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        trailingContentColor = supportingColor,
        overlineContentColor = supportingColor,
        supportingContentColor = supportingColor,
        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedLeadingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedTrailingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedSupportingContentColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
        disabledContainerColor = palette.card.copy(alpha = 0.7f),
    )
}

@Composable
fun AnimatedPreferenceVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter =
            expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
        exit =
            shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun CategoryHeader(
    title: String,
    modifier: Modifier = Modifier,
    isDanger: Boolean = false,
    highlighted: Boolean = false,
) {
    val bgColor by animateColorAsState(
        targetValue =
            if (highlighted) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            } else {
                Color.Transparent
            },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "categoryHeaderBg",
    )
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 8.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(bgColor)
                .semantics { heading() },
    )
}

@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = {
            Icon(
                imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        },
    )
}

@Composable
fun MainSwitchCard(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    highlighted: Boolean = false,
) {
    val palette = rememberSettingsSurfacePalette()
    val containerColor by animateColorAsState(
        targetValue =
            when {
                highlighted || checked -> MaterialTheme.colorScheme.primaryContainer
                else -> palette.cardElevated
            },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "mainSwitchBg",
    )
    val contentColor =
        if (highlighted || checked) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    val shape = RoundedCornerShape(24.dp)

    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        border = palette.cardBorder?.let { BorderStroke(1.dp, it) },
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 64.dp)
                    .clip(shape)
                    .toggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    ).padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(end = 16.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = contentColor,
                )
                if (!summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = 0.8f),
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            ExpressiveSwitch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

@Composable
fun SwitchPreferenceRow(
    title: String,
    summary: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shapes: ListItemShapes = ListItemDefaults.segmentedShapes(0, 1),
    highlighted: Boolean = false,
    leadingIcon: Painter? = null,
) {
    val palette = rememberSettingsSurfacePalette()
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        shapes = shapes,
        enabled = enabled,
        colors = expressiveSegmentedColors(highlighted = highlighted),
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    palette.cardBorder?.let { borderColor ->
                        Modifier.border(1.dp, borderColor, shapes.shape)
                    } ?: Modifier,
                ),
        leadingContent =
            leadingIcon?.let { painter ->
                {
                    Icon(
                        painter = painter,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            },
        supportingContent =
            if (!summary.isNullOrBlank()) {
                {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                null
            },
        trailingContent = {
            ExpressiveSwitch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                modifier = Modifier.clearAndSetSemantics {},
            )
        },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
        },
    )
}

@Composable
fun ClickPreferenceRow(
    title: String,
    summary: String? = null,
    icon: Painter? = null,
    iconTint: Color? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shapes: ListItemShapes = ListItemDefaults.segmentedShapes(0, 1),
    highlighted: Boolean = false,
    destructive: Boolean = false,
    selected: Boolean = false,
    showChevron: Boolean = false,
    iconBadgeContainerColor: Color? = null,
    iconBadgeShape: Shape = CircleShape,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val palette = rememberSettingsSurfacePalette()
    val leadingSlot: (@Composable () -> Unit)? =
        icon?.let { painter ->
            {
                if (iconBadgeContainerColor != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .size(40.dp)
                                .clip(iconBadgeShape)
                                .background(iconBadgeContainerColor),
                    ) {
                        Icon(
                            painter = painter,
                            contentDescription = null,
                            tint =
                                iconTint
                                    ?: if (destructive) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    Icon(
                        painter = painter,
                        contentDescription = null,
                        tint =
                            iconTint
                                ?: if (destructive) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    val resolvedTrailing: (@Composable () -> Unit)? =
        trailingContent
            ?: if (showChevron) {
                {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                null
            }

    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        enabled = enabled,
        colors = expressiveSegmentedColors(highlighted = highlighted, destructive = destructive, selected = selected),
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    palette.cardBorder?.let { borderColor ->
                        Modifier.border(1.dp, borderColor, shapes.shape)
                    } ?: Modifier,
                ),
        leadingContent = leadingSlot,
        supportingContent =
            if (!summary.isNullOrBlank()) {
                {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            } else {
                null
            },
        trailingContent = resolvedTrailing,
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
        },
    )
}

@Composable
fun TextPreferenceRow(
    title: String,
    value: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shapes: ListItemShapes = ListItemDefaults.segmentedShapes(0, 1),
    highlighted: Boolean = false,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    if (onClick != null) {
        ClickPreferenceRow(
            title = title,
            summary = value,
            onClick = onClick,
            modifier = modifier,
            shapes = shapes,
            highlighted = highlighted,
            trailingContent = trailingContent,
        )
    } else {
        val palette = rememberSettingsSurfacePalette()
        SegmentedListItem(
            shapes = shapes,
            colors = expressiveSegmentedColors(highlighted = highlighted),
            modifier =
                modifier
                    .fillMaxWidth()
                    .then(
                        palette.cardBorder?.let { borderColor ->
                            Modifier.border(1.dp, borderColor, shapes.shape)
                        } ?: Modifier,
                    ),
            supportingContent =
                if (!value.isNullOrBlank()) {
                    {
                        Text(
                            text = value,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else {
                    null
                },
            trailingContent = trailingContent,
            content = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                )
            },
        )
    }
}

@Composable
fun ListPreferenceRow(
    title: String,
    summary: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Painter? = null,
    iconTint: Color? = null,
    enabled: Boolean = true,
    shapes: ListItemShapes = ListItemDefaults.segmentedShapes(0, 1),
    highlighted: Boolean = false,
    valueBadge: String? = null,
) {
    ClickPreferenceRow(
        title = title,
        summary = summary,
        icon = icon,
        iconTint = iconTint,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shapes = shapes,
        highlighted = highlighted,
        showChevron = valueBadge == null,
        trailingContent =
            valueBadge?.let { badge ->
                { PreferenceValuePill(text = badge) }
            },
    )
}

@Composable
fun PreferenceValuePill(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLargeEmphasized,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun SliderPreferenceRow(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    valueLabel: String? = null,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true,
    shapes: ListItemShapes = ListItemDefaults.segmentedShapes(0, 1),
    highlighted: Boolean = false,
) {
    val palette = rememberSettingsSurfacePalette()
    val sliderState =
        rememberSliderState(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            steps = steps,
            trackRange = valueRange,
        )
    LaunchedEffect(value, valueRange) {
        val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
        if (abs(sliderState.value - clamped) > 0.0001f) {
            sliderState.value = clamped
        }
    }
    val containerColor by animateColorAsState(
        targetValue =
            if (highlighted) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                palette.card
            },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "sliderCardBg",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.42f,
        animationSpec = tween(160),
        label = "sliderAlpha",
    )

    Surface(
        shape = shapes.shape,
        color = containerColor,
        border = palette.cardBorder?.let { BorderStroke(1.dp, it) },
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .graphicsLayer { alpha = contentAlpha },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (!summary.isNullOrBlank()) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                if (!valueLabel.isNullOrBlank()) {
                    PreferenceValuePill(text = valueLabel)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Slider(
                state = sliderState,
                enabled = enabled,
                onValueChange = { updated ->
                    sliderState.value = updated
                    onValueChange(updated)
                },
                onValueChangeFinished = onValueChangeFinished,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun <T> ConnectedTogglePreferenceRow(
    title: String,
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    shapes: ListItemShapes = ListItemDefaults.segmentedShapes(0, 1),
    highlighted: Boolean = false,
) {
    val palette = rememberSettingsSurfacePalette()
    val fontScale = LocalDensity.current.fontScale
    val useVerticalFallback = fontScale >= 1.5f || options.size > 4
    val containerColor by animateColorAsState(
        targetValue =
            if (highlighted) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                palette.card
            },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "connectedToggleBg",
    )

    Surface(
        shape = shapes.shape,
        color = containerColor,
        border = palette.cardBorder?.let { BorderStroke(1.dp, it) },
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            if (useVerticalFallback) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    options.forEachIndexed { index, (value, label) ->
                        val isSelected = value == selectedValue
                        SegmentedListItem(
                            selected = isSelected,
                            onClick = { if (enabled) onSelect(value) },
                            enabled = enabled,
                            shapes = ListItemDefaults.segmentedShapes(index, options.size),
                            colors =
                                ListItemDefaults.segmentedColors(
                                    containerColor = palette.cardElevated,
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedContentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            trailingContent =
                                if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                            content = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                )
                            },
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    options.forEachIndexed { index, (value, label) ->
                        val isSelected = value == selectedValue
                        val buttonShapes =
                            when {
                                options.size == 1 -> ToggleButtonDefaults.shapesFor(ToggleButtonDefaults.MinHeight)
                                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            }
                        FilledTonalToggleButton(
                            checked = isSelected,
                            onCheckedChange = { if (it) onSelect(value) },
                            enabled = enabled,
                            shapes = buttonShapes,
                            colors =
                                ToggleButtonDefaults.colors(
                                    containerColor = palette.cardElevated,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    checkedContainerColor = MaterialTheme.colorScheme.primary,
                                    checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 40.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InfoBannerCard(
    text: String,
    modifier: Modifier = Modifier,
) {
    val palette = rememberSettingsSurfacePalette()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.cardElevated,
        border = palette.cardBorder?.let { BorderStroke(1.dp, it) },
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_info_outline_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp).size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun <T> SingleChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selectedValue: T,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    HostWindowBlurEffect()
    val blurEnabled = rememberBlurBarsEnabled()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor =
            if (blurEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                options.forEachIndexed { index, (value, label) ->
                    val selected = value == selectedValue
                    SegmentedListItem(
                        selected = selected,
                        onClick = { onSelect(value) },
                        shapes = ListItemDefaults.segmentedShapes(index, options.size),
                        colors =
                            ListItemDefaults.segmentedColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                        leadingContent = {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        },
                        trailingContent =
                            if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else {
                                null
                            },
                        content = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
fun MultiChoiceDialog(
    title: String,
    options: List<Pair<String, String>>,
    selectedValues: Set<String>,
    onConfirm: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    allValue: String? = null,
    allIsAlwaysSelected: Boolean = false,
) {
    var selection by remember(selectedValues) { mutableStateOf(selectedValues) }

    HostWindowBlurEffect()
    val blurEnabled = rememberBlurBarsEnabled()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor =
            if (blurEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                options.forEachIndexed { index, (value, label) ->
                    val isAll = allValue != null && value == allValue
                    val isChecked =
                        when {
                            isAll && allIsAlwaysSelected -> true
                            else -> value in selection
                        }
                    SegmentedListItem(
                        checked = isChecked,
                        onCheckedChange = { checked ->
                            if (isAll && allIsAlwaysSelected) return@SegmentedListItem
                            selection =
                                if (checked) {
                                    if (isAll) setOf(value) else selection + value
                                } else {
                                    selection - value
                                }
                        },
                        enabled = !(isAll && allIsAlwaysSelected),
                        shapes = ListItemDefaults.segmentedShapes(index, options.size),
                        colors =
                            ListItemDefaults.segmentedColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                        leadingContent = {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = null,
                                enabled = !(isAll && allIsAlwaysSelected),
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        },
                        content = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isChecked) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selection) },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
fun TriStateChoiceDialog(
    title: String,
    options: List<Pair<String, String>>,
    includedValues: Set<String>,
    excludedValues: Set<String>,
    onConfirm: (included: Set<String>, excluded: Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var included by remember(includedValues) { mutableStateOf(includedValues) }
    var excluded by remember(excludedValues) { mutableStateOf(excludedValues) }

    HostWindowBlurEffect()
    val blurEnabled = rememberBlurBarsEnabled()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor =
            if (blurEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                options.forEachIndexed { index, (value, label) ->
                    val state =
                        when {
                            value in included -> ToggleableState.On
                            value in excluded -> ToggleableState.Indeterminate
                            else -> ToggleableState.Off
                        }
                    val container =
                        when (state) {
                            ToggleableState.On -> MaterialTheme.colorScheme.secondaryContainer
                            ToggleableState.Indeterminate -> MaterialTheme.colorScheme.errorContainer
                            ToggleableState.Off -> MaterialTheme.colorScheme.surfaceContainer
                        }
                    val contentColor =
                        when (state) {
                            ToggleableState.On -> MaterialTheme.colorScheme.onSecondaryContainer
                            ToggleableState.Indeterminate -> MaterialTheme.colorScheme.onErrorContainer
                            ToggleableState.Off -> MaterialTheme.colorScheme.onSurface
                        }
                    SegmentedListItem(
                        onClick = {
                            when (state) {
                                ToggleableState.Off -> included = included + value
                                ToggleableState.On -> {
                                    included = included - value
                                    excluded = excluded + value
                                }
                                ToggleableState.Indeterminate -> excluded = excluded - value
                            }
                        },
                        shapes = ListItemDefaults.segmentedShapes(index, options.size),
                        colors =
                            ListItemDefaults.segmentedColors(
                                containerColor = container,
                                contentColor = contentColor,
                            ),
                        leadingContent = {
                            TriStateCheckbox(
                                state = state,
                                onClick = null,
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        },
                        content = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (state != ToggleableState.Off) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(included, excluded) },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
fun TextInputDialog(
    title: String,
    initialValue: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    placeholder: String? = null,
    resetValue: String? = null,
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    HostWindowBlurEffect()
    val blurEnabled = rememberBlurBarsEnabled()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor =
            if (blurEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    placeholder = placeholder?.let { { Text(it) } },
                    singleLine = false,
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
                if (resetValue != null && value != resetValue) {
                    TextButton(
                        onClick = { value = resetValue },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(text = stringResource(R.string.reset))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(value) },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
fun ConfirmDestructiveDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    HostWindowBlurEffect()
    val blurEnabled = rememberBlurBarsEnabled()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor =
            if (blurEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
            ) {
                Text(text = confirmLabel)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(android.R.string.cancel))
            }
        },
    )
}
