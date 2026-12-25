package app.akaread.ui.reader.input

import android.view.KeyEvent
import app.akaread.data.backup.BackupConst
import app.akaread.data.preference.PreferenceKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderKeymapTest {
    @Test
    fun codecRoundtripsSanitizesReservedKeysAndDeduplicatesChords() {
        val original =
            ReaderKeymapPreset.BLUETOOTH_CLICKER
                .toKeymap()
                .withBinding(ReaderKeyAction.TOGGLE_MENU, ReaderKeyChord(KeyEvent.KEYCODE_SPACE, shift = true))

        val encoded = ReaderKeymapCodec.encode(original)
        val decoded = ReaderKeymapCodec.decode(encoded)
        assertEquals(original, decoded)

        val reservedAttempt = original.withBinding(ReaderKeyAction.NEXT_PAGE, ReaderKeyChord(KeyEvent.KEYCODE_BACK))
        assertNull(reservedAttempt.resolve(ReaderKeyChord(KeyEvent.KEYCODE_BACK)))

        val reassigned = original.withBinding(ReaderKeyAction.PREVIOUS_PAGE, ReaderKeyChord(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(ReaderKeyAction.PREVIOUS_PAGE, reassigned.resolve(ReaderKeyChord(KeyEvent.KEYCODE_MEDIA_NEXT)))
        assertNull(reassigned.findConflict(ReaderKeyChord(KeyEvent.KEYCODE_MEDIA_NEXT), excludingAction = ReaderKeyAction.PREVIOUS_PAGE))

        val rawCorruptWithReserved =
            """{"version":1,"enabled":true,"bindings":{"NEXT_PAGE":[{"keyCode":${KeyEvent.KEYCODE_BACK}},{"keyCode":${KeyEvent.KEYCODE_VOLUME_DOWN}}],"PREVIOUS_PAGE":[{"keyCode":${KeyEvent.KEYCODE_VOLUME_DOWN}}]}}"""
        val sanitized = ReaderKeymapCodec.decode(rawCorruptWithReserved)
        assertNull(sanitized.resolve(ReaderKeyChord(KeyEvent.KEYCODE_BACK)))
        assertEquals(ReaderKeyAction.NEXT_PAGE, sanitized.resolve(ReaderKeyChord(KeyEvent.KEYCODE_VOLUME_DOWN)))
        assertEquals(1, sanitized.totalBindingCount())

        assertEquals(ReaderKeymap(), ReaderKeymapCodec.decode("{invalid json"))
        assertEquals(ReaderKeymap(), ReaderKeymapCodec.decode("""{"version":99,"enabled":true}"""))
        assertEquals(ReaderKeymap(), ReaderKeymapCodec.decode("a".repeat(ReaderKeymapCodec.MAX_JSON_BYTES + 16)))
    }

    @Test
    fun dispatcherRespectsRepeatSemanticsModifiersMenuOpenZoomedPanAndActionUpConsumption() {
        val keymap =
            ReaderKeymap(
                enabled = true,
                bindings =
                    mapOf(
                        ReaderKeyAction.NEXT_PAGE to
                            listOf(
                                ReaderKeyChord(KeyEvent.KEYCODE_ENTER),
                                ReaderKeyChord(KeyEvent.KEYCODE_VOLUME_DOWN),
                                ReaderKeyChord(KeyEvent.KEYCODE_DPAD_DOWN),
                            ),
                        ReaderKeyAction.PREVIOUS_PAGE to
                            listOf(ReaderKeyChord(KeyEvent.KEYCODE_SPACE, shift = true)),
                        ReaderKeyAction.SCROLL_DOWN to
                            listOf(ReaderKeyChord(KeyEvent.KEYCODE_SPACE)),
                        ReaderKeyAction.NO_OP to
                            listOf(ReaderKeyChord(KeyEvent.KEYCODE_CAMERA)),
                    ),
            )

        assertEquals(
            KeyDispatchOutcome.Trigger(ReaderKeyAction.NEXT_PAGE),
            ReaderKeyDispatcher.decide(
                keymap = keymap,
                keyCode = KeyEvent.KEYCODE_ENTER,
                isActionDown = true,
                isActionUp = false,
                repeatCount = 0,
            ),
        )
        assertEquals(
            KeyDispatchOutcome.ConsumeSilently,
            ReaderKeyDispatcher.decide(
                keymap = keymap,
                keyCode = KeyEvent.KEYCODE_ENTER,
                isActionDown = true,
                isActionUp = false,
                repeatCount = 1,
            ),
        )
        assertEquals(
            KeyDispatchOutcome.ConsumeSilently,
            ReaderKeyDispatcher.decide(
                keymap = keymap,
                keyCode = KeyEvent.KEYCODE_VOLUME_DOWN,
                isActionDown = false,
                isActionUp = true,
                repeatCount = 0,
            ),
        )

        assertEquals(
            KeyDispatchOutcome.Trigger(ReaderKeyAction.SCROLL_DOWN),
            ReaderKeyDispatcher.decide(
                keymap = keymap,
                keyCode = KeyEvent.KEYCODE_SPACE,
                isActionDown = true,
                isActionUp = false,
                repeatCount = 4,
            ),
        )
        assertEquals(
            KeyDispatchOutcome.Trigger(ReaderKeyAction.PREVIOUS_PAGE),
            ReaderKeyDispatcher.decide(
                keymap = keymap,
                keyCode = KeyEvent.KEYCODE_SPACE,
                isActionDown = true,
                isActionUp = false,
                repeatCount = 0,
                shift = true,
            ),
        )

        assertEquals(
            KeyDispatchOutcome.PassThrough,
            ReaderKeyDispatcher.decide(
                keymap = keymap,
                keyCode = KeyEvent.KEYCODE_ENTER,
                isActionDown = true,
                isActionUp = false,
                repeatCount = 0,
                menuVisible = true,
            ),
        )
        assertEquals(
            KeyDispatchOutcome.PassThrough,
            ReaderKeyDispatcher.decide(
                keymap = keymap,
                keyCode = KeyEvent.KEYCODE_DPAD_DOWN,
                isActionDown = true,
                isActionUp = false,
                repeatCount = 0,
                isZoomedIn = true,
            ),
        )
        assertEquals(
            KeyDispatchOutcome.ConsumeSilently,
            ReaderKeyDispatcher.decide(
                keymap = keymap,
                keyCode = KeyEvent.KEYCODE_CAMERA,
                isActionDown = true,
                isActionUp = false,
                repeatCount = 0,
            ),
        )
        assertEquals(
            KeyDispatchOutcome.PassThrough,
            ReaderKeyDispatcher.decide(
                keymap = keymap.copy(enabled = false),
                keyCode = KeyEvent.KEYCODE_ENTER,
                isActionDown = true,
                isActionUp = false,
                repeatCount = 0,
            ),
        )
    }

    @Test
    fun formatChordAndBackupInclusionBehaveAsExpected() {
        assertEquals("Volume Down", formatReaderKeyChord(ReaderKeyChord(KeyEvent.KEYCODE_VOLUME_DOWN)))
        assertEquals(
            "Ctrl + Shift + Space",
            formatReaderKeyChord(ReaderKeyChord(KeyEvent.KEYCODE_SPACE, shift = true, ctrl = true)),
        )
        assertTrue(BackupConst.shouldBackupAppPreference(PreferenceKeys.readerKeymapJson, includePrivate = false))
    }
}
