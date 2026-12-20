package app.akaread.presentation.browse

import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import app.akaread.R
import app.akaread.presentation.library.FastListScrollbar
import app.akaread.util.compose.AppComposeTheme

@Immutable
data class BrowseSourceUi(
    val id: Long,
    val name: String,
    val langCode: String = "",
    val langDisplayName: String? = null,
    val iconModel: Any? = null,
    val isPinned: Boolean = false,
    val supportsLatest: Boolean = false,
)

@Immutable
data class SourceLanguageSectionUi(
    val langCode: String,
    val title: String,
    val sources: List<BrowseSourceUi>,
)

@Immutable
data class SourceListState(
    val lastUsed: BrowseSourceUi? = null,
    val pinned: List<BrowseSourceUi> = emptyList(),
    val sections: List<SourceLanguageSectionUi> = emptyList(),
    val isLoading: Boolean = false,
    val query: String = "",
    val emptyText: String? = null,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SourceListScreen(
    state: SourceListState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    nestedScrollConnection: NestedScrollConnection? = null,
    listState: LazyListState = rememberLazyListState(),
    onSourceClick: (BrowseSourceUi) -> Unit = {},
    onPinClick: (BrowseSourceUi) -> Unit = {},
    onLatestClick: (BrowseSourceUi) -> Unit = {},
    onLanguageClick: (SourceLanguageSectionUi) -> Unit = {},
    onQueryChange: ((String) -> Unit)? = null,
    onLongPress: (BrowseSourceUi) -> Unit = {},
    onSwipeHide: ((BrowseSourceUi) -> Unit)? = null,
) {
    val isEmpty = state.lastUsed == null && state.pinned.isEmpty() && state.sections.all { it.sources.isEmpty() }
    val scrollModifier =
        if (nestedScrollConnection != null) {
            Modifier.nestedScroll(nestedScrollConnection)
        } else {
            Modifier
        }

    Column(modifier = modifier.fillMaxSize()) {
        if (onQueryChange != null) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text(stringResource(R.string.global_search)) },
                singleLine = true,
            )
        }
        if (state.isLoading && !isEmpty) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (state.isLoading && isEmpty) {
            Box(
                modifier = Modifier.fillMaxSize().padding(contentPadding),
                contentAlignment = Alignment.Center,
            ) {
                LoadingIndicator()
            }
            return@Column
        }

        if (isEmpty) {
            Box(
                modifier = Modifier.fillMaxSize().padding(contentPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = state.emptyText ?: stringResource(R.string.no_results_found),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().then(scrollModifier),
                contentPadding = contentPadding,
            ) {
                state.lastUsed?.let { lastUsed ->
                    item(key = "last_used_header", contentType = "header") {
                        SourceSectionHeader(title = stringResource(R.string.last_used))
                    }
                    item(key = "last_used_${lastUsed.id}", contentType = "source") {
                    BrowseSourceRow(
                        source = lastUsed,
                        onClick = { onSourceClick(lastUsed) },
                        onPinClick = { onPinClick(lastUsed) },
                        onLatestClick = { onLatestClick(lastUsed) },
                        onLongPress = { onLongPress(lastUsed) },
                        onSwipeHide = onSwipeHide?.let { handler -> { handler(lastUsed) } },
                    )
                }
            }

            if (state.pinned.isNotEmpty()) {
                item(key = "pinned_header", contentType = "header") {
                    SourceSectionHeader(title = stringResource(R.string.pinned))
                }
                items(state.pinned, key = { "pinned_${it.id}" }, contentType = { "source" }) { source ->
                    BrowseSourceRow(
                        source = source,
                        onClick = { onSourceClick(source) },
                        onPinClick = { onPinClick(source) },
                        onLatestClick = { onLatestClick(source) },
                        onLongPress = { onLongPress(source) },
                        onSwipeHide = onSwipeHide?.let { handler -> { handler(source) } },
                    )
                }
            }

            state.sections.filter { it.sources.isNotEmpty() }.forEach { section ->
                item(key = "lang_header_${section.langCode}", contentType = "header") {
                    SourceSectionHeader(
                        title = section.title,
                        onClick = { onLanguageClick(section) },
                    )
                }
                items(section.sources, key = { "${section.langCode}_${it.id}" }, contentType = { "source" }) { source ->
                    BrowseSourceRow(
                        source = source,
                        onClick = { onSourceClick(source) },
                        onPinClick = { onPinClick(source) },
                        onLatestClick = { onLatestClick(source) },
                        onLongPress = { onLongPress(source) },
                        onSwipeHide = onSwipeHide?.let { handler -> { handler(source) } },
                    )
                }
            }
            }
            FastListScrollbar(
                listState = listState,
                topPadding = contentPadding.calculateTopPadding(),
                bottomPadding = contentPadding.calculateBottomPadding(),
            )
        }
    }
}

