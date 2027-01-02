package app.akaread.presentation.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.Locale

class CustomThemeValidationException(
    message: String,
) : IllegalArgumentException(message)

@Serializable
data class AkaCustomThemeDocument(
    val schemaVersion: Int = CustomThemeCodec.CURRENT_SCHEMA_VERSION,
    val id: String,
    val name: String,
    val author: String? = null,
    val light: AkaThemePalette,
    val dark: AkaThemePalette,
)

@Serializable
data class AkaThemePalette(
    val background: String,
    val surface: String,
    val onSurface: String,
    val primary: String,
    val secondary: String,
    val error: String = "#B3261E",
    val onPrimary: String? = null,
    val primaryContainer: String? = null,
    val onPrimaryContainer: String? = null,
    val onSecondary: String? = null,
    val secondaryContainer: String? = null,
    val onSecondaryContainer: String? = null,
    val tertiary: String? = null,
    val onTertiary: String? = null,
    val tertiaryContainer: String? = null,
    val onTertiaryContainer: String? = null,
    val surfaceContainerLow: String? = null,
    val surfaceContainer: String? = null,
    val surfaceContainerHigh: String? = null,
    val surfaceContainerHighest: String? = null,
    val surfaceVariant: String? = null,
    val onSurfaceVariant: String? = null,
    val outline: String? = null,
    val outlineVariant: String? = null,
    val readerBackground: String? = null,
) {
    fun validate(variantName: String) {
        validateHex(background, "$variantName.background")
        validateHex(surface, "$variantName.surface")
        validateHex(onSurface, "$variantName.onSurface")
        validateHex(primary, "$variantName.primary")
        validateHex(secondary, "$variantName.secondary")
        validateHex(error, "$variantName.error")
        validateOptionalHex(onPrimary, "$variantName.onPrimary")
        validateOptionalHex(primaryContainer, "$variantName.primaryContainer")
        validateOptionalHex(onPrimaryContainer, "$variantName.onPrimaryContainer")
        validateOptionalHex(onSecondary, "$variantName.onSecondary")
        validateOptionalHex(secondaryContainer, "$variantName.secondaryContainer")
        validateOptionalHex(onSecondaryContainer, "$variantName.onSecondaryContainer")
        validateOptionalHex(tertiary, "$variantName.tertiary")
        validateOptionalHex(onTertiary, "$variantName.onTertiary")
        validateOptionalHex(tertiaryContainer, "$variantName.tertiaryContainer")
        validateOptionalHex(onTertiaryContainer, "$variantName.onTertiaryContainer")
        validateOptionalHex(surfaceContainerLow, "$variantName.surfaceContainerLow")
        validateOptionalHex(surfaceContainer, "$variantName.surfaceContainer")
        validateOptionalHex(surfaceContainerHigh, "$variantName.surfaceContainerHigh")
        validateOptionalHex(surfaceContainerHighest, "$variantName.surfaceContainerHighest")
        validateOptionalHex(surfaceVariant, "$variantName.surfaceVariant")
        validateOptionalHex(onSurfaceVariant, "$variantName.onSurfaceVariant")
        validateOptionalHex(outline, "$variantName.outline")
        validateOptionalHex(outlineVariant, "$variantName.outlineVariant")
        validateOptionalHex(readerBackground, "$variantName.readerBackground")
    }

    fun toColorScheme(isDark: Boolean): ColorScheme {
        val bg = parseHexColor(background)
        val surf = parseHexColor(surface)
        val fg = parseHexColor(onSurface)
        val prim = parseHexColor(primary)
        val sec = parseHexColor(secondary)
        val err = parseHexColor(error)
        val tert = tertiary?.let(::parseHexColor) ?: blendRgb(prim, sec, 0.5f)
        val containerBlend = if (isDark) 0.24f else 0.16f

        val pContainer = primaryContainer?.let(::parseHexColor) ?: blendRgb(surf, prim, containerBlend)
        val sContainer = secondaryContainer?.let(::parseHexColor) ?: blendRgb(surf, sec, containerBlend)
        val tContainer = tertiaryContainer?.let(::parseHexColor) ?: blendRgb(surf, tert, containerBlend)
        val eContainer = blendRgb(surf, err, containerBlend)

        val scLow = surfaceContainerLow?.let(::parseHexColor) ?: blendRgb(surf, fg, if (isDark) 0.03f else 0.02f)
        val scDefault = surfaceContainer?.let(::parseHexColor) ?: blendRgb(surf, fg, if (isDark) 0.06f else 0.04f)
        val scHigh = surfaceContainerHigh?.let(::parseHexColor) ?: blendRgb(surf, fg, if (isDark) 0.10f else 0.07f)
        val scHighest = surfaceContainerHighest?.let(::parseHexColor) ?: blendRgb(surf, fg, if (isDark) 0.14f else 0.10f)
        val sVariant = surfaceVariant?.let(::parseHexColor) ?: blendRgb(surf, sec, 0.08f)
        val onSVariant = onSurfaceVariant?.let(::parseHexColor) ?: blendRgb(fg, surf, 0.22f)
        val out = outline?.let(::parseHexColor) ?: blendRgb(surf, fg, 0.55f)
        val outVariant = outlineVariant?.let(::parseHexColor) ?: blendRgb(surf, fg, 0.25f)

        val base = if (isDark) darkColorScheme() else lightColorScheme()
        return base.copy(
            primary = prim,
            onPrimary = onPrimary?.let(::parseHexColor) ?: bestInkOn(prim),
            primaryContainer = pContainer,
            onPrimaryContainer = onPrimaryContainer?.let(::parseHexColor) ?: fg,
            inversePrimary = blendRgb(prim, bg, 0.4f),
            secondary = sec,
            onSecondary = onSecondary?.let(::parseHexColor) ?: bestInkOn(sec),
            secondaryContainer = sContainer,
            onSecondaryContainer = onSecondaryContainer?.let(::parseHexColor) ?: fg,
            tertiary = tert,
            onTertiary = onTertiary?.let(::parseHexColor) ?: bestInkOn(tert),
            tertiaryContainer = tContainer,
            onTertiaryContainer = onTertiaryContainer?.let(::parseHexColor) ?: fg,
            background = bg,
            onBackground = fg,
            surface = surf,
            onSurface = fg,
            surfaceVariant = sVariant,
            onSurfaceVariant = onSVariant,
            surfaceTint = prim,
            inverseSurface = fg,
            inverseOnSurface = bg,
            surfaceContainerLowest = bg,
            surfaceContainerLow = scLow,
            surfaceContainer = scDefault,
            surfaceContainerHigh = scHigh,
            surfaceContainerHighest = scHighest,
            surfaceDim = blendRgb(surf, bg, 0.5f),
            surfaceBright = scHighest,
            outline = out,
            outlineVariant = outVariant,
            scrim = Color.Black,
            error = err,
            onError = bestInkOn(err),
            errorContainer = eContainer,
            onErrorContainer = fg,
        ).ensureReadablePairs()
    }
}

