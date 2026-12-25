package app.akaread.ui.download

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.download.OfflineLibraryRepository
import app.akaread.data.download.OfflineLibrarySort
import app.akaread.data.download.OfflineResumeSelector
import app.akaread.data.download.OfflineSeriesItem
import app.akaread.di.fromAppGraph
import app.akaread.ui.reader.ReaderActivity
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.InfoBannerCard
import app.akaread.ui.setting.compose.rememberSettingsSurfacePalette

class OfflineLibraryController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.storage_offline_library_title

    private val offlineLibraryRepository: OfflineLibraryRepository by fromAppGraph { it.offlineLibraryRepository }

    @Composable
    override fun ComposeContent() {
        val items by offlineLibraryRepository.observeOfflineSeries().collectAsState(initial = emptyList())
        OfflineLibraryScreen(
            items = items,
            onReadOffline = { item ->
                val act = activity ?: return@OfflineLibraryScreen
                val chapterId = item.resumeChapterId ?: return@OfflineLibraryScreen
                act.startActivity(
                    ReaderActivity.newIntent(
                        context = act,
                        mangaId = item.mangaId,
                        chapterId = chapterId,
                        offlineSession = true,
                    ),
                )
            },
            contentPadding = contentPaddingValues(),
        )
    }

    override fun setupPreferenceScreen(screen: androidx.preference.PreferenceScreen) = screen
}

@Composable
fun OfflineLibraryScreen(
    items: List<OfflineSeriesItem>,
    onReadOffline: (OfflineSeriesItem) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current
    val palette = rememberSettingsSurfacePalette()
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(OfflineLibrarySort.LAST_READ) }

    val displayed =
        remember(items, sort, query) {
            OfflineResumeSelector.sortItems(items, sort, query)
        }

    val sortOptions =
        listOf(
            OfflineLibrarySort.LAST_READ to stringResource(R.string.storage_offline_sort_recent),
            OfflineLibrarySort.TITLE to stringResource(R.string.storage_offline_sort_title),
            OfflineLibrarySort.CHAPTER_COUNT to stringResource(R.string.storage_offline_sort_chapters),
            OfflineLibrarySort.STORAGE_SIZE to stringResource(R.string.storage_offline_sort_size),
        )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
                start = 16.dp,
                end = 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.storage_offline_library_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item(key = "sort_chips") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sortOptions, key = { it.first.name }) { (option, label) ->
                    FilterChip(
                        selected = sort == option,
                        onClick = { sort = option },
                        label = { Text(label) },
                    )
                }
            }
        }

        if (displayed.isEmpty()) {
            item(key = "empty") {
                InfoBannerCard(text = stringResource(R.string.storage_offline_library_empty))
            }
        } else {
            items(displayed, key = { it.mangaId }) { item ->
                val sizeLabel =
                    remember(item.totalBytes) {
                        if (item.totalBytes > 0L) Formatter.formatFileSize(context, item.totalBytes) else ""
                    }
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = palette.card,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitle =
                                if (sizeLabel.isNotEmpty()) {
                                    stringResource(R.string.storage_breakdown_series_meta, item.downloadedChapterCount, sizeLabel)
                                } else {
                                    "${item.downloadedChapterCount}"
                                }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            item.resumeChapterName?.let { nextName ->
                                Text(
                                    text = nextName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (item.resumeChapterId != null) {
                            Button(onClick = { onReadOffline(item) }) {
                                Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
                                Text(
                                    text = stringResource(R.string.storage_offline_library_read_action),
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
