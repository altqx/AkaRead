package eu.kanade.tachiyomi.data.track.comick

import java.util.Base64

internal fun String.asHidToLong(): Long {
    require(length == 8) { "HID must be 8 characters for decoding, got $length: $this" }
    val bytes = Base64.getUrlDecoder().decode(this)
    require(bytes.size == 6) { "HID must decode to 6 bytes, got ${bytes.size}: $this" }
    return bytes.fold(0L) { acc, b ->
        (acc shl 8) or (b.toLong() and 0xFF)
    }
}

internal fun Long.toHid(): String {
    require(this in 0 until (1L shl 48)) { "Long not in 48-bit range for HID conversion: $this" }
    return Base64
        .getUrlEncoder()
        .encodeToString(
            ByteArray(6) {
                (this shr (8 * (5 - it))).toByte()
            },
        )
}

internal fun parseComickHid(rawId: String): String? {
    val trimmed = rawId.trim()
    if (trimmed.length != 8) return null
    return try {
        trimmed.asHidToLong()
        trimmed
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun Int.toApiListStatus(): Int =
    when (this) {
        Comick.READING -> 1
        Comick.COMPLETED -> 2
        Comick.ON_HOLD -> 3
        Comick.DROPPED -> 4
        Comick.PLAN_TO_READ -> 5
        else -> throw NotImplementedError("Unknown status: $this")
    }

internal fun Int.fromApiListStatus(): Int =
    when (this) {
        1 -> Comick.READING
        2 -> Comick.COMPLETED
        3 -> Comick.ON_HOLD
        4 -> Comick.DROPPED
        5 -> Comick.PLAN_TO_READ
        else -> throw NotImplementedError("Unknown status: $this")
    }

class ComickMissingScopesException(
    message: String,
) : Exception(message)