object CustomThemeCodec {
    const val CURRENT_SCHEMA_VERSION = 1
    const val MAX_DOCUMENT_BYTES = 65_536
    const val MAX_STORE_BYTES = 524_288
    const val MAX_SAVED_THEMES = 50
    const val MAX_NAME_LENGTH = 48
    const val MAX_AUTHOR_LENGTH = 48

    private val slugRegex = Regex("^[a-z0-9_-]{1,64}$")
    private val hexRegex = Regex("^#?[0-9A-Fa-f]{6}$")

    private val json =
        Json {
            encodeDefaults = true
            prettyPrint = true
            ignoreUnknownKeys = true
        }

    private val compactJson =
        Json {
            encodeDefaults = true
            prettyPrint = false
            ignoreUnknownKeys = true
        }

    private val listSerializer = ListSerializer(AkaCustomThemeDocument.serializer())

    fun parseDocument(raw: String): AkaCustomThemeDocument {
        val bytes = raw.encodeToByteArray()
        if (bytes.isEmpty() || bytes.size > MAX_DOCUMENT_BYTES) {
            throw CustomThemeValidationException("Theme JSON must be between 1 and $MAX_DOCUMENT_BYTES bytes")
        }
        val trimmed = raw.removePrefix("\uFEFF").trim()
        val parsed =
            try {
                json.decodeFromString(AkaCustomThemeDocument.serializer(), trimmed)
            } catch (e: Exception) {
                throw CustomThemeValidationException(e.message ?: "Malformed JSON")
            }
        return validateDocument(parsed)
    }

