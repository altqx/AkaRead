package app.akaread.ui.source.browse.repos.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import app.akaread.R
import app.akaread.presentation.core.components.HostWindowBlurEffect

@Composable
fun RepoScreen(
    repos: List<RepoItemUi>,
    editingRepo: String?,
    loadingRepo: String?,
    isRefreshing: Boolean = false,
    createPrefill: String?,
    pendingDeleteItem: RepoItemUi?,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    nestedScrollConnection: NestedScrollConnection? = null,
    onStartEditing: (RepoItemUi) -> Unit,
    onCancelEditing: () -> Unit = {},
    onSubmitEditing: (RepoItemUi, String) -> Unit,
    onWebsiteClick: (RepoItemUi) -> Unit,
    onDiscordClick: (RepoItemUi) -> Unit,
    onCopyClick: (RepoItemUi) -> Unit = {},
    onDeleteRequest: (RepoItemUi) -> Unit,
    onDeleteConfirm: () -> Unit,
    onDeleteDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollModifier =
        if (nestedScrollConnection != null) {
            Modifier.nestedScroll(nestedScrollConnection)
        } else {
            Modifier
        }
    LazyColumn(
        modifier = modifier.fillMaxSize().then(scrollModifier),
        contentPadding = contentPadding,
    ) {
        if (isRefreshing) {
            item(key = "repo_refresh", contentType = "refresh") {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
        item(key = "repo_info", contentType = "info") {
            Card(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_help_24dp),
                        contentDescription = stringResource(R.string.help),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_add_repo_message),
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        items(repos, key = { it.repo }, contentType = { "repo" }) { item ->
            RepoRow(
                item = item,
                isEditing = editingRepo != null && editingRepo == item.repo,
                isLoading = loadingRepo != null && loadingRepo == item.repo,
                createPrefill = createPrefill,
                onStartEditing = { onStartEditing(item) },
                onCancelEditing = onCancelEditing,
                onSubmitEditing = { onSubmitEditing(item, it) },
                onWebsiteClick = { onWebsiteClick(item) },
                onDiscordClick = { onDiscordClick(item) },
                onCopyClick = { onCopyClick(item) },
                onDeleteRequest = { onDeleteRequest(item) },
            )
        }
    }

    if (pendingDeleteItem != null) {
        HostWindowBlurEffect()
        AlertDialog(
            onDismissRequest = onDeleteDismiss,
            title = { Text(text = stringResource(R.string.confirm_repo_deletion)) },
            text = {
                Text(
                    text =
                        stringResource(
                            R.string.delete_repo_confirmation,
                            pendingDeleteItem.metadataName ?: pendingDeleteItem.repo,
                        ),
                )
            },
            confirmButton = {
                TextButton(onClick = onDeleteConfirm) {
                    Text(text = stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = onDeleteDismiss) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RepoRow(
    item: RepoItemUi,
    isEditing: Boolean,
    isLoading: Boolean,
    createPrefill: String?,
    onStartEditing: () -> Unit,
    onCancelEditing: () -> Unit,
    onSubmitEditing: (String) -> Unit,
    onWebsiteClick: () -> Unit,
    onDiscordClick: () -> Unit,
    onCopyClick: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    val isCreate = item.isCreate
    val initialText = if (isCreate) createPrefill.orEmpty() else item.repo
    var editValue by remember(item.repo, isEditing) {
        mutableStateOf(
            TextFieldValue(
                text = initialText,
                selection = TextRange(0, initialText.length),
            ),
        )
    }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(isEditing) {
        if (isEditing) {
            focusRequester.requestFocus()
        }
    }
    val submit = {
        if (!isLoading) {
            onSubmitEditing(editValue.text)
            keyboardController?.hide()
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .heightIn(min = 56.dp)
                    .clickable(enabled = !isEditing, onClick = onStartEditing)
                    .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.width(54.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isEditing && !isCreate -> {
                        IconButton(
                            onClick = {
                                keyboardController?.hide()
                                onDeleteRequest()
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete_24dp),
                                contentDescription = stringResource(R.string.delete),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    isCreate -> {
                        Icon(
                            painter = painterResource(R.drawable.ic_add_24dp),
                            contentDescription = stringResource(R.string.action_add_repo),
                            modifier = Modifier.size(24.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        RepoIcon(iconUrl = item.iconUrl)
                    }
                }
            }

            if (isEditing) {
                BasicTextField(
                    value = editValue,
                    onValueChange = { editValue = it },
                    modifier =
                        Modifier
                            .weight(1f)
                            .focusRequester(focusRequester),
                    enabled = !isLoading,
                    singleLine = true,
                    textStyle =
                        MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                    keyboardOptions =
                        KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done,
                        ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (editValue.text.isEmpty()) {
                                Text(
                                    text = "https://.../index.min.json",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
            } else {
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp),
                ) {
                    Text(
                        text = if (isCreate) stringResource(R.string.action_add_repo) else item.title,
                        style = MaterialTheme.typography.bodyLarge,
                        color =
                            if (isCreate) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!isCreate && !item.badgeLabel.isNullOrBlank()) {
                        Text(
                            text = item.badgeLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            when {
                isLoading -> {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadingIndicator(modifier = Modifier.size(28.dp))
                    }
                }
                isEditing -> {
                    IconButton(
                        onClick = {
                            keyboardController?.hide()
                            onCancelEditing()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cancel),
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { submit() }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check_24dp),
                            contentDescription = stringResource(R.string.save),
                            modifier = Modifier.size(24.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                !isCreate -> {
                    IconButton(onClick = onWebsiteClick) {
                        Icon(
                            painter = painterResource(R.drawable.ic_open_in_webview_24dp),
                            contentDescription = stringResource(R.string.website),
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (item.discordUrl != null) {
                        IconButton(onClick = onDiscordClick) {
                            Icon(
                                painter = painterResource(R.drawable.ic_discord_24dp),
                                contentDescription = stringResource(R.string.discord),
                                modifier = Modifier.size(22.dp),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    IconButton(onClick = onCopyClick) {
                        Icon(
                            painter = painterResource(R.drawable.ic_content_copy_24dp),
                            contentDescription = stringResource(R.string.action_copy_repo_url),
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    Spacer(modifier = Modifier.width(48.dp))
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun RepoIcon(
    iconUrl: String?,
    modifier: Modifier = Modifier,
) {
    var failed by remember(iconUrl) { mutableStateOf(false) }
    if (!iconUrl.isNullOrBlank() && !failed) {
        AsyncImage(
            model = iconUrl,
            contentDescription = null,
            onError = { failed = true },
            modifier = modifier.size(24.dp).clip(MaterialTheme.shapes.extraSmall),
        )
    } else {
        Icon(
            painter = painterResource(R.drawable.ic_label_outline_24dp),
            contentDescription = null,
            modifier = modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
