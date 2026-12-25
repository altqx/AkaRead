package app.akaread.presentation.core.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import app.akaread.ui.eink.LocalTrueEinkUiPolicy
import app.akaread.ui.navigation.LocalSharedAnimatedVisibilityScope
import app.akaread.ui.navigation.LocalSharedTransitionScope
import app.akaread.util.compose.AppComposeTheme

fun Modifier.sharedCoverBounds(
    sharedElementKey: Any?,
    clipShape: Shape = RectangleShape,
): Modifier =
    if (sharedElementKey == null) {
        this
    } else {
        composed {
            val sharedTransitionScope = LocalSharedTransitionScope.current
            val animatedVisibilityScope = LocalSharedAnimatedVisibilityScope.current
            val einkEnabled = LocalTrueEinkUiPolicy.current.enabled
            if (sharedTransitionScope == null || animatedVisibilityScope == null || einkEnabled) {
                this
            } else {
                val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.geometry.Rect>()
                with(sharedTransitionScope) {
                    this@composed.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = sharedElementKey),
                        animatedVisibilityScope = animatedVisibilityScope,
                        boundsTransform = { _, _ -> spatialSpec },
                        clipInOverlayDuringTransition = OverlayClip(clipShape),
                    )
                }
            }
        }
    }

@Composable
fun MangaCover(
    model: Any?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    sharedElementKey: Any? = null,
    sharedClipShape: Shape = RectangleShape,
) {
    Box(
        modifier =
            modifier
                .sharedCoverBounds(sharedElementKey = sharedElementKey, clipShape = sharedClipShape)
                .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        AsyncImage(
            model = model,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Preview(name = "MangaCover", showBackground = true)
@Composable
private fun MangaCoverPreview() {
    AppComposeTheme {
        MangaCover(
            model = null,
            modifier = Modifier.size(width = 120.dp, height = 180.dp),
        )
    }
}

@Preview(name = "MangaCover (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun MangaCoverNightPreview() {
    AppComposeTheme {
        MangaCover(
            model = null,
            modifier = Modifier.size(width = 120.dp, height = 180.dp),
        )
    }
}