    fun encodeDocument(document: AkaCustomThemeDocument): String {
        val validated = validateDocument(document)
        val encoded = json.encodeToString(AkaCustomThemeDocument.serializer(), validated)
        if (encoded.encodeToByteArray().size > MAX_DOCUMENT_BYTES) {
            throw CustomThemeValidationException("Encoded theme exceeds $MAX_DOCUMENT_BYTES bytes")
        }
        return encoded
    }

    fun parseSavedThemes(raw: String): List<AkaCustomThemeDocument> {
        if (raw.isBlank()) return emptyList()
        if (raw.encodeToByteArray().size > MAX_STORE_BYTES) return emptyList()
        return runCatching {
            val decoded = compactJson.decodeFromString(listSerializer, raw)
            if (decoded.size > MAX_SAVED_THEMES) return emptyList()
            val validated = decoded.map(::validateDocument)
            val ids = validated.map { it.id }
            if (ids.distinct().size != ids.size) return emptyList()
            validated
        }.getOrDefault(emptyList())
    }

    fun encodeSavedThemes(themes: List<AkaCustomThemeDocument>): String {
        if (themes.size > MAX_SAVED_THEMES) {
            throw CustomThemeValidationException("Cannot store more than $MAX_SAVED_THEMES custom themes")
        }
        val validated = themes.map(::validateDocument)
        if (validated.map { it.id }.distinct().size != validated.size) {
            throw CustomThemeValidationException("Duplicate custom theme IDs are not allowed")
        }
        val encoded = compactJson.encodeToString(listSerializer, validated)
        if (encoded.encodeToByteArray().size > MAX_STORE_BYTES) {
            throw CustomThemeValidationException("Saved themes exceed $MAX_STORE_BYTES bytes")
        }
        return encoded
    }

    fun upsertTheme(
        existing: List<AkaCustomThemeDocument>,
        incoming: AkaCustomThemeDocument,
    ): List<AkaCustomThemeDocument> {
        val validated = validateDocument(incoming)
        val withoutOld = existing.filterNot { it.id == validated.id }
        if (withoutOld.size >= MAX_SAVED_THEMES) {
            throw CustomThemeValidationException("Maximum of $MAX_SAVED_THEMES custom themes reached")
        }
        return withoutOld + validated
    }

    fun removeTheme(
        existing: List<AkaCustomThemeDocument>,
        id: String,
    ): List<AkaCustomThemeDocument> = existing.filterNot { it.id == id }

