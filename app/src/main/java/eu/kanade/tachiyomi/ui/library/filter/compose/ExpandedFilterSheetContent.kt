package eu.kanade.tachiyomi.ui.library.filter.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.library.filter.LibraryFilter

@Composable
fun ExpandedFilterSheetContent(
    filters: List<LibraryFilter>,
    tick: Int,
    onOptionSelected: (LibraryFilter, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // tick invalidates this list after an activeFilter changed in place on the model.
    LazyColumn(
        modifier =
            modifier
                .fillMaxSize()
                .navigationBarsPadding(),
    ) {
        items(
            items = filters,
            key = { filter -> System.identityHashCode(filter.tagGroup) },
        ) { filter ->
            ExpandedFilterGroup(
                filter = filter,
                tick = tick,
                onOptionSelected = { index -> onOptionSelected(filter, index) },
            )
        }
    }
}

@Composable
private fun ExpandedFilterGroup(
    filter: LibraryFilter,
    tick: Int,
    onOptionSelected: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = filter.headerName,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 12.dp, end = 12.dp, bottom = 8.dp),
        )
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val options = listOf(stringResource(R.string.all)) + filter.filters
                options.forEachIndexed { index, label ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    val activated = filter.activeFilter == index
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge,
                        color =
                            if (activated) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { onOptionSelected(index) }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}
