package eu.kanade.tachiyomi.ui.library.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.base.controller.compose.AddTagChip
import eu.kanade.tachiyomi.ui.base.controller.compose.DialogButtonsRow
import eu.kanade.tachiyomi.ui.base.controller.compose.DialogSpinnerField
import eu.kanade.tachiyomi.ui.base.controller.compose.TagChipItem
import eu.kanade.tachiyomi.ui.base.controller.compose.TagTextField
import eu.kanade.tachiyomi.ui.library.BulkEditState
import eu.kanade.tachiyomi.ui.library.BulkSharedTag
import eu.kanade.tachiyomi.ui.library.MangaStackRecyclerView
import eu.kanade.tachiyomi.ui.library.setupMangaCoverStack
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.system.isInNightMode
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
    val dark = LocalContext.current.isInNightMode()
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

    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp),
        )
        Column(
            modifier =
                Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.7f),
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
                        .padding(bottom = 12.dp),
            )
            DialogSpinnerField(
                label = stringResource(R.string.status),
                entries = statusEntries,
                selectedIndex = selectedStatusPosition,
                onSelect = { selectedStatusPosition = it },
                modifier = Modifier.padding(start = 18.dp, end = 16.dp, bottom = 6.dp),
            )
            DialogSpinnerField(
                label = stringResource(R.string.series_type),
                entries = seriesTypeEntries,
                selectedIndex = selectedSeriesTypePosition,
                onSelect = {
                    selectedSeriesTypePosition = it
                    resetsReadingModeVisible = it != initialSeriesTypePosition
                },
                modifier = Modifier.padding(start = 18.dp, end = 16.dp),
            )
            if (resetsReadingModeVisible) {
                Text(
                    text = stringResource(R.string.changing_will_reset_reading_mode_multiple),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 6.dp),
                )
            }
            Text(
                text = stringResource(R.string.shared_tags),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
            )
            FlowRow(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                displayedTags.forEach { tag ->
                    TagChipItem(
                        text = tag.name,
                        isCustom = tag.isCustom,
                        removable = tag.removable,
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
                    resetTags = true
                    tagsToAdd.clear()
                    tagsToRemove.clear()
                    displayedTags.clear()
                    displayedTags.addAll(initialState.sourceSharedTags)
                    tagInput = ""
                    editingTag = false
                },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp),
            ) {
                Text(text = stringResource(R.string.reset_tags))
            }
        }
        DialogButtonsRow(
            onCancel = onDismiss,
            onConfirm = { save() },
            confirmText = stringResource(R.string.save),
        )
    }
}
