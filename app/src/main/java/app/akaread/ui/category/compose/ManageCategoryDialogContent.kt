package app.akaread.ui.category.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.ui.base.controller.compose.DialogButtonsRow
import app.akaread.ui.base.controller.compose.TriStateDialogField
import app.akaread.widget.TriStateCheckBox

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
    privacyVisible: Boolean = false,
    initialIncognito: Boolean = false,
    initialBiometricLocked: Boolean = false,
    showEditCategories: Boolean,
    onEditCategoriesClick: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        downloadState: TriStateCheckBox.State,
        includeState: TriStateCheckBox.State,
        incognito: Boolean,
        biometricLocked: Boolean,
    ) -> Int?,
    modifier: Modifier = Modifier,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var downloadState by remember { mutableStateOf(initialDownloadNewState) }
    var includeState by remember { mutableStateOf(initialIncludeGlobalState) }
    var incognito by remember(initialIncognito) { mutableStateOf(initialIncognito) }
    var biometricLocked by remember(initialBiometricLocked) { mutableStateOf(initialBiometricLocked) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        if (nameVisible) {
            focusRequester.requestFocus()
        }
    }

    Column(modifier = modifier.padding(top = 24.dp, bottom = 8.dp)) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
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
                shape = RoundedCornerShape(14.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp)
                        .focusRequester(focusRequester),
            )
        }
        if (downloadNewVisible || includeGlobalVisible) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
                    if (downloadNewVisible) {
                        TriStateDialogField(
                            label = stringResource(R.string.download_new_chapters),
                            state = downloadState,
                            onStateChange = { downloadState = it },
                        )
                    }
                    if (downloadNewVisible && includeGlobalVisible) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 6.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        )
                    }
                    if (includeGlobalVisible) {
                        TriStateDialogField(
                            label = stringResource(R.string.include_in_global_update),
                            state = includeState,
                            onStateChange = { includeState = it },
                        )
                    }
                }
            }
        }
        if (privacyVisible) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                    CategoryPrivacyToggleRow(
                        title = stringResource(R.string.category_incognito_mode),
                        summary = stringResource(R.string.category_incognito_mode_summary),
                        checked = incognito,
                        onCheckedChange = { incognito = it },
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    CategoryPrivacyToggleRow(
                        title = stringResource(R.string.category_biometric_lock),
                        summary = stringResource(R.string.category_biometric_lock_summary),
                        checked = biometricLocked,
                        onCheckedChange = { biometricLocked = it },
                    )
                }
            }
        }
        if (showEditCategories) {
            Spacer(modifier = Modifier.height(12.dp))
            FilledTonalButton(
                onClick = onEditCategoriesClick,
                shape = RoundedCornerShape(20.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(42.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.edit_categories),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        DialogButtonsRow(
            onCancel = onDismiss,
            onConfirm = {
                val saveError = onSave(name, downloadState, includeState, incognito, biometricLocked)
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

@Composable
private fun CategoryPrivacyToggleRow(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