@Composable
private fun SourceSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    Column(
        modifier =
            modifier.fillMaxWidth().then(
                if (onClick !=
                    null
                ) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            ),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun BrowseSourceRow(
    source: BrowseSourceUi,
    onClick: () -> Unit,
    onPinClick: () -> Unit,
    onLatestClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    onLongPress: () -> Unit = {},
    onSwipeHide: (() -> Unit)? = null,
) {
    if (onSwipeHide == null) {
        BrowseSourceRowContent(
            source = source,
            onClick = onClick,
            onPinClick = onPinClick,
            onLatestClick = onLatestClick,
            modifier = modifier,
            onLongPress = onLongPress,
        )
        return
    }
    val dismissState =
        rememberSwipeToDismissBoxState(
            confirmValueChange = { value ->
                if (value == SwipeToDismissBoxValue.EndToStart) {
                    onSwipeHide.invoke()
                    false
                } else {
                    true
                }
            },
        )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            if (dismissState.dismissDirection != SwipeToDismissBoxValue.Settled) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_eye_off_24dp),
                        contentDescription = stringResource(R.string.hide),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(end = 20.dp),
                    )
                }
            }
        },
        modifier = modifier,
    ) {
        BrowseSourceRowContent(
            source = source,
            onClick = onClick,
            onPinClick = onPinClick,
            onLatestClick = onLatestClick,
            onLongPress = onLongPress,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowseSourceRowContent(
    source: BrowseSourceUi,
    onClick: () -> Unit,
    onPinClick: () -> Unit,
    onLatestClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: () -> Unit = {},
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(onClick = onClick, onLongClick = onLongPress)
                    .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(modifier = Modifier.width(12.dp))
            AsyncImage(
                model = source.iconModel,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!source.langDisplayName.isNullOrBlank()) {
                    Text(
                        text = source.langDisplayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (source.supportsLatest) {
                TextButton(onClick = onLatestClick) {
                    Text(stringResource(R.string.latest))
                }
            }
            IconButton(onClick = onPinClick) {
                Icon(
                    painter = painterResource(if (source.isPinned) R.drawable.ic_pin_24dp else R.drawable.ic_pin_outline_24dp),
                    contentDescription = stringResource(if (source.isPinned) R.string.unpin else R.string.pin),
                    tint = if (source.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun previewSourceListState() =
    SourceListState(
        lastUsed = BrowseSourceUi(id = 1, name = "MangaDex (English)", langCode = "en", langDisplayName = "English", supportsLatest = true),
        pinned =
            listOf(
                BrowseSourceUi(
                    id = 1,
                    name = "MangaDex (English)",
                    langCode = "en",
                    langDisplayName = "English",
                    isPinned = true,
                    supportsLatest = true,
                ),
                BrowseSourceUi(id = 2, name = "MangaHere (English)", langCode = "en", langDisplayName = "English", isPinned = true),
            ),
        sections =
            listOf(
                SourceLanguageSectionUi(
                    langCode = "en",
                    title = "English",
                    sources =
                        listOf(
                            BrowseSourceUi(id = 1, name = "MangaDex", langCode = "en", isPinned = true, supportsLatest = true),
                            BrowseSourceUi(id = 3, name = "Comix", langCode = "en"),
                        ),
                ),
                SourceLanguageSectionUi(
                    langCode = "ja",
                    title = "Japanese",
                    sources = listOf(BrowseSourceUi(id = 4, name = "Raw Senpai", langCode = "ja", langDisplayName = "Japanese")),
                ),
            ),
    )

@Preview(name = "SourceList", showBackground = true)
@Composable
private fun SourceListPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            SourceListScreen(state = previewSourceListState())
        }
    }
}

@Preview(name = "SourceList (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SourceListNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            SourceListScreen(state = previewSourceListState())
        }
    }
}
