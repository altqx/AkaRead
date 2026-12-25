package app.akaread.ui.setting.compose.securitysettings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.util.storage.archive.ArchivePasswordVault
import app.akaread.util.storage.archive.SavedArchivePasswordInfo

@Composable
fun ArchivePasswordVaultDialog(
    vault: ArchivePasswordVault,
    onDismiss: () -> Unit,
) {
    var entries by remember { mutableStateOf(vault.listSavedPasswords()) }
    var bindingsCount by remember { mutableStateOf(vault.archiveBindingCount()) }
    var newLabel by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }

    fun refresh() {
        entries = vault.listSavedPasswords()
        bindingsCount = vault.archiveBindingCount()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.storage_archive_password_vault_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.storage_archive_password_bindings_count, bindingsCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = newLabel,
                    onValueChange = { newLabel = it },
                    label = { Text(stringResource(R.string.storage_archive_password_label_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text(stringResource(R.string.storage_archive_password_hint)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        if (newPassword.isNotEmpty()) {
                            val chars = newPassword.toCharArray()
                            try {
                                vault.saveGlobalPassword(chars, label = newLabel)
                            } finally {
                                chars.fill('\u0000')
                            }
                            newPassword = ""
                            newLabel = ""
                            refresh()
                        }
                    },
                    enabled = newPassword.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.storage_archive_password_add))
                }

                if (entries.isEmpty()) {
                    Text(
                        text = stringResource(R.string.storage_archive_password_vault_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(entries, key = SavedArchivePasswordInfo::id) { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = item.label.ifBlank { "••••••••" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        vault.removeGlobalPassword(item.id)
                                        refresh()
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.delete),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            if (entries.isNotEmpty() || bindingsCount > 0) {
                OutlinedButton(
                    onClick = {
                        vault.clearAll()
                        refresh()
                    },
                ) {
                    Text(stringResource(R.string.storage_archive_password_clear_all))
                }
            }
        },
    )
}
