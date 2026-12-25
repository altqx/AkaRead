package app.akaread.ui.setting.compose.readersettings

import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.ui.reader.input.ReaderKeyAction
import app.akaread.ui.reader.input.ReaderKeyChord
import app.akaread.ui.reader.input.ReaderKeymap
import app.akaread.ui.reader.input.ReaderKeymapCodec
import app.akaread.ui.reader.input.ReaderKeymapPreset
import app.akaread.ui.reader.input.formatReaderKeyChord

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderKeymapEditorDialog(
    initialKeymap: ReaderKeymap,
    onSave: (ReaderKeymap) -> Unit,
    onDismiss: () -> Unit,
) {
    var keymap by remember(initialKeymap) { mutableStateOf(initialKeymap) }
    var capturingAction by remember { mutableStateOf<ReaderKeyAction?>(null) }

    val editableActions =
        remember {
            ReaderKeyAction.entries.filter { it != ReaderKeyAction.NO_OP }
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.posture_keymap_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.posture_keymap_enable),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(R.string.posture_keymap_enable_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = keymap.enabled,
                        onCheckedChange = { keymap = keymap.copy(enabled = it) },
                    )
                }

                Text(
                    text = stringResource(R.string.posture_keymap_presets),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    AssistChip(
                        onClick = { keymap = ReaderKeymapPreset.BLUETOOTH_CLICKER.toKeymap() },
                        label = { Text(stringResource(R.string.posture_keymap_preset_clicker)) },
                    )
                    AssistChip(
                        onClick = { keymap = ReaderKeymapPreset.EIGHT_BIT_DO_MICRO.toKeymap() },
                        label = { Text(stringResource(R.string.posture_keymap_preset_8bitdo)) },
                    )
                    AssistChip(
                        onClick = { keymap = ReaderKeymapPreset.EINK_PAGE_TURNER.toKeymap() },
                        label = { Text(stringResource(R.string.posture_keymap_preset_eink)) },
                    )
                    AssistChip(
                        onClick = { keymap = ReaderKeymapPreset.BUILT_IN.toKeymap() },
                        label = { Text(stringResource(R.string.posture_keymap_preset_clear)) },
                    )
                }

                HorizontalDivider()

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                ) {
                    items(editableActions, key = { it.name }) { action ->
                        val chords = keymap.bindings[action].orEmpty()
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(action.labelRes()),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = { capturingAction = action },
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.size(4.dp))
                                    Text(stringResource(R.string.posture_keymap_bind))
                                }
                            }
                            if (chords.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    chords.forEach { chord ->
                                        InputChip(
                                            selected = true,
                                            onClick = { keymap = keymap.withoutBinding(action, chord) },
                                            label = { Text(formatReaderKeyChord(chord)) },
                                            trailingIcon = {
                                                Icon(
                                                    imageVector = Icons.Filled.Close,
                                                    contentDescription = stringResource(R.string.remove),
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(keymap)
                    onDismiss()
                },
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )

    val targetAction = capturingAction
    if (targetAction != null) {
        KeyCaptureDialog(
            action = targetAction,
            existingKeymap = keymap,
            onCaptured = { chord ->
                keymap = keymap.copy(enabled = true).withBinding(targetAction, chord)
                capturingAction = null
            },
            onDismiss = { capturingAction = null },
        )
    }
}

@Composable
private fun KeyCaptureDialog(
    action: ReaderKeyAction,
    existingKeymap: ReaderKeymap,
    onCaptured: (ReaderKeyChord) -> Unit,
    onDismiss: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    var pendingChord by remember { mutableStateOf<ReaderKeyChord?>(null) }
    var reservedKeyWarning by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val conflictAction = pendingChord?.let { existingKeymap.findConflict(it, excludingAction = action) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(action.labelRes())) },
        text = {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .focusable()
                        .onPreviewKeyEvent { keyEvent ->
                            val native = keyEvent.nativeKeyEvent
                            if (native.action != KeyEvent.ACTION_DOWN || native.repeatCount > 0) {
                                return@onPreviewKeyEvent false
                            }
                            if (native.keyCode == KeyEvent.KEYCODE_BACK) {
                                return@onPreviewKeyEvent false
                            }
                            if (isModifierOnlyKey(native.keyCode)) {
                                return@onPreviewKeyEvent true
                            }
                            if (ReaderKeymapCodec.isReservedKeyCode(native.keyCode)) {
                                reservedKeyWarning = true
                                pendingChord = null
                                return@onPreviewKeyEvent true
                            }
                            reservedKeyWarning = false
                            val chord =
                                ReaderKeyChord.from(
                                    keyCode = native.keyCode,
                                    shift = native.isShiftPressed,
                                    ctrl = native.isCtrlPressed,
                                    alt = native.isAltPressed,
                                )
                            if (existingKeymap.findConflict(chord, excludingAction = action) == null) {
                                onCaptured(chord)
                            } else {
                                pendingChord = chord
                            }
                            true
                        },
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(20.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Keyboard,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp),
                    )
                    if (pendingChord != null && conflictAction != null) {
                        Text(
                            text =
                                stringResource(
                                    R.string.posture_keymap_conflict_message,
                                    formatReaderKeyChord(pendingChord!!),
                                    stringResource(conflictAction.labelRes()),
                                ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else if (reservedKeyWarning) {
                        Text(
                            text = stringResource(R.string.posture_keymap_reserved_warning),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.posture_keymap_capture_prompt),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        },
        confirmButton = {
            if (pendingChord != null && conflictAction != null) {
                TextButton(onClick = { onCaptured(pendingChord!!) }) {
                    Text(stringResource(R.string.posture_keymap_reassign))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

private fun isModifierOnlyKey(keyCode: Int): Boolean =
    keyCode in
        setOf(
            KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_SHIFT_RIGHT,
            KeyEvent.KEYCODE_CTRL_LEFT,
            KeyEvent.KEYCODE_CTRL_RIGHT,
            KeyEvent.KEYCODE_ALT_LEFT,
            KeyEvent.KEYCODE_ALT_RIGHT,
            KeyEvent.KEYCODE_META_LEFT,
            KeyEvent.KEYCODE_META_RIGHT,
        )

@StringRes
fun ReaderKeyAction.labelRes(): Int =
    when (this) {
        ReaderKeyAction.NEXT_PAGE -> R.string.next_page
        ReaderKeyAction.PREVIOUS_PAGE -> R.string.previous_page
        ReaderKeyAction.SCROLL_DOWN -> R.string.posture_keymap_scroll_down
        ReaderKeyAction.SCROLL_UP -> R.string.posture_keymap_scroll_up
        ReaderKeyAction.NEXT_CHAPTER -> R.string.next_chapter
        ReaderKeyAction.PREVIOUS_CHAPTER -> R.string.previous_chapter
        ReaderKeyAction.TOGGLE_MENU -> R.string.posture_keymap_toggle_menu
        ReaderKeyAction.TOGGLE_BOOKMARK_PAGE -> R.string.posture_keymap_bookmark_page
        ReaderKeyAction.TOGGLE_BOOKMARK_CHAPTER -> R.string.posture_keymap_bookmark_chapter
        ReaderKeyAction.TOGGLE_AUTO_SCROLL -> R.string.posture_keymap_toggle_auto_scroll
        ReaderKeyAction.TOGGLE_CHAPTER_LIST -> R.string.posture_keymap_toggle_chapters
        ReaderKeyAction.ZOOM_IN -> R.string.posture_keymap_zoom_in
        ReaderKeyAction.ZOOM_OUT -> R.string.posture_keymap_zoom_out
        ReaderKeyAction.NO_OP -> R.string.none
    }
