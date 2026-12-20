package eu.kanade.tachiyomi.ui.manga.compose

import android.os.Bundle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.DatabaseHelper
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.presentation.manga.DescriptionMarkdownParser
import eu.kanade.tachiyomi.presentation.manga.MangaDescriptionMarkdown
import eu.kanade.tachiyomi.ui.base.controller.compose.ComposeDialogController
import eu.kanade.tachiyomi.ui.manga.MangaDetailsController
import eu.kanade.tachiyomi.util.system.launchIO
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class MangaNotesDialog : ComposeDialogController {
    private val manga: Manga
    private val db: DatabaseHelper = Injekt.get()
    private val saveMutex = Mutex()
    private val initialNotes: String
    private var lastSavedNotes: String

    private val detailsController: MangaDetailsController?
        get() = targetController as? MangaDetailsController

    constructor(target: MangaDetailsController, manga: Manga) : super(
        Bundle().apply {
            putLong(KEY_MANGA, manga.id!!)
        },
    ) {
        targetController = target
        this.manga = manga
        this.initialNotes = manga.notes
        this.lastSavedNotes = manga.notes
    }

    @Suppress("unused")
    constructor(bundle: Bundle) : super(bundle) {
        manga =
            db
                .getManga(bundle.getLong(KEY_MANGA))
                .executeAsBlocking()!!
        initialNotes = manga.notes
        lastSavedNotes = manga.notes
    }

    @Composable
    override fun DialogContent() {
        val uriHandler = LocalUriHandler.current
        MangaNotesDialogContent(
            mangaTitle = manga.title,
            initialNotes = initialNotes,
            onSave = ::saveNotes,
            onOpenUrl = { url ->
                DescriptionMarkdownParser.sanitizeUrl(url)?.let { safeUrl ->
                    runCatching { uriHandler.openUri(safeUrl) }
                }
            },
            onDismiss = { dismissShowingDialog() },
        )
    }

    private fun saveNotes(content: String) {
        if (content == lastSavedNotes) return
        lastSavedNotes = content
        manga.notes = content
        detailsController?.onNotesUpdated(content)
        launchIO {
            saveMutex.withLock {
                db.updateMangaNotes(manga).executeAsBlocking()
            }
        }
    }

    private companion object {
        const val KEY_MANGA = "manga_id"
    }
}

@OptIn(FlowPreview::class)
@Composable
private fun MangaNotesDialogContent(
    mangaTitle: String,
    initialNotes: String,
    onSave: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var textValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = initialNotes,
                selection = TextRange(initialNotes.length),
            ),
        )
    }
    var previewMode by remember { mutableStateOf(false) }
    val latestText by rememberUpdatedState(textValue.text)
    val latestOnSave by rememberUpdatedState(onSave)
    val focusRequester = remember { FocusRequester() }
    val maxEditorHeight = LocalConfiguration.current.screenHeightDp.dp * 0.45f

    LaunchedEffect(Unit) {
        snapshotFlow { textValue.text }
            .drop(1)
            .debounce(300L)
            .distinctUntilChanged()
            .collect { latestOnSave(it) }
    }

    LaunchedEffect(previewMode) {
        if (!previewMode) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            latestOnSave(latestText)
        }
    }

    val parsedPreview =
        remember(previewMode, textValue.text) {
            if (previewMode && textValue.text.isNotBlank()) {
                DescriptionMarkdownParser.parse(textValue.text)
            } else {
                emptyList()
            }
        }

    Column(modifier = modifier.imePadding()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.action_edit_notes),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (mangaTitle.isNotBlank()) {
                    Text(
                        text = mangaTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            FilterChip(
                selected = previewMode,
                onClick = { previewMode = !previewMode },
                label = {
                    Text(
                        text = stringResource(if (previewMode) R.string.edit else R.string.notes_preview),
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (previewMode) Icons.Outlined.Edit else Icons.Outlined.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                modifier = Modifier.padding(start = 8.dp),
            )
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .heightIn(min = 180.dp, max = maxEditorHeight),
        ) {
            if (previewMode) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (parsedPreview.isNotEmpty()) {
                        MangaDescriptionMarkdown(
                            blocks = parsedPreview,
                            textColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            titleColor = MaterialTheme.colorScheme.onSurface,
                            linkColor = MaterialTheme.colorScheme.primary,
                            renderImages = true,
                            onOpenUrl = onOpenUrl,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.notes_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    }
                }
            } else {
                TextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    placeholder = {
                        Text(text = stringResource(R.string.notes_placeholder))
                    },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent,
                        ),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            LazyRow(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
                item {
                    FormatToolbarButton(
                        icon = Icons.Outlined.FormatBold,
                        contentDescription = stringResource(R.string.notes_format_bold),
                        enabled = !previewMode,
                        onClick = { textValue = toggleInlineMarkdown(textValue, "**") },
                    )
                }
                item {
                    FormatToolbarButton(
                        icon = Icons.Outlined.FormatItalic,
                        contentDescription = stringResource(R.string.notes_format_italic),
                        enabled = !previewMode,
                        onClick = { textValue = toggleInlineMarkdown(textValue, "*") },
                    )
                }
                item {
                    FormatToolbarButton(
                        icon = Icons.Outlined.FormatStrikethrough,
                        contentDescription = stringResource(R.string.notes_format_strikethrough),
                        enabled = !previewMode,
                        onClick = { textValue = toggleInlineMarkdown(textValue, "~~") },
                    )
                }
                item {
                    VerticalDivider(
                        modifier =
                            Modifier
                                .padding(horizontal = 4.dp)
                                .height(20.dp),
                    )
                }
                item {
                    FormatToolbarButton(
                        icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                        contentDescription = stringResource(R.string.notes_format_bullet_list),
                        enabled = !previewMode,
                        onClick = { textValue = toggleLineList(textValue, ordered = false) },
                    )
                }
                item {
                    FormatToolbarButton(
                        icon = Icons.Outlined.FormatListNumbered,
                        contentDescription = stringResource(R.string.notes_format_numbered_list),
                        enabled = !previewMode,
                        onClick = { textValue = toggleLineList(textValue, ordered = true) },
                    )
                }
            }

            Text(
                text = textValue.text.length.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        Row(
            horizontalArrangement = Arrangement.End,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            TextButton(
                onClick = {
                    latestOnSave(latestText)
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.save))
            }
        }
    }
}

@Composable
private fun FormatToolbarButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val tint =
        if (enabled) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Transparent)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

