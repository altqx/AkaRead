package app.akaread.ui.reader.bookmark

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.akaread.R

@Composable
fun PageDogEarIndicator(
    visible: Boolean,
    accentColorArgb: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
) {
    if (!visible) return
    val fillColor =
        if (accentColorArgb != 0) {
            Color(accentColorArgb)
        } else {
            MaterialTheme.colorScheme.primary
        }
    val foldColor = fillColor.copy(alpha = 0.72f)
    val shadowColor = Color.Black.copy(alpha = 0.22f)
    val description = stringResource(R.string.page_bookmark_dog_ear_description)

    Box(
        modifier =
            modifier
                .size(size)
                .semantics { contentDescription = description }
                .clickable(role = Role.Button, onClick = onClick),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = this.size.width
            val h = this.size.height

            val shadowPath =
                Path().apply {
                    moveTo(0f, 0f)
                    lineTo(w, 0f)
                    lineTo(w, h)
                    close()
                }
            drawPath(path = shadowPath, color = shadowColor)

            val outerCorner =
                Path().apply {
                    moveTo(w * 0.08f, 0f)
                    lineTo(w, 0f)
                    lineTo(w, h * 0.92f)
                    close()
                }
            drawPath(path = outerCorner, color = fillColor)

            val foldedFlap =
                Path().apply {
                    moveTo(w * 0.08f, 0f)
                    lineTo(w * 0.08f, h * 0.62f)
                    lineTo(w * 0.70f, h * 0.62f)
                    close()
                }
            drawPath(path = foldedFlap, color = foldColor)
        }
    }
}
