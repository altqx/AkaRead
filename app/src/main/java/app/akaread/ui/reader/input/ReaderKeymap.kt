package app.akaread.ui.reader.input

import android.view.KeyEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class ReaderKeyAction(
    val repeatsWhileHeld: Boolean = false,
) {
    NEXT_PAGE(false),
    PREVIOUS_PAGE(false),
    SCROLL_DOWN(true),
    SCROLL_UP(true),
    NEXT_CHAPTER(false),
    PREVIOUS_CHAPTER(false),
    TOGGLE_MENU(false),
    TOGGLE_BOOKMARK_PAGE(false),
    TOGGLE_BOOKMARK_CHAPTER(false),
    TOGGLE_AUTO_SCROLL(false),
    TOGGLE_CHAPTER_LIST(false),
    ZOOM_IN(true),
    ZOOM_OUT(true),
    NO_OP(false),
}

@Serializable
data class ReaderKeyChord(
    val keyCode: Int,
    val shift: Boolean = false,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
) {
    companion object {
        fun from(
            keyCode: Int,
            shift: Boolean = false,
            ctrl: Boolean = false,
            alt: Boolean = false,
        ): ReaderKeyChord =
            ReaderKeyChord(
                keyCode = keyCode,
                shift = shift,
                ctrl = ctrl,
                alt = alt,
            )
    }
}

@Serializable
data class ReaderKeymap(
    val version: Int = CURRENT_VERSION,
    val enabled: Boolean = false,
    val bindings: Map<ReaderKeyAction, List<ReaderKeyChord>> = emptyMap(),
) {
    fun resolve(chord: ReaderKeyChord): ReaderKeyAction? {
        for ((action, chords) in bindings) {
            if (chord in chords) return action
        }
        return null
    }

    fun findConflict(
        chord: ReaderKeyChord,
        excludingAction: ReaderKeyAction? = null,
    ): ReaderKeyAction? {
        for ((action, chords) in bindings) {
            if (action != excludingAction && chord in chords) {
                return action
            }
        }
        return null
    }

    fun withBinding(
        action: ReaderKeyAction,
        chord: ReaderKeyChord,
    ): ReaderKeymap {
        if (ReaderKeymapCodec.isReservedKeyCode(chord.keyCode)) {
            return this
        }
        val cleaned =
            bindings
                .mapValues { (_, list) -> list.filterNot { it == chord } }
                .filterValues { it.isNotEmpty() }
                .toMutableMap()
        val updated = (cleaned[action].orEmpty() + chord).distinct()
        cleaned[action] = updated
        return copy(bindings = cleaned)
    }

    fun withoutBinding(
        action: ReaderKeyAction,
        chord: ReaderKeyChord,
    ): ReaderKeymap {
        val existing = bindings[action] ?: return this
        val filtered = existing.filterNot { it == chord }
        val updated = bindings.toMutableMap()
        if (filtered.isEmpty()) {
            updated.remove(action)
        } else {
            updated[action] = filtered
        }
        return copy(bindings = updated)
    }

    fun totalBindingCount(): Int = bindings.values.sumOf { it.size }

    companion object {
        const val CURRENT_VERSION = 1
    }
}

enum class ReaderKeymapPreset {
    BUILT_IN,
    BLUETOOTH_CLICKER,
    EIGHT_BIT_DO_MICRO,
    EINK_PAGE_TURNER,
    ;