    fun validateDocument(doc: AkaCustomThemeDocument): AkaCustomThemeDocument {
        if (doc.schemaVersion != CURRENT_SCHEMA_VERSION) {
            throw CustomThemeValidationException("Unsupported schemaVersion: ${doc.schemaVersion}")
        }
        val normalizedId = doc.id.trim().lowercase(Locale.ROOT)
        if (!slugRegex.matches(normalizedId)) {
            throw CustomThemeValidationException("Invalid theme id '$normalizedId' (expected [a-z0-9_-]{1,64})")
        }
        val normalizedName = doc.name.trim()
        if (normalizedName.isEmpty() || normalizedName.length > MAX_NAME_LENGTH || hasControlChars(normalizedName)) {
            throw CustomThemeValidationException("Theme name must be 1..$MAX_NAME_LENGTH printable characters")
        }
        val normalizedAuthor = doc.author?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedAuthor != null && (normalizedAuthor.length > MAX_AUTHOR_LENGTH || hasControlChars(normalizedAuthor))) {
            throw CustomThemeValidationException("Theme author must be <= $MAX_AUTHOR_LENGTH printable characters")
        }
        doc.light.validate("light")
        doc.dark.validate("dark")
        return doc.copy(
            id = normalizedId,
            name = normalizedName,
            author = normalizedAuthor,
        )
    }

    fun fromColorSchemes(
        id: String,
        name: String,
        light: ColorScheme,
        dark: ColorScheme,
        author: String? = null,
    ): AkaCustomThemeDocument =
        validateDocument(
            AkaCustomThemeDocument(
                schemaVersion = CURRENT_SCHEMA_VERSION,
                id = id,
                name = name,
                author = author,
                light = paletteFromColorScheme(light),
                dark = paletteFromColorScheme(dark),
            ),
        )

    fun slugify(raw: String): String {
        val cleaned =
            raw
                .lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9_-]+"), "-")
                .trim('-', '_')
                .take(64)
        return cleaned.ifEmpty { "custom-theme" }
    }

    private fun paletteFromColorScheme(scheme: ColorScheme): AkaThemePalette =
        AkaThemePalette(
            background = scheme.background.toHexRgb(),
            surface = scheme.surface.toHexRgb(),
            onSurface = scheme.onSurface.toHexRgb(),
            primary = scheme.primary.toHexRgb(),
            secondary = scheme.secondary.toHexRgb(),
            error = scheme.error.toHexRgb(),
            onPrimary = scheme.onPrimary.toHexRgb(),
            primaryContainer = scheme.primaryContainer.toHexRgb(),
            onPrimaryContainer = scheme.onPrimaryContainer.toHexRgb(),
            onSecondary = scheme.onSecondary.toHexRgb(),
            secondaryContainer = scheme.secondaryContainer.toHexRgb(),
            onSecondaryContainer = scheme.onSecondaryContainer.toHexRgb(),
            tertiary = scheme.tertiary.toHexRgb(),
            onTertiary = scheme.onTertiary.toHexRgb(),
            tertiaryContainer = scheme.tertiaryContainer.toHexRgb(),
            onTertiaryContainer = scheme.onTertiaryContainer.toHexRgb(),
            surfaceContainerLow = scheme.surfaceContainerLow.toHexRgb(),
            surfaceContainer = scheme.surfaceContainer.toHexRgb(),
            surfaceContainerHigh = scheme.surfaceContainerHigh.toHexRgb(),
            surfaceContainerHighest = scheme.surfaceContainerHighest.toHexRgb(),
            surfaceVariant = scheme.surfaceVariant.toHexRgb(),
            onSurfaceVariant = scheme.onSurfaceVariant.toHexRgb(),
            outline = scheme.outline.toHexRgb(),
            outlineVariant = scheme.outlineVariant.toHexRgb(),
        )

    private fun hasControlChars(text: String): Boolean = text.any { it.isISOControl() }

    internal fun isValidHex(raw: String): Boolean = hexRegex.matches(raw.trim())
}

private fun validateHex(
    value: String,
    field: String,
) {
    if (!CustomThemeCodec.isValidHex(value)) {
        throw CustomThemeValidationException("Invalid hex color '$value' for $field (expected #RRGGBB)")
    }
}

private fun validateOptionalHex(
    value: String?,
    field: String,
) {
    if (value != null) {
        validateHex(value, field)
    }
}

fun parseHexColor(hex: String): Color {
    val trimmed = hex.trim()
    if (!CustomThemeCodec.isValidHex(trimmed)) {
        throw CustomThemeValidationException("Invalid hex color '$hex'")
    }
    val digits = trimmed.removePrefix("#")
    val rgb = digits.toLong(16)
    return Color(rgb or 0xFF000000L)
}

fun Color.toHexRgb(): String = "#" + (toArgb() and 0xFFFFFF).toString(16).uppercase(Locale.ROOT).padStart(6, '0')
