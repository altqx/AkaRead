package eu.kanade.tachiyomi.ui.library.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.presentation.core.components.SheetSectionLabel
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.base.controller.compose.AddTagChip
import eu.kanade.tachiyomi.ui.base.controller.compose.DialogButtonsRow
import eu.kanade.tachiyomi.ui.base.controller.compose.DialogSpinnerField
import eu.kanade.tachiyomi.ui.base.controller.compose.TagTextField
import eu.kanade.tachiyomi.ui.library.BulkEditState
import eu.kanade.tachiyomi.ui.library.BulkSharedTag
import eu.kanade.tachiyomi.ui.library.MangaStackRecyclerView
import eu.kanade.tachiyomi.ui.library.setupMangaCoverStack
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.view.tagChipColors

private const val DEFAULT_POSITION = 0

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BulkEditMangaDialogContent(
    title: String,
    mangas: List<Manga>,
    initialState: BulkEditState,
    statusEntries: List<String>,
    seriesTypeEntries: List<String>,
    amoled: Boolean,
    onApply: (
        status: Int?,
        resetStatus: Boolean,
        seriesType: Int?,
        resetSeriesType: Boolean,
        resetTags: Boolean,
        tagsToAdd: List<String>,
        tagsToRemove: List<String>,
    ) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val initialStatusPosition =
        remember(initialState.commonStatus) {
            initialState.commonStatus
                ?.coerceIn(SManga.UNKNOWN, SManga.ON_HIATUS)
                ?.plus(1) ?: DEFAULT_POSITION
        }
    val initialSeriesTypePosition = initialState.commonSeriesType ?: DEFAULT_POSITION
    var selectedStatusPosition by remember { mutableIntStateOf(initialStatusPosition) }
    var selectedSeriesTypePosition by remember { mutableIntStateOf(initialSeriesTypePosition) }
    var resetsReadingModeVisible by remember { mutableStateOf(false) }

    val displayedTags =
        remember { mutableStateListOf<BulkSharedTag>().apply { addAll(initialState.sharedTags) } }
    val tagsToAdd = remember { mutableStateListOf<String>() }
    val tagsToRemove = remember { mutableStateListOf<String>() }
    var resetTags by remember { mutableStateOf(false) }
    var editingTag by remember { mutableStateOf(false) }
    var tagInput by remember { mutableStateOf("") }

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val tagColors = remember(view, dark, amoled) { view.tagChipColors(dark, amoled) }

    LaunchedEffect(editingTag) {
        if (editingTag) {
            focusRequester.requestFocus()
        }
    }

    fun addTag(tag: String) {
        if (displayedTags.any { it.name.equals(tag, ignoreCase = true) }) return

        val originalTags = if (resetTags) initialState.sourceSharedTags else initialState.sharedTags
        val originalTag = originalTags.find { it.name.equals(tag, ignoreCase = true) }
        if (originalTag != null) {
            tagsToRemove.removeAll { it.equals(tag, ignoreCase = true) }
            displayedTags += originalTag
            return
        }

        if (tagsToAdd.none { it.equals(tag, ignoreCase = true) }) {
            tagsToAdd += tag
        }
        displayedTags += BulkSharedTag(tag, isCustom = true, removable = true)
    }

    fun removeTag(tag: BulkSharedTag) {
        if (!tag.removable) return

        displayedTags.removeAll { it.name.equals(tag.name, ignoreCase = true) }
        val wasNew = tagsToAdd.removeAll { it.equals(tag.name, ignoreCase = true) }
        if (!wasNew && tagsToRemove.none { it.equals(tag.name, ignoreCase = true) }) {
            tagsToRemove += tag.name
        }
    }

    fun commitTagInput(closeKeyboard: Boolean) {
        if (!editingTag) return
        val newTags =
            tagInput
                .split(',')
                .map { it.trim() }
                .filter { it.isNotBlank() }
        newTags.forEach { addTag(it) }
        tagInput = ""
        editingTag = false
        if (closeKeyboard) {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    fun save() {
        commitTagInput(false)

        val resetStatus = selectedStatusPosition == statusEntries.lastIndex
        val status =
            selectedStatusPosition
                .takeIf {
                    it != DEFAULT_POSITION &&
                        it != statusEntries.lastIndex &&
                        it != initialStatusPosition
                }?.minus(1)

        val resetSeriesType = selectedSeriesTypePosition == seriesTypeEntries.lastIndex
        val seriesType =
            selectedSeriesTypePosition.takeIf {
                it != DEFAULT_POSITION &&
                    it != seriesTypeEntries.lastIndex &&
                    it != initialSeriesTypePosition
            }

        onApply(
            status,
            resetStatus,
            seriesType,
            resetSeriesType,
            resetTags,
            tagsToAdd.toList(),
            tagsToRemove.toList(),
        )
        onDismiss()
    }

    Column(modifier = modifier.imePadding()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp),
        )
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
        ) {
            AndroidView(
                factory = { context ->
                    MangaStackRecyclerView(context).apply {
                        clipToPadding = false
                        setPaddingRelative(16.dpToPx, 0, 16.dpToPx, 0)
                        setupMangaCoverStack(mangas)
                    }
                },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(165.dp)
                        .padding(bottom = 8.dp),
            )

            SheetSectionLabel(text = stringResource(R.string.options))
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DialogSpinnerField(
                    label = stringResource(R.string.status),
                    entries = statusEntries,
                    selectedIndex = selectedStatusPosition,
                    onSelect = { selectedStatusPosition = it },
                )
                DialogSpinnerField(
                    label = stringResource(R.string.series_type),
                    entries = seriesTypeEntries,
                    selectedIndex = selectedSeriesTypePosition,
                    onSelect = {
                        selectedSeriesTypePosition = it
                        resetsReadingModeVisible = it != initialSeriesTypePosition
                    },
                )
            }
            if (resetsReadingModeVisible) {
                Text(
                    text = stringResource(R.string.changing_will_reset_reading_mode_multiple),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SheetSectionLabel(text = stringResource(R.string.shared_tags))
                FilledTonalButton(
                    onClick = {
                        resetTags = true
                        tagsToAdd.clear()
                        tagsToRemove.clear()
                        displayedTags.clear()
                        displayedTags.addAll(initialState.sourceSharedTags)
                        tagInput = ""
                        editingTag = false
                    },
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.reset_tags),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
            ) {
                FlowRow(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    displayedTags.forEach { tag ->
                        val bg = Color(if (tag.isCustom) tagColors.customBackground else tagColors.defaultBackground)
                        val fg = Color(if (tag.isCustom) tagColors.customForeground else tagColors.defaultForeground)
                        InputChip(
                            selected = false,
                            onClick = { if (tag.removable) removeTag(tag) },
                            label = {
                                Text(
                                    text = tag.name,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            trailingIcon =
                                if (tag.removable) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                            colors =
                                InputChipDefaults.inputChipColors(
                                    containerColor = bg,
                                    labelColor = fg,
                                    trailingIconColor = fg,
                                ),
                            border = null,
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
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
        DialogButtonsRow(
            onCancel = onDismiss,
            onConfirm = { save() },
            confirmText = stringResource(R.string.save),
        )
    }
}