    fun toKeymap(): ReaderKeymap =
        when (this) {
            BUILT_IN -> ReaderKeymap(enabled = false, bindings = emptyMap())
            BLUETOOTH_CLICKER ->
                ReaderKeymap(
                    enabled = true,
                    bindings =
                        mapOf(
                            ReaderKeyAction.NEXT_PAGE to
                                listOf(
                                    ReaderKeyChord(KeyEvent.KEYCODE_VOLUME_DOWN),
                                    ReaderKeyChord(KeyEvent.KEYCODE_MEDIA_NEXT),
                                    ReaderKeyChord(KeyEvent.KEYCODE_ENTER),
                                    ReaderKeyChord(KeyEvent.KEYCODE_DPAD_DOWN),
                                ),
                            ReaderKeyAction.PREVIOUS_PAGE to
                                listOf(
                                    ReaderKeyChord(KeyEvent.KEYCODE_VOLUME_UP),
                                    ReaderKeyChord(KeyEvent.KEYCODE_MEDIA_PREVIOUS),
                                    ReaderKeyChord(KeyEvent.KEYCODE_DPAD_UP),
                                ),
                            ReaderKeyAction.TOGGLE_AUTO_SCROLL to
                                listOf(ReaderKeyChord(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)),
                            ReaderKeyAction.TOGGLE_BOOKMARK_PAGE to
                                listOf(ReaderKeyChord(KeyEvent.KEYCODE_CAMERA)),
                        ),
                )
            EIGHT_BIT_DO_MICRO ->
                ReaderKeymap(
                    enabled = true,
                    bindings =
                        mapOf(
                            ReaderKeyAction.NEXT_PAGE to
                                listOf(
                                    ReaderKeyChord(KeyEvent.KEYCODE_D),
                                    ReaderKeyChord(KeyEvent.KEYCODE_I),
                                ),
                            ReaderKeyAction.PREVIOUS_PAGE to
                                listOf(
                                    ReaderKeyChord(KeyEvent.KEYCODE_C),
                                    ReaderKeyChord(KeyEvent.KEYCODE_J),
                                ),
                            ReaderKeyAction.NEXT_CHAPTER to listOf(ReaderKeyChord(KeyEvent.KEYCODE_E)),
                            ReaderKeyAction.PREVIOUS_CHAPTER to listOf(ReaderKeyChord(KeyEvent.KEYCODE_F)),
                            ReaderKeyAction.TOGGLE_BOOKMARK_PAGE to listOf(ReaderKeyChord(KeyEvent.KEYCODE_G)),
                            ReaderKeyAction.TOGGLE_MENU to listOf(ReaderKeyChord(KeyEvent.KEYCODE_H)),
                            ReaderKeyAction.ZOOM_IN to listOf(ReaderKeyChord(KeyEvent.KEYCODE_K)),
                            ReaderKeyAction.ZOOM_OUT to listOf(ReaderKeyChord(KeyEvent.KEYCODE_M)),
                        ),
                )
            EINK_PAGE_TURNER ->
                ReaderKeymap(
                    enabled = true,
                    bindings =
                        mapOf(
                            ReaderKeyAction.NEXT_PAGE to
                                listOf(
                                    ReaderKeyChord(KeyEvent.KEYCODE_PAGE_DOWN),
                                    ReaderKeyChord(KeyEvent.KEYCODE_VOLUME_DOWN),
                                ),
                            ReaderKeyAction.PREVIOUS_PAGE to
                                listOf(
                                    ReaderKeyChord(KeyEvent.KEYCODE_PAGE_UP),
                                    ReaderKeyChord(KeyEvent.KEYCODE_VOLUME_UP),
                                ),
                        ),
                )
        }
}

object ReaderKeymapCodec {
    const val MAX_JSON_BYTES = 32 * 1024

    val RESERVED_KEY_CODES: Set<Int> =
        setOf(
            KeyEvent.KEYCODE_UNKNOWN,
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_APP_SWITCH,
            KeyEvent.KEYCODE_NOTIFICATION,
            KeyEvent.KEYCODE_BACK,
        )

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun isReservedKeyCode(keyCode: Int): Boolean = keyCode <= 0 || keyCode in RESERVED_KEY_CODES

    fun encode(keymap: ReaderKeymap): String = json.encodeToString(ReaderKeymap.serializer(), sanitize(keymap))

    fun decode(raw: String?): ReaderKeymap {
        if (raw.isNullOrBlank() || raw.encodeToByteArray().size > MAX_JSON_BYTES) {
            return ReaderKeymap()
        }
        val parsed =
            runCatching { json.decodeFromString(ReaderKeymap.serializer(), raw) }
                .getOrNull()
                ?: return ReaderKeymap()
        if (parsed.version > ReaderKeymap.CURRENT_VERSION || parsed.version < 1) {
            return ReaderKeymap()
        }
        return sanitize(parsed)
    }

    private fun sanitize(keymap: ReaderKeymap): ReaderKeymap {
        val seen = HashSet<ReaderKeyChord>()
        val cleaned = LinkedHashMap<ReaderKeyAction, List<ReaderKeyChord>>()
        for ((action, chords) in keymap.bindings) {
            val valid =
                chords.filter { chord ->
                    !isReservedKeyCode(chord.keyCode) && seen.add(chord)
                }
            if (valid.isNotEmpty()) {
                cleaned[action] = valid
            }
        }
        return ReaderKeymap(
            version = ReaderKeymap.CURRENT_VERSION,
            enabled = keymap.enabled,
            bindings = cleaned,
        )
    }
}

sealed interface KeyDispatchOutcome {
    data object PassThrough : KeyDispatchOutcome

