package eu.kanade.tachiyomi.ui.manga.compose

import android.graphics.Bitmap
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.MangaCover
import eu.kanade.tachiyomi.ui.base.controller.compose.AddTagChip
import eu.kanade.tachiyomi.ui.base.controller.compose.DialogButtonsRow
import eu.kanade.tachiyomi.ui.base.controller.compose.DialogSpinnerField
import eu.kanade.tachiyomi.ui.base.controller.compose.TagChipItem
import eu.kanade.tachiyomi.ui.base.controller.compose.TagTextField
import eu.kanade.tachiyomi.util.system.isInNightMode
import eu.kanade.tachiyomi.util.view.tagChipColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditMangaDialogContent(
    coverModel: Any?,
    showResetCover: Boolean,
    onCoverClick: () -> Unit,
    onCoverLongClick: () -> Boolean,
    onResetCoverClick: () -> Unit,
    initialTitle: String,
    titleHint: String,
    titleOriginal: String?,
    initialAuthor: String,
    authorHint: String,
    authorOriginal: String?,
    initialArtist: String,
    artistHint: String,
    artistOriginal: String?,
    initialDescription: String,
    descriptionHint: String,
    descriptionOriginal: String?,
    statusEntries: List<String>,
    initialStatusPosition: Int,
    statusOriginalIndex: Int?,
    seriesTypeEntries: List<String>,
    initialSeriesTypePosition: Int,
    seriesTypeOriginalIndex: Int?,
    originalIconBitmap: Bitmap?,
    showLanguage: Boolean,
    languageEntries: List<String>,
    initialLanguagePosition: Int,
    initialTags: List<String>,
    tagIsCustom: (String) -> Boolean,
    seriesTypeForTags: (List<String>) -> Int,
    originalSeriesTypePosition: Int,
    resetTagsLabel: String,
    canResetToOriginalTags: Boolean,
    originalTags: List<String>,
    amoled: Boolean,
    onSave: (
        title: String,
        author: String,
        artist: String,
        description: String,
        tags: List<String>,
        statusPosition: Int,
        seriesTypePosition: Int?,
        languagePosition: Int,
    ) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var author by remember(initialAuthor) { mutableStateOf(initialAuthor) }
    var artist by remember(initialArtist) { mutableStateOf(initialArtist) }
    var description by remember(initialDescription) { mutableStateOf(initialDescription) }
    var statusPosition by remember { mutableIntStateOf(initialStatusPosition) }
    var seriesTypePosition by remember { mutableIntStateOf(initialSeriesTypePosition) }
    var resetsReadingModeVisible by remember { mutableStateOf(false) }
    var languagePosition by remember { mutableIntStateOf(initialLanguagePosition) }

    val tags = remember(initialTags) { mutableStateListOf<String>().apply { addAll(initialTags) } }
    var editingTag by remember { mutableStateOf(false) }
    var tagInput by remember { mutableStateOf("") }

    val scrollState = rememberScrollState()
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    val dark = LocalContext.current.isInNightMode()
    val tagColors = remember(view, dark, amoled) { view.tagChipColors(dark, amoled) }

    LaunchedEffect(editingTag) {
        if (editingTag) {
            focusRequester.requestFocus()
        }
    }

    fun applySeriesTypeForTags(currentTags: List<String>) {
        val next = seriesTypeForTags(currentTags) - 1
        seriesTypePosition = next
        resetsReadingModeVisible = next != initialSeriesTypePosition
    }

    fun commitTagInput(closeKeyboard: Boolean) {
        if (!editingTag) return
        val newTags =
            tagInput
                .split(',')
                .map { it.trim() }
                .filter { it.isNotBlank() }
        if (newTags.isNotEmpty()) {
            tags.addAll(newTags)
        }
        applySeriesTypeForTags(tags.toList())
        tagInput = ""
        editingTag = false
        if (closeKeyboard) {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    fun removeTag(tag: String) {
        tags.remove(tag)
        applySeriesTypeForTags(tags.toList())
    }

    fun save() {
        commitTagInput(false)
        onSave(
            title,
            author,
            artist,
            description,
            tags.toList(),
            statusPosition,
            if (seriesTypePosition != initialSeriesTypePosition) seriesTypePosition + 1 else null,
            languagePosition,
        )
        onDismiss()
    }

    Column(modifier = modifier.imePadding()) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier =
                    Modifier
                        .verticalScroll(scrollState)
                        .heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.78f)
                        .padding(top = 12.dp, bottom = 12.dp),
            ) {
                MangaCover(
                    model = coverModel,
                    contentDescription = stringResource(R.string.cover_of_image),
                    modifier =
                        Modifier
                            .size(width = 88.dp, height = 132.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .combinedClickable(
                                onClick = onCoverClick,
                                onLongClick = { onCoverLongClick() },
                            ),
                )
                if (showResetCover) {
                    TextButton(
                        onClick = onResetCoverClick,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) {
                        Text(text = stringResource(R.string.reset_cover))
                    }
                }
                EditMangaTextField(
                    value = title,
                    onValueChange = { title = it },
                    hint = titleHint,
                    originalText = titleOriginal,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                )
                EditMangaTextField(
                    value = author,
                    onValueChange = { author = it },
                    hint = authorHint,
                    originalText = authorOriginal,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                )
                EditMangaTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    hint = artistHint,
                    originalText = artistOriginal,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                )
                EditMangaTextField(
                    value = description,
                    onValueChange = { description = it },
                    hint = descriptionHint,
                    originalText = descriptionOriginal,
                    singleLine = false,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                )
                DialogSpinnerField(
                    label = stringResource(R.string.status),
                    entries = statusEntries,
                    selectedIndex = statusPosition,
                    onSelect = { statusPosition = it },
                    originalIndex = statusOriginalIndex,
                    originalIcon = originalIconBitmap,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 16.dp, bottom = 6.dp),
                )
                DialogSpinnerField(
                    label = stringResource(R.string.series_type),
                    entries = seriesTypeEntries,
                    selectedIndex = seriesTypePosition,
                    onSelect = {
                        seriesTypePosition = it
                        resetsReadingModeVisible = it + 1 != initialSeriesTypePosition + 1
                    },
                    originalIndex = seriesTypeOriginalIndex,
                    originalIcon = originalIconBitmap,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 16.dp),
                )
                if (resetsReadingModeVisible) {
                    Text(
                        text = stringResource(R.string.changing_will_reset_reading_mode),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 6.dp),
                    )
                }
                if (showLanguage) {
                    DialogSpinnerField(
                        label = stringResource(R.string.language),
                        entries = languageEntries,
                        selectedIndex = languagePosition,
                        onSelect = { languagePosition = it },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 16.dp),
                    )
                }
                FlowRow(
                    modifier =
                        Modifier
                            .align(Alignment.Start)
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tags.forEach { tag ->
                        TagChipItem(
                            text = tag,
                            isCustom = tagIsCustom(tag),
                            removable = true,
                            colors = tagColors,
                            onRemove = { removeTag(tag) },
                        )
                    }
                    if (!editingTag) {
                        AddTagChip(onClick = { editingTag = true })
                    } else {
                        TagTextField(
                            value = tagInput,
                            onValueChange = { tagInput = it },
                            onDone = { commitTagInput(true) },
                            onFocusLost = { commitTagInput(false) },
                            focusRequester = focusRequester,
                            modifier = Modifier.width(180.dp),
                        )
                    }
                }
                TextButton(
                    onClick = {
                        if (canResetToOriginalTags) {
                            tags.clear()
                            tags.addAll(originalTags)
                            seriesTypePosition = originalSeriesTypePosition
                            resetsReadingModeVisible = false
                        } else {
                            tags.clear()
                        }
                    },
                    modifier =
                        Modifier
                            .align(Alignment.Start)
                            .padding(start = 16.dp, end = 16.dp),
                ) {
                    Text(text = resetTagsLabel)
                }
            }
            if (scrollState.canScrollForward) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                )
            }
        }
        DialogButtonsRow(
            onCancel = onDismiss,
            onConfirm = { save() },
            confirmText = stringResource(R.string.save),
        )
    }
}

@Composable
private fun EditMangaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    originalText: String?,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(text = hint) },
        singleLine = singleLine,
        trailingIcon =
            if (originalText != null && value.isNotEmpty() && value != originalText) {
                {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(
                            imageVector = Icons.Filled.Restore,
                            contentDescription = stringResource(R.string.restore),
                        )
                    }
                }
            } else {
                null
            },
        modifier = modifier,
    )
}
