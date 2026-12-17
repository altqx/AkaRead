package eu.kanade.tachiyomi.presentation.reader

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

@Composable
fun ReaderSeekBar(
    progress: Float,
    onProgressChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    currentChapterTitle: String? = null,
    leftPageText: String? = null,
    rightPageText: String? = null,
    onPreviousChapter: () -> Unit = {},
    onNextChapter: () -> Unit = {},
    onProgressChangeFinished: () -> Unit = {},
    isPreviousLoading: Boolean = false,
    isNextLoading: Boolean = false,
    enabled: Boolean = true,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (currentChapterTitle != null) {
            Text(
                text = currentChapterTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
        ) {
            ReaderChapterButton(
                isLoading = isPreviousLoading,
                contentDescription = stringResource(R.string.previous_chapter),
                iconRes = R.drawable.ic_skip_previous_24,
                onClick = onPreviousChapter,
                enabled = enabled,
            )
            if (leftPageText != null) {
                Text(
                    text = leftPageText,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(32.dp),
                )
            }
            Slider(
                value = progress.coerceIn(0f, 1f),
                onValueChange = { onProgressChange(it.coerceIn(0f, 1f)) },
                onValueChangeFinished = onProgressChangeFinished,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            if (rightPageText != null) {
                Text(
                    text = rightPageText,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(32.dp),
                )
            }
            ReaderChapterButton(
                isLoading = isNextLoading,
                contentDescription = stringResource(R.string.next_chapter),
                iconRes = R.drawable.ic_skip_next_24,
                onClick = onNextChapter,
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun ReaderChapterButton(
    isLoading: Boolean,
    contentDescription: String,
    iconRes: Int,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        } else {
            IconButton(onClick = onClick, enabled = enabled) {
                Icon(painterResource(iconRes), contentDescription = contentDescription)
            }
        }
    }
}

@Preview(name = "Reader seek bar", showBackground = true)
@Composable
private fun ReaderSeekBarPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            ReaderSeekBar(
                progress = 0.35f,
                onProgressChange = {},
                currentChapterTitle = "Chapter 3",
                leftPageText = "1",
                rightPageText = "15",
            )
        }
    }
}

@Preview(name = "Reader seek bar (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ReaderSeekBarNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            ReaderSeekBar(progress = 0.35f, onProgressChange = {})
        }
    }
}
