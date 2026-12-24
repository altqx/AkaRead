package app.akaread.ui.setting.compose.downloads

import androidx.compose.runtime.Composable
import app.akaread.ui.setting.compose.MultiChoiceDialog
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.TriStateChoiceDialog

@Composable
internal fun IntListDialog(
    title: String,
    entries: List<String>,
    entryValues: List<Int>,
    selectedValue: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    SingleChoiceDialog(
        title = title,
        options = entryValues.zip(entries),
        selectedValue = selectedValue,
        onDismiss = onDismiss,
        onSelect = { value ->
            onSelect(value)
            onDismiss()
        },
    )
}

@Composable
internal fun MultiSelectDialog(
    title: String,
    entries: List<String>,
    entryValues: List<String>,
    selectedValues: Set<String>,
    onConfirm: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    MultiChoiceDialog(
        title = title,
        options = entryValues.zip(entries),
        selectedValues = selectedValues,
        onConfirm = { values ->
            onConfirm(values)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@Composable
internal fun TriStateCategoriesDialog(
    title: String,
    entries: List<String>,
    entryValues: List<String>,
    includedValues: Set<String>,
    excludedValues: Set<String>,
    allLabel: String,
    onConfirm: (included: Set<String>, excluded: Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    TriStateChoiceDialog(
        title = title,
        options = entryValues.zip(entries),
        includedValues = includedValues,
        excludedValues = excludedValues,
        onConfirm = { included, excluded ->
            onConfirm(included, excluded)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}