private val BulletPrefixRegex = Regex("^[-*+]\\s+")
private val NumberedPrefixRegex = Regex("^\\d+\\.\\s+")

internal fun toggleInlineMarkdown(
    value: TextFieldValue,
    marker: String,
): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(start, text.length)
    val selected = text.substring(start, end)
    val markerLength = marker.length

    if (start >= markerLength &&
        end + markerLength <= text.length &&
        text.substring(start - markerLength, start) == marker &&
        text.substring(end, end + markerLength) == marker
    ) {
        val unwrapped = text.removeRange(end, end + markerLength).removeRange(start - markerLength, start)
        return TextFieldValue(
            text = unwrapped,
            selection = TextRange(start - markerLength, end - markerLength),
        )
    }

    if (selected.length >= markerLength * 2 &&
        selected.startsWith(marker) &&
        selected.endsWith(marker)
    ) {
        val inner = selected.substring(markerLength, selected.length - markerLength)
        return TextFieldValue(
            text = text.replaceRange(start, end, inner),
            selection = TextRange(start, start + inner.length),
        )
    }

    val wrapped = "$marker$selected$marker"
    val nextSelection =
        if (start == end) {
            TextRange(start + markerLength)
        } else {
            TextRange(start + markerLength, end + markerLength)
        }
    return TextFieldValue(
        text = text.replaceRange(start, end, wrapped),
        selection = nextSelection,
    )
}

internal fun toggleLineList(
    value: TextFieldValue,
    ordered: Boolean,
): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(start, text.length)
    val lineStart =
        if (start == 0) {
            0
        } else {
            val prevNewline = text.lastIndexOf('\n', start - 1)
            if (prevNewline < 0) 0 else prevNewline + 1
        }
    val lineEnd =
        text.indexOf('\n', end).let { index ->
            if (index < 0) text.length else index
        }

    val lines = text.substring(lineStart, lineEnd).split('\n')
    val targetRegex = if (ordered) NumberedPrefixRegex else BulletPrefixRegex
    val otherRegex = if (ordered) BulletPrefixRegex else NumberedPrefixRegex
    val nonBlankLines = lines.filter { it.isNotBlank() }
    val allPrefixed = nonBlankLines.isNotEmpty() && nonBlankLines.all { targetRegex.containsMatchIn(it) }

    var counter = 1
    val transformedLines =
        lines.map { line ->
            when {
                allPrefixed -> line.replaceFirst(targetRegex, "")
                line.isBlank() && lines.size > 1 -> line
                else -> {
                    val stripped = line.replaceFirst(targetRegex, "").replaceFirst(otherRegex, "")
                    val prefix = if (ordered) "${counter++}. " else "- "
                    "$prefix$stripped"
                }
            }
        }
    val replacement = transformedLines.joinToString("\n")
    val nextSelection =
        if (start == end) {
            TextRange(lineStart + replacement.length)
        } else {
            TextRange(lineStart, lineStart + replacement.length)
        }
    return TextFieldValue(
        text = text.replaceRange(lineStart, lineEnd, replacement),
        selection = nextSelection,
    )
}
