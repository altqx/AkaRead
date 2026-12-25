package app.akaread.presentation.core.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Composable
fun SearchTextField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
) {
    val textState = remember { TextFieldState(query) }
    val scrollState = rememberScrollState()
    val unacknowledgedEdits = remember { mutableListOf<String>() }
    val currentQuery by rememberUpdatedState(query)
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)

    LaunchedEffect(query) {
        val acknowledgedIndex = unacknowledgedEdits.lastIndexOf(query)
        if (acknowledgedIndex >= 0) {
            unacknowledgedEdits.subList(0, acknowledgedIndex + 1).clear()
        } else {
            unacknowledgedEdits.clear()
            if (textState.text.toString() != query) textState.setTextAndPlaceCursorAtEnd(query)
        }
    }
    LaunchedEffect(textState) {
        snapshotFlow { textState.text.toString() }.collect { text ->
            if (text != currentQuery || unacknowledgedEdits.isNotEmpty()) {
                unacknowledgedEdits += text
                currentOnQueryChange(text)
            }
        }
    }

    BasicTextField(
        state = textState,
        scrollState = scrollState,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { onSearch(textState.text.toString()) },
        decorator = { innerTextField ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (textState.text.isEmpty()) {
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                innerTextField()
            }
        },
        modifier = modifier.fadeScrollableEdges(scrollState, fadeWidth = 20.dp),
    )
}

private fun Modifier.fadeScrollableEdges(
    scrollState: ScrollState,
    fadeWidth: Dp,
): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val maxFadePx = fadeWidth.toPx()
            val startFadePx = scrollState.value.toFloat().coerceIn(0f, maxFadePx)
            val endFadePx = (scrollState.maxValue - scrollState.value).toFloat().coerceIn(0f, maxFadePx)
            val isRtl = layoutDirection == LayoutDirection.Rtl
            val leftFadePx = if (isRtl) endFadePx else startFadePx
            val rightFadePx = if (isRtl) startFadePx else endFadePx
            if (leftFadePx > 0f) {
                drawRect(
                    brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = leftFadePx),
                    size = Size(leftFadePx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (rightFadePx > 0f) {
                val fadeStart = size.width - rightFadePx
                drawRect(
                    brush = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = fadeStart, endX = size.width),
                    topLeft = Offset(fadeStart, 0f),
                    size = Size(rightFadePx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
