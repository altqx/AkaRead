package app.akaread.ui.reader.cast

import android.graphics.Color
import kotlinx.serialization.Serializable

enum class CastMode {
    IDLE,
    EXTERNAL_DISPLAY,
    WEB_RECEIVER,
}

enum class CastFitMode(
    val wireValue: String,
) {
    FIT_SCREEN("fit_screen"),
    FIT_WIDTH("fit_width"),
    FIT_HEIGHT("fit_height"),
    ORIGINAL("original"),
    ;

    companion object {
        fun fromWire(value: String?): CastFitMode =
            entries.firstOrNull { it.wireValue == value } ?: FIT_SCREEN
    }
}

enum class CastOrientation(
    val wireValue: String,
    val degrees: Int,
) {
    NORMAL("normal", 0),
    ROTATE_90("rotate_90", 90),
    ROTATE_180("rotate_180", 180),
    ROTATE_270("rotate_270", 270),
    ;

    companion object {
        fun fromWire(value: String?): CastOrientation =
            entries.firstOrNull { it.wireValue == value } ?: NORMAL
    }
}

data class CastDisplayTarget(
    val displayId: Int,
    val name: String,
)

data class CastPresentationConfig(
    val fitMode: CastFitMode = CastFitMode.FIT_SCREEN,
    val orientation: CastOrientation = CastOrientation.NORMAL,
    val backgroundColor: Int = Color.BLACK,
)

data class CastSessionState(
    val mode: CastMode = CastMode.IDLE,
    val seriesTitle: String = "",
    val chapterName: String = "",
    val chapterId: Long = 0L,
    val pageIndex: Int = 0,
    val totalPages: Int = 0,
    val version: Long = 0L,
    val config: CastPresentationConfig = CastPresentationConfig(),
    val serverUrl: String? = null,
    val pairingToken: String? = null,
    val externalDisplayName: String? = null,
    val availableDisplays: List<CastDisplayTarget> = emptyList(),
)

enum class CastRemoteCommand {
    NEXT_PAGE,
    PREV_PAGE,
    NEXT_CHAPTER,
    PREV_CHAPTER,
    STOP,
}

@Serializable
data class CastWireStateDto(
    val seriesTitle: String,
    val chapterName: String,
    val chapterId: Long,
    val pageIndex: Int,
    val totalPages: Int,
    val version: Long,
    val fitMode: String,
    val rotationDegrees: Int,
    val backgroundHex: String,
)

data class CastPagePayload(
    val contentType: String,
    val bytes: ByteArray,
)
