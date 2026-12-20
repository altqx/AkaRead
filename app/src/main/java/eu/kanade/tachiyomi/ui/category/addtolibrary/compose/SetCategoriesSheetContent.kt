package eu.kanade.tachiyomi.ui.category.addtolibrary.compose

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
            val offsetPx = with(density) { (58.dp * initialFirstSelectedIndex).roundToPx() }
            scrollState.scrollTo(offsetPx)
        }
    }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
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
    val isChecked = selection.state == TriStateCheckBox.State.CHECKED
    val isPartial = selection.state == TriStateCheckBox.State.IGNORE

    val containerColor by animateColorAsState(
        targetValue =
            when {
                isChecked -> MaterialTheme.colorScheme.secondaryContainer
                isPartial -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
                else -> MaterialTheme.colorScheme.surfaceContainer
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "catCardBg",
    )
    val contentColor by animateColorAsState(
        targetValue =
            when {
                isChecked -> MaterialTheme.colorScheme.onSecondaryContainer
                isPartial -> MaterialTheme.colorScheme.onTertiaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "catCardFg",
    )
    val border =
        when {
            isChecked -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
            isPartial -> BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f))
            else -> null
        }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = border,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Checkbox) { onStateChange(nextState) },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isChecked || isPartial) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                contentDescription = null,
                tint =
                    when {
                        isChecked -> MaterialTheme.colorScheme.primary
                        isPartial -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = selection.category.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isChecked || isPartial) FontWeight.SemiBold else FontWeight.Normal,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(12.dp))
            SelectionIndicator(state = selection.state)
        }
    }
}

@Composable
private fun SelectionIndicator(state: TriStateCheckBox.State) {
    when (state) {
        TriStateCheckBox.State.CHECKED -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        TriStateCheckBox.State.IGNORE -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiary),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        TriStateCheckBox.State.UNCHECKED -> {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.size(22.dp),
            ) {}
        }
    }
}
