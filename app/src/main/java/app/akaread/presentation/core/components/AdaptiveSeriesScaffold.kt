package app.akaread.presentation.core.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldDestinationItem
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.akaread.R

@Composable
fun <T> AdaptiveSeriesListDetailScaffold(
    selectedKey: T?,
    listContent: @Composable (isDualPane: Boolean) -> Unit,
    detailContent: @Composable (key: T) -> Unit,
    modifier: Modifier = Modifier,
    emptyDetailPlaceholder: @Composable () -> Unit = { SeriesDetailPanePlaceholder() },
) {
    val directive = calculatePaneScaffoldDirective(currentWindowAdaptiveInfo())
    val navigator =
        rememberListDetailPaneScaffoldNavigator<T>(
            scaffoldDirective = directive,
            initialDestinationHistory =
                buildList {
                    add(ThreePaneScaffoldDestinationItem(ListDetailPaneScaffoldRole.List))
                    if (selectedKey != null) {
                        add(ThreePaneScaffoldDestinationItem(ListDetailPaneScaffoldRole.Detail, selectedKey))
                    }
                },
        )
    val isDualPane =
        navigator.scaffoldValue[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Expanded &&
            navigator.scaffoldValue[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Expanded

    ListDetailPaneScaffold(
        directive = navigator.scaffoldDirective,
        value = navigator.scaffoldValue,
        modifier = modifier.fillMaxSize(),
        listPane = {
            AnimatedPane {
                listContent(isDualPane)
            }
        },
        detailPane = {
            AnimatedPane {
                if (selectedKey != null) {
                    detailContent(selectedKey)
                } else {
                    emptyDetailPlaceholder()
                }
            }
        },
    )
}

@Composable
fun SeriesDetailPanePlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.sys_adaptive_select_series_placeholder),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
