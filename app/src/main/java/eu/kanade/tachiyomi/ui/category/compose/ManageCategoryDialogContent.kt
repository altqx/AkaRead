package eu.kanade.tachiyomi.ui.category.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.controller.compose.DialogButtonsRow
import eu.kanade.tachiyomi.ui.base.controller.compose.TriStateDialogField
import eu.kanade.tachiyomi.widget.TriStateCheckBox

@Composable
fun ManageCategoryDialogContent(
    @StringRes titleRes: Int,
    initialName: String,
    nameHint: String,
    nameVisible: Boolean,
    downloadNewVisible: Boolean,
    initialDownloadNewState: TriStateCheckBox.State,
    includeGlobalVisible: Boolean,
    initialIncludeGlobalState: TriStateCheckBox.State,
    showEditCategories: Boolean,
    onEditCategoriesClick: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        downloadState: TriStateCheckBox.State,
        includeState: TriStateCheckBox.State,
    ) -> Int?,
    modifier: Modifier = Modifier,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var downloadState by remember { mutableStateOf(initialDownloadNewState) }
    var includeState by remember { mutableStateOf(initialIncludeGlobalState) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        if (nameVisible) {
            focusRequester.requestFocus()
        }
    }

    Column(modifier = modifier.padding(top = 24.dp, bottom = 8.dp)) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        if (nameVisible) {
            val supportingText: @Composable (() -> Unit)? =
                errorRes?.let { res ->
                    { Text(text = stringResource(res)) }
                }
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    errorRes = null
                },
                placeholder = { Text(text = nameHint) },
                supportingText = supportingText,
                isError = errorRes != null,
                singleLine = true,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                        .focusRequester(focusRequester),
            )
        }
        if (downloadNewVisible) {
            TriStateDialogField(
                label = stringResource(R.string.download_new_chapters),
                state = downloadState,
                onStateChange = { downloadState = it },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        if (includeGlobalVisible) {
            TriStateDialogField(
                label = stringResource(R.string.include_in_global_update),
                state = includeState,
                onStateChange = { includeState = it },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        if (showEditCategories) {
            TextButton(
                onClick = onEditCategoriesClick,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
            ) {
                Text(text = stringResource(R.string.edit_categories))
            }
        }
        DialogButtonsRow(
            onCancel = onDismiss,
            onConfirm = {
                val saveError = onSave(name, downloadState, includeState)
                if (saveError == null) {
                    onDismiss()
                } else {
                    errorRes = saveError
                }
            },
            confirmText = stringResource(R.string.save),
        )
    }
}
