package app.akaread.ui.reader.bookmark

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.core.model.PageBookmark
import app.akaread.data.bookmark.BookmarkTag
import app.akaread.data.bookmark.PanelCropRect
import kotlin.math.roundToInt

private val BookmarkAccentPalette =
    listOf(
        0,
        0xFFE53935.toInt(),
        0xFFFB8C00.toInt(),
        0xFFFDD835.toInt(),
        0xFF43A047.toInt(),
        0xFF1E88E5.toInt(),
        0xFF8E24AA.toInt(),
    )

data class PageBookmarkDraft(
    val existingId: Long,
    val pageIndex: Int,
    val tag: BookmarkTag,
    val color: Int,
    val noteMarkdown: String,
    val panelCrop: PanelCropRect?,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PageBookmarkNoteSheetContent(
    pageIndex: Int,
    existingBookmark: PageBookmark?,
    pendingPanelCrop: PanelCropRect?,
    defaultTag: BookmarkTag,
    onSave: (PageBookmarkDraft) -> Unit,
    onDelete: (Long) -> Unit,
    onSelectPanelCrop: () -> Unit,
    onClearPanelCrop: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val initialCrop =
        pendingPanelCrop
            ?: existingBookmark?.let {
                PanelCropRect.normalizedOrNull(it.cropX, it.cropY, it.cropW, it.cropH)
            }
    var selectedTag by remember(existingBookmark?.id, pageIndex) {
        mutableStateOf(
            existingBookmark?.let { BookmarkTag.fromWireValue(it.tag) } ?: defaultTag,
        )
    }
    var selectedColor by remember(existingBookmark?.id, pageIndex) {
        mutableIntStateOf(existingBookmark?.color ?: 0)
    }
    var noteText by remember(existingBookmark?.id, pageIndex) {
        mutableStateOf(existingBookmark?.noteMarkdown.orEmpty())
    }
    var activeCrop by remember(initialCrop) {
        mutableStateOf(initialCrop)
    }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text =
                if (existingBookmark != null) {
                    stringResource(R.string.page_bookmark_edit_title, pageIndex + 1)
                } else {
                    stringResource(R.string.page_bookmark_add_title, pageIndex + 1)
                },
            style = MaterialTheme.typography.titleMedium,
        )

        Text(
            text = stringResource(R.string.page_bookmark_tag_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BookmarkTag.entries.forEach { tag ->
                FilterChip(
                    selected = selectedTag == tag,
                    onClick = { selectedTag = tag },
                    label = { Text(text = stringResource(tag.labelRes())) },
                )
            }
        }

        Text(
            text = stringResource(R.string.page_bookmark_color_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookmarkAccentPalette.forEach { argb ->
                val swatchColor =
                    if (argb == 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color(argb)
                    }
                val isSelected = selectedColor == argb
                Box(
                    modifier =
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color =
                                    if (isSelected) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                shape = CircleShape,
                            ).clickable { selectedColor = argb },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = onSelectPanelCrop) {
                Text(
                    text =
                        if (activeCrop != null) {
                            stringResource(R.string.page_bookmark_update_panel_crop)
                        } else {
                            stringResource(R.string.page_bookmark_crop_panel)
                        },
                )
            }
            activeCrop?.let { crop ->
                Text(
                    text =
                        stringResource(
                            R.string.page_bookmark_crop_dimensions,
                            (crop.width * 100f).roundToInt(),
                            (crop.height * 100f).roundToInt(),
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        activeCrop = null
                        onClearPanelCrop()
                    },
                ) {
                    Text(text = stringResource(R.string.reset))
                }
            }
        }

        OutlinedTextField(
            value = noteText,
            onValueChange = { noteText = it },
            label = { Text(text = stringResource(R.string.page_bookmark_note_label)) },
            placeholder = { Text(text = stringResource(R.string.page_bookmark_note_placeholder)) },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (existingBookmark != null && existingBookmark.id > 0L) {
                TextButton(onClick = { onDelete(existingBookmark.id) }) {
                    Text(
                        text = stringResource(R.string.delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }
            Button(
                onClick = {
                    onSave(
                        PageBookmarkDraft(
                            existingId = existingBookmark?.id ?: 0L,
                            pageIndex = pageIndex,
                            tag = selectedTag,
                            color = selectedColor,
                            noteMarkdown = noteText,
                            panelCrop = activeCrop,
                        ),
                    )
                },
            ) {
                Text(text = stringResource(R.string.save))
            }
        }
    }
}

private fun BookmarkTag.labelRes(): Int =
    when (this) {
        BookmarkTag.FAVORITE -> R.string.bookmark_tag_favorite
        BookmarkTag.THEORY -> R.string.bookmark_tag_theory
        BookmarkTag.QUESTION -> R.string.bookmark_tag_question
        BookmarkTag.IMPORTANT -> R.string.bookmark_tag_important
        BookmarkTag.QUOTE -> R.string.bookmark_tag_quote
        BookmarkTag.CUSTOM -> R.string.bookmark_tag_custom
    }
