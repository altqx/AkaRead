package app.akaread.ui.reader

import android.view.KeyEvent
import app.akaread.ui.main.isSearchShortcut
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderKeyEventTest {
    @Test
    fun confirmKeyClassificationExcludesSpaceSoViewerReceivesIt() {
        assertTrue(isConfirmKeyCode(KeyEvent.KEYCODE_BUTTON_A))
        assertTrue(isConfirmKeyCode(KeyEvent.KEYCODE_DPAD_CENTER))
        assertTrue(isConfirmKeyCode(KeyEvent.KEYCODE_ENTER))
        assertTrue(isConfirmKeyCode(KeyEvent.KEYCODE_NUMPAD_ENTER))

        assertFalse(isConfirmKeyCode(KeyEvent.KEYCODE_SPACE))
        assertFalse(isConfirmKeyCode(KeyEvent.KEYCODE_PAGE_DOWN))
        assertFalse(isConfirmKeyCode(KeyEvent.KEYCODE_PAGE_UP))
        assertFalse(isConfirmKeyCode(KeyEvent.KEYCODE_DPAD_LEFT))
        assertFalse(isConfirmKeyCode(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertFalse(isConfirmKeyCode(KeyEvent.KEYCODE_F))
    }

    @Test
    fun searchShortcutMatchesOnlyCtrlF() {
        assertTrue(isSearchShortcut(KeyEvent.KEYCODE_F, isCtrlPressed = true))

        assertFalse(isSearchShortcut(KeyEvent.KEYCODE_F, isCtrlPressed = false))
        assertFalse(isSearchShortcut(KeyEvent.KEYCODE_F, isCtrlPressed = true, isAltPressed = true))
        assertFalse(isSearchShortcut(KeyEvent.KEYCODE_F, isCtrlPressed = true, isMetaPressed = true))
        assertFalse(isSearchShortcut(KeyEvent.KEYCODE_G, isCtrlPressed = true))
        assertFalse(isSearchShortcut(KeyEvent.KEYCODE_SPACE, isCtrlPressed = true))
    }
}
