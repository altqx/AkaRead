package app.akaread.ui.setting.database.compose

import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.akaread.R
import app.akaread.presentation.core.components.HostWindowBlurEffect
import app.akaread.source.LocalSource
import app.akaread.source.SourceManager
import app.akaread.source.icon
import app.akaread.ui.main.compose.rememberBlurBarsEnabled
import app.akaread.ui.setting.database.ClearDatabaseSourceItem

@Composable
fun ClearDatabaseScreen(
    items: List<ClearDatabaseSourceItem>,
    selectedSourceIds: Set<Long>,
    showClearDialog: Boolean,
    topPadding: Dp,
    bottomPadding: Dp,
    onItemClick: (ClearDatabaseSourceItem) -> Unit,
    onClearClick: () -> Unit,
    onClearDialogDismiss: () -> Unit,
    onClearConfirm: (keepReadManga: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (items.isEmpty()) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(top = topPadding, bottom = bottomPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_book_24dp),
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.database_clean),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding =
                        PaddingValues(
                            top = topPadding,
                            bottom = bottomPadding + if (selectedSourceIds.isNotEmpty()) 72.dp else 0.dp,
                        ),
                ) {
                    items(items, key = { it.source.id }) { item ->
                        ClearDatabaseSourceRow(
                            item = item,
                            selected = item.source.id in selectedSourceIds,
                            onClick = { onItemClick(item) },
                        )
                    }
                }
            }
            if (selectedSourceIds.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onClearClick,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = bottomPadding + 16.dp),
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete_24dp),
                            contentDescription = null,
                        )
                    },
                    text = { Text(text = stringResource(R.string.delete)) },
                )
            }
        }
    }
    if (showClearDialog) {
        HostWindowBlurEffect()
        val blurEnabled = rememberBlurBarsEnabled()
        var excludeRead by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = onClearDialogDismiss,
            shape = RoundedCornerShape(28.dp),
            containerColor =
                if (blurEnabled) {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            text = {
                Column {
                    Text(text = stringResource(R.string.clear_database_confirmation))
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { excludeRead = !excludeRead }
                                .padding(top = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = excludeRead,
                            onCheckedChange = null,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.clear_db_exclude_read))
                    }
                    if (!excludeRead) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_warning_white_24dp),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.clear_db_history_loss_warning),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onClearConfirm(excludeRead) }) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = onClearDialogDismiss) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun ClearDatabaseSourceRow(
    item: ClearDatabaseSourceItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clickable(onClick = onClick)
                .padding(start = 8.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SourceThumbnail(item = item)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.source.toString(),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.clear_database_source_item_count, item.mangaCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Checkbox(
            checked = selected,
            onCheckedChange = null,
        )
    }
}

@Composable
private fun SourceThumbnail(item: ClearDatabaseSourceItem) {
    when {
        item.source.id == LocalSource.ID -> {
            Image(
                painter = painterResource(R.mipmap.ic_local_source),
                contentDescription = null,
                modifier =
                    Modifier
                        .size(40.dp)
                        .padding(8.dp),
            )
        }
        item.source is SourceManager.StubSource -> {
            Spacer(modifier = Modifier.size(40.dp))
        }
        else -> {
            val drawable = remember(item.source.id) { item.source.icon() }
            if (drawable != null) {
                AndroidView(
                    factory = { context ->
                        ImageView(context).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            setImageDrawable(drawable)
                        }
                    },
                    update = { it.setImageDrawable(drawable) },
                    modifier =
                        Modifier
                            .size(40.dp)
                            .padding(8.dp),
                )
            } else {
                Spacer(modifier = Modifier.size(40.dp))
            }
        }
    }
}