    data object ConsumeSilently : KeyDispatchOutcome

    data class Trigger(
        val action: ReaderKeyAction,
    ) : KeyDispatchOutcome
}

object ReaderKeyDispatcher {
    private val DPAD_DIRECTION_KEYS =
        setOf(
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
        )

    fun decide(
        keymap: ReaderKeymap,
        keyCode: Int,
        isActionDown: Boolean,
        isActionUp: Boolean,
        repeatCount: Int,
        shift: Boolean = false,
        ctrl: Boolean = false,
        alt: Boolean = false,
        menuVisible: Boolean = false,
        isZoomedIn: Boolean = false,
    ): KeyDispatchOutcome {
        if (!keymap.enabled || menuVisible || ReaderKeymapCodec.isReservedKeyCode(keyCode)) {
            return KeyDispatchOutcome.PassThrough
        }
        if (isZoomedIn && keyCode in DPAD_DIRECTION_KEYS) {
            return KeyDispatchOutcome.PassThrough
        }

        val chord = ReaderKeyChord.from(keyCode = keyCode, shift = shift, ctrl = ctrl, alt = alt)
        val action = keymap.resolve(chord) ?: return KeyDispatchOutcome.PassThrough
        if (action == ReaderKeyAction.NO_OP) {
            return KeyDispatchOutcome.ConsumeSilently
        }
        if (isActionUp) {
            return KeyDispatchOutcome.ConsumeSilently
        }
        if (!isActionDown) {
            return KeyDispatchOutcome.PassThrough
        }
        return if (action.repeatsWhileHeld || repeatCount == 0) {
            KeyDispatchOutcome.Trigger(action)
        } else {
            KeyDispatchOutcome.ConsumeSilently
        }
    }
}

fun formatReaderKeyChord(chord: ReaderKeyChord): String {
    val parts = mutableListOf<String>()
    if (chord.ctrl) parts.add("Ctrl")
    if (chord.alt) parts.add("Alt")
    if (chord.shift) parts.add("Shift")
    parts.add(formatKeyCodeName(chord.keyCode))
    return parts.joinToString(" + ")
}

private fun formatKeyCodeName(keyCode: Int): String =
    when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> "Volume Up"
        KeyEvent.KEYCODE_VOLUME_DOWN -> "Volume Down"
        KeyEvent.KEYCODE_PAGE_UP -> "Page Up"
        KeyEvent.KEYCODE_PAGE_DOWN -> "Page Down"
        KeyEvent.KEYCODE_DPAD_UP -> "D-Pad Up"
        KeyEvent.KEYCODE_DPAD_DOWN -> "D-Pad Down"
        KeyEvent.KEYCODE_DPAD_LEFT -> "D-Pad Left"
        KeyEvent.KEYCODE_DPAD_RIGHT -> "D-Pad Right"
        KeyEvent.KEYCODE_DPAD_CENTER -> "D-Pad Center"
        KeyEvent.KEYCODE_ENTER -> "Enter"
        KeyEvent.KEYCODE_NUMPAD_ENTER -> "Numpad Enter"
        KeyEvent.KEYCODE_SPACE -> "Space"
        KeyEvent.KEYCODE_MEDIA_NEXT -> "Media Next"
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Media Previous"
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "Media Play/Pause"
        KeyEvent.KEYCODE_CAMERA -> "Camera"
        KeyEvent.KEYCODE_MENU -> "Menu"
        KeyEvent.KEYCODE_BUTTON_A -> "Button A"
        KeyEvent.KEYCODE_BUTTON_B -> "Button B"
        KeyEvent.KEYCODE_BUTTON_X -> "Button X"
        KeyEvent.KEYCODE_BUTTON_Y -> "Button Y"
        KeyEvent.KEYCODE_BUTTON_L1 -> "L1"
        KeyEvent.KEYCODE_BUTTON_R1 -> "R1"
        KeyEvent.KEYCODE_BUTTON_START -> "Start"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "Select"
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> ('A' + (keyCode - KeyEvent.KEYCODE_A)).toString()
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> ('0' + (keyCode - KeyEvent.KEYCODE_0)).toString()
        else ->
            runCatching { KeyEvent.keyCodeToString(keyCode) }
                .getOrNull()
                ?.removePrefix("KEYCODE_")
                ?.replace('_', ' ')
                ?.lowercase()
                ?.split(' ')
                ?.joinToString(" ") { token -> token.replaceFirstChar { it.uppercase() } }
                ?.takeIf { it.isNotBlank() }
                ?: "Key $keyCode"
    }
