package eu.kanade.tachiyomi.ui.library.search.compose

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LibrarySearchFilterSheetContent(
    minDateAddedMillis: Long? = null,
    showOptional: Boolean = true,
    seriesTypeOptions: List<String> = emptyList(),
    showScore: Boolean = false,
    onFieldSelected: (SearchCombinator, Boolean, LibrarySearchFieldOption, String, String?) -> Unit = { _, _, _, _, _ -> },
    onDateRangeSelected: (SearchCombinator, Boolean, LibrarySearchFieldOption, String, String) -> Unit = { _, _, _, _, _ -> },
) {
    var combinator by remember { mutableStateOf(SearchCombinator.AND) }
    var optionalChecked by remember { mutableStateOf(false) }
    var pendingDateField by remember { mutableStateOf<LibrarySearchFieldOption?>(null) }
    var pendingDateSeparator by remember { mutableStateOf("=") }
    var pendingDateRangeField by remember { mutableStateOf<LibrarySearchFieldOption?>(null) }
    val haptic = LocalHapticFeedback.current
    val tooltipState = rememberTooltipState()

    LaunchedEffect(showOptional) {
        if (!showOptional && optionalChecked) {
            optionalChecked = false
        }
    }

    LaunchedEffect(tooltipState.isVisible) {
        if (tooltipState.isVisible) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    fun selectField(
        field: LibrarySearchFieldOption,
        separator: String,
    ) {
        if (field.opensDatePicker) {
            pendingDateField = field
            pendingDateSeparator = separator
        } else {
            onFieldSelected(combinator, optionalChecked, field, separator, null)
        }
    }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = stringResource(if (optionalChecked) R.string.library_optional_search_filters else R.string.library_search_filters),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.library_search_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showOptional) {
                TooltipBox(
                    positionProvider =
                        TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = {
                        PlainTooltip { Text(stringResource(R.string.search_toggle_optional)) }
                    },
                    state = tooltipState,
                ) {
                    val optBg by animateColorAsState(
                        targetValue =
                            if (optionalChecked) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "optionalToggleBg",
                    )
                    val optFg by animateColorAsState(
                        targetValue =
                            if (optionalChecked) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "optionalToggleFg",
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = optBg,
                        border =
                            if (optionalChecked) {
                                BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary)
                            } else {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            },
                        modifier =
                            Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .semantics {
                                    role = Role.Checkbox
                                    selected = optionalChecked
                                }.clickable { optionalChecked = !optionalChecked },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.CallSplit,
                                contentDescription = stringResource(R.string.search_toggle_optional),
                                tint = optFg,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            SearchCombinatorSelector(
                combinator = combinator,
                onCombinatorChange = { combinator = it },
                modifier = Modifier.weight(1f),
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 12.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rememberLibrarySearchFieldOptions(seriesTypeOptions = seriesTypeOptions, showScore = showScore).forEach { field ->
                val valueOptions = field.valueOptions
                when {
                    field.isComparison ->
                        LibrarySearchComparisonChip(
                            field = field,
                            onSelect = { separator -> selectField(field, separator) },
                            onSelectDateRange = { pendingDateRangeField = field },
                        )
                    valueOptions != null -> {
                        if (valueOptions.size > 1) {
                            LibrarySearchValueDropdownChip(
                                field = field,
                                options = valueOptions,
                                onSelectValue = { value -> onFieldSelected(combinator, optionalChecked, field, ":", value) },
                            )
                        }
                    }
                    else ->
                        LibrarySearchFieldChip(
                            field = field,
                            onClick = { selectField(field, ":") },
                        )
                }
            }
        }
    }

    val dateField = pendingDateField
    if (dateField != null) {
        val bounds = rememberDateBounds(minDateAddedMillis)
        val datePickerState = rememberDatePickerState(yearRange = bounds.yearRange, selectableDates = bounds.selectableDates)
        DatePickerDialog(
            onDismissRequest = { pendingDateField = null },
            confirmButton = {
                TextButton(
                    enabled = datePickerState.selectedDateMillis != null,
                    onClick = {
                        val millis = datePickerState.selectedDateMillis
                        if (millis != null) {
                            val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            onFieldSelected(combinator, optionalChecked, dateField, pendingDateSeparator, date.toString())
                        }
                        pendingDateField = null
                    },
                ) {
                    Text(stringResource(R.string.apply))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDateField = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    val dateRangeField = pendingDateRangeField
    if (dateRangeField != null) {
        val bounds = rememberDateBounds(minDateAddedMillis)
        val dateRangePickerState = rememberDateRangePickerState(yearRange = bounds.yearRange, selectableDates = bounds.selectableDates)
        DatePickerDialog(
            onDismissRequest = { pendingDateRangeField = null },
            confirmButton = {
                TextButton(
                    enabled =
                        dateRangePickerState.selectedStartDateMillis != null &&
                            dateRangePickerState.selectedEndDateMillis != null,
                    onClick = {
                        val startMillis = dateRangePickerState.selectedStartDateMillis
                        val endMillis = dateRangePickerState.selectedEndDateMillis
                        if (startMillis != null && endMillis != null) {
                            val startDate = Instant.ofEpochMilli(startMillis).atZone(ZoneOffset.UTC).toLocalDate()
                            val endDate = Instant.ofEpochMilli(endMillis).atZone(ZoneOffset.UTC).toLocalDate()
                            onDateRangeSelected(combinator, optionalChecked, dateRangeField, startDate.toString(), endDate.toString())
                        }
                        pendingDateRangeField = null
                    },
                ) {
                    Text(stringResource(R.string.apply))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDateRangeField = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        ) {
            DateRangePicker(state = dateRangePickerState)
        }
    }
}

private class DateBounds(
    val yearRange: IntRange,
    val selectableDates: SelectableDates,
)

@Composable
private fun rememberDateBounds(minDateAddedMillis: Long?): DateBounds {
    val today = remember { LocalDate.now(ZoneId.systemDefault()) }
    val minDate =
        remember(minDateAddedMillis) {
            minDateAddedMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
        }
    return remember(today, minDate) {
        DateBounds(
            yearRange = (minDate?.year ?: DatePickerDefaults.YearRange.first)..today.year,
            selectableDates =
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                        val date = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                        return !date.isAfter(today) && (minDate == null || !date.isBefore(minDate))
                    }

                    override fun isSelectableYear(year: Int): Boolean = year <= today.year && (minDate == null || year >= minDate.year)
                },
        )
    }
}

@Composable
private fun SearchCombinatorSelector(
    combinator: SearchCombinator,
    onCombinatorChange: (SearchCombinator) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SearchCombinator.entries.forEach { option ->
            val checked = combinator == option
            val isExclude = option == SearchCombinator.NOT
            val containerColor by animateColorAsState(
                targetValue =
                    when {
                        checked && isExclude -> MaterialTheme.colorScheme.errorContainer
                        checked -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainer
                    },
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "combinatorBg",
            )
            val contentColor by animateColorAsState(
                targetValue =
                    when {
                        checked && isExclude -> MaterialTheme.colorScheme.onErrorContainer
                        checked -> MaterialTheme.colorScheme.onSecondaryContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "combinatorFg",
            )
            val borderColor =
                when {
                    checked && isExclude -> MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
                    checked -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = containerColor,
                border = BorderStroke(if (checked) 1.5.dp else 1.dp, borderColor),
                modifier =
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .semantics {
                            role = Role.RadioButton
                            selected = checked
                        }.clickable { onCombinatorChange(option) },
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp),
                ) {
                    Icon(
                        imageVector = option.icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(option.labelRes),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun LibrarySearchComparisonChip(
    field: LibrarySearchFieldOption,
    onSelect: (separator: String) -> Unit,
    onSelectDateRange: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        LibrarySearchFieldChip(
            field = field,
            tokenSuffix = "=",
            onClick = { expanded = true },
            trailingIcon = {
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(14.dp),
        ) {
            field.moreLabelRes?.let { moreRes ->
                OperatorDropdownItem(
                    operator = ">",
                    label = stringResource(moreRes),
                    onClick = {
                        expanded = false
                        onSelect(">")
                    },
                )
            }
            OperatorDropdownItem(
                operator = "=",
                label = stringResource(R.string.search_exactly),
                onClick = {
                    expanded = false
                    onSelect("=")
                },
            )
            field.lessLabelRes?.let { lessRes ->
                OperatorDropdownItem(
                    operator = "<",
                    label = stringResource(lessRes),
                    onClick = {
                        expanded = false
                        onSelect("<")
                    },
                )
            }
            if (field.opensDatePicker) {
                OperatorDropdownItem(
                    operator = "..",
                    label = stringResource(R.string.search_between),
                    onClick = {
                        expanded = false
                        onSelectDateRange()
                    },
                )
            }
        }
    }
}

@Composable
private fun OperatorDropdownItem(
    operator: String,
    label: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(text = label, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(width = 28.dp, height = 22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Text(
                    text = operator,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun LibrarySearchValueDropdownChip(
    field: LibrarySearchFieldOption,
    options: List<String>,
    onSelectValue: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        LibrarySearchFieldChip(
            field = field,
            onClick = { expanded = true },
            trailingIcon = {
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(14.dp),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.replaceFirstChar { it.uppercase() }) },
                    onClick = {
                        expanded = false
                        onSelectValue(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun LibrarySearchFieldChip(
    field: LibrarySearchFieldOption,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tokenSuffix: String = ":",
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier =
            modifier
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(start = 10.dp, end = if (trailingIcon != null) 4.dp else 10.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Icon(
                imageVector = field.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(field.labelRes),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = "${field.token}$tokenSuffix",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            trailingIcon?.invoke()
        }
    }
}

@Preview(name = "Default theme", showBackground = true)
@Composable
private fun LibrarySearchFilterSheetContentPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            LibrarySearchFilterSheetContent(seriesTypeOptions = listOf("Manga", "Manhua"))
        }
    }
}

@Preview(name = "Default theme (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun LibrarySearchFilterSheetContentNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            LibrarySearchFilterSheetContent(showOptional = false)
        }
    }
}

@Preview(name = "Tokyo Night theme", showBackground = true)
@Composable
private fun LibrarySearchFilterSheetContentTokyoNightPreview() {
    val context = LocalContext.current
    val themedContext = remember(context) { ContextThemeWrapper(context, R.style.Theme_Tachiyomi_TokyoNight) }
    CompositionLocalProvider(LocalContext provides themedContext) {
        AppComposeTheme {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                LibrarySearchFilterSheetContent()
            }
        }
    }
}
