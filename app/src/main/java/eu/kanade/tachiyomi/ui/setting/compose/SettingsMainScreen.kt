package eu.kanade.tachiyomi.ui.setting.compose

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource

data class SettingsMainEntry(
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
    val onClick: () -> Unit,
)

@Composable
fun SettingsMainScreen(
    entries: List<SettingsMainEntry>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val listState = rememberLazyListState()
    val keyToIndex =
        remember(entries) {
            buildMap {
                entries.forEachIndexed { index, entry ->
                    put(entry.titleRes.toString(), index)
                }
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val highlightedBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        items(entries, key = { it.titleRes }) { entry ->
            ClickPreferenceRow(
                modifier =
                    if (highlightedKey == entry.titleRes.toString()) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(entry.titleRes),
                icon = painterResource(entry.iconRes),
                onClick = entry.onClick,
            )
        }
    }
}
