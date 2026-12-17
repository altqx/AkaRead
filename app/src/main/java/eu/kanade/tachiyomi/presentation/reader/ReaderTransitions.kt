package eu.kanade.tachiyomi.presentation.reader

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

@Composable
fun ChapterTransitionContent(
    prevChapterTitle: String?,
    nextChapterTitle: String?,
    modifier: Modifier = Modifier,
    currentChapterTitle: String? = null,
    missingText: String? = null,
    noPreviousText: String? = null,
    noNextText: String? = null,
    onClickPrev: () -> Unit = {},
    onClickNext: () -> Unit = {},
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.95f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            modifier =
                Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
            ) {
                if (prevChapterTitle != null) {
                    TransitionBlock(
                        label = stringResource(R.string.previous_title),
                        title = prevChapterTitle,
                        onClick = onClickPrev,
                    )
                } else if (noPreviousText != null) {
                    Text(
                        text = noPreviousText,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                }
                if (currentChapterTitle != null) {
                    TransitionBlock(
                        label = stringResource(R.string.current_chapter),
                        title = currentChapterTitle,
                        onClick = null,
                    )
                }
                if (missingText != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_warning_white_24dp),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = missingText,
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
                if (nextChapterTitle != null) {
                    TransitionBlock(
                        label = stringResource(R.string.next_title),
                        title = nextChapterTitle,
                        onClick = onClickNext,
                    )
                } else if (noNextText != null) {
                    Text(
                        text = noNextText,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun TransitionBlock(
    label: String,
    title: String,
    onClick: (() -> Unit)?,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
                .padding(vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun MissingChaptersContent(
    text: String,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    buttonText: String? = null,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 32.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_warning_white_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(48.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onContinue) {
                Text(buttonText ?: stringResource(android.R.string.ok))
            }
        }
    }
}

@Preview(name = "Chapter transition", showBackground = true)
@Composable
private fun ChapterTransitionPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            ChapterTransitionContent(
                prevChapterTitle = null,
                nextChapterTitle = "Chapter 4",
                currentChapterTitle = "Chapter 3",
                missingText = "Missing 1 chapter",
            )
        }
    }
}

@Preview(name = "Chapter transition (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ChapterTransitionNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            ChapterTransitionContent(
                prevChapterTitle = "Chapter 2",
                nextChapterTitle = null,
                currentChapterTitle = "Chapter 3",
                noNextText = stringResource(R.string.theres_no_next_chapter),
            )
        }
    }
}

@Preview(name = "Missing chapters", showBackground = true)
@Composable
private fun MissingChaptersPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            MissingChaptersContent(text = "Missing 2 chapters", onContinue = {})
        }
    }
}
