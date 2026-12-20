package eu.kanade.tachiyomi.presentation.core.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

@Composable
fun MangaCover(
    model: Any?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainer),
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
