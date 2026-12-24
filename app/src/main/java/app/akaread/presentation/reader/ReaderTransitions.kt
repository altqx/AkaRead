package app.akaread.presentation.reader

import android.content.res.Configuration
import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.akaread.R
import app.akaread.util.compose.AppComposeTheme

private const val DOWNLOAD_ICON_ID = "transition_download_icon"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChapterTransitionContent(
    modifier: Modifier = Modifier,
    upperHeader: String? = null,
    upperTitle: String? = null,
    @DrawableRes upperDownloadIconRes: Int? = null,
    lowerHeader: String? = null,
    lowerTitle: String? = null,
    @DrawableRes lowerDownloadIconRes: Int? = null,
    emptyMessage: String? = null,
    missingChaptersCount: Int = 0,
    textColor: Color = MaterialTheme.colorScheme.onBackground,
    isLoading: Boolean = false,
    errorMessage: String? = null,
    onRetry: (() -> Unit)? = null,
    showDiscussions: Boolean = false,
    onOpenDiscussions: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (emptyMessage != null) {
            Text(
                text = emptyMessage,
                style = MaterialTheme.typography.titleMedium,
                color = textColor,
                textAlign = TextAlign.Center,
            )
        } else {
            Column(horizontalAlignment = Alignment.Start) {
                if (upperHeader != null && upperTitle != null) {
                    TransitionChapterBlock(
                        header = upperHeader,
                        title = upperTitle,
                        textColor = textColor,
                        downloadIconRes = upperDownloadIconRes,
                    )
                }
                if (missingChaptersCount > 0) {
                    Spacer(modifier = Modifier.height(16.dp))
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
                            text =
                                pluralStringResource(
                                    R.plurals.missing_chapters_warning,
                                    missingChaptersCount,
                                    missingChaptersCount,
                                ),
                            style = MaterialTheme.typography.titleMedium,
                            color = textColor,
                        )
                    }
                }
                if (lowerHeader != null && lowerTitle != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    TransitionChapterBlock(
                        header = lowerHeader,
                        title = lowerTitle,
                        textColor = textColor,
                        downloadIconRes = lowerDownloadIconRes,
                    )
                }
            }
        }

        if (isLoading) {
            Spacer(modifier = Modifier.height(16.dp))
            LoadingIndicator()
            Text(
                text = stringResource(R.string.loading_pages),
                style = MaterialTheme.typography.bodyMedium,
                color = textColor,
                textAlign = TextAlign.Center,
            )
        } else if (errorMessage != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.failed_to_load_pages_, errorMessage),
                style = MaterialTheme.typography.bodyMedium,
                color = textColor,
                textAlign = TextAlign.Center,
            )
            if (onRetry != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = onRetry) {
                    Text(text = stringResource(R.string.retry))
                }
            }
        }

        if (showDiscussions && onOpenDiscussions != null) {
            Spacer(modifier = Modifier.height(16.dp))
            AssistChip(
                onClick = onOpenDiscussions,
                label = {
                    Text(
                        text = stringResource(R.string.chapter_discussions),
                        color = textColor,
                    )
                },
            )
        }
    }
}

@Composable
private fun TransitionChapterBlock(
    header: String,
    title: String,
    textColor: Color,
    @DrawableRes downloadIconRes: Int? = null,
) {
    val annotated =
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(header)
            }
            append("\n")
            append(title)
            if (downloadIconRes != null) {
                append(" ")
                appendInlineContent(DOWNLOAD_ICON_ID, "[icon]")
            }
        }
    val inlineContent =
        if (downloadIconRes != null) {
            mapOf(
                DOWNLOAD_ICON_ID to
                    InlineTextContent(
                        Placeholder(
                            width = 20.sp,
                            height = 20.sp,
                            placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
                        ),
                    ) {
                        Icon(
                            painter = painterResource(downloadIconRes),
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.fillMaxSize(),
                        )
                    },
            )
        } else {
            emptyMap()
        }
    Text(
        text = annotated,
        inlineContent = inlineContent,
        style = MaterialTheme.typography.titleMedium,
        color = textColor,
        textAlign = TextAlign.Start,
    )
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
                upperHeader = stringResource(R.string.finished_chapter),
                upperTitle = "Chapter 3",
                lowerHeader = stringResource(R.string.next_title),
                lowerTitle = "Chapter 4",
                missingChaptersCount = 1,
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
                emptyMessage = stringResource(R.string.theres_no_next_chapter),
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
