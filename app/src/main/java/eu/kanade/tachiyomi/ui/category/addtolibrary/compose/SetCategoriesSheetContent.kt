package eu.kanade.tachiyomi.ui.category.addtolibrary.compose

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.data.database.models.Category
import eu.kanade.tachiyomi.widget.TriStateCheckBox

data class CategorySelection(
    val category: Category,
    val state: TriStateCheckBox.State,
    val skipInversed: Boolean,
)

@Composable
fun SetCategoriesSheetContent(
    selections: List<CategorySelection>,
    scrollState: ScrollState,
    firstSelectedIndex: Int,
    onStateChange: (Category, TriStateCheckBox.State) -> Unit,
    modifier: Modifier = Modifier,
) {
    val initialFirstSelectedIndex = remember { firstSelectedIndex }
    val density = LocalDensity.current
    LaunchedEffect(initialFirstSelectedIndex) {
        if (initialFirstSelectedIndex > 0) {
            val offsetPx = with(density) { (48.dp * initialFirstSelectedIndex).roundToPx() }
            scrollState.scrollTo(offsetPx)
        }
    }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(scrollState),
    ) {
        selections.forEach { selection ->
            CategorySelectionRow(
                selection = selection,
                onStateChange = { onStateChange(selection.category, it) },
            )
        }
    }
}

@Composable
private fun CategorySelectionRow(
    selection: CategorySelection,
    onStateChange: (TriStateCheckBox.State) -> Unit,
) {
    val nextState =
        when (selection.state) {
            TriStateCheckBox.State.UNCHECKED -> TriStateCheckBox.State.CHECKED
            TriStateCheckBox.State.CHECKED ->
                if (selection.skipInversed) {
                    TriStateCheckBox.State.UNCHECKED
                } else {
                    TriStateCheckBox.State.IGNORE
                }
            TriStateCheckBox.State.IGNORE -> TriStateCheckBox.State.UNCHECKED
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clickable(role = Role.Checkbox) { onStateChange(nextState) }
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TriStateCheckbox(
            state =
                when (selection.state) {
                    TriStateCheckBox.State.CHECKED -> ToggleableState.On
                    TriStateCheckBox.State.IGNORE -> ToggleableState.Indeterminate
                    TriStateCheckBox.State.UNCHECKED -> ToggleableState.Off
                },
            onClick = null,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = selection.category.name,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
