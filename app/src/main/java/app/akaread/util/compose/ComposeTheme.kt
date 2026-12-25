package app.akaread.util.compose

import android.content.Context
import android.util.TypedValue
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.akaread.R
import app.akaread.di.AppGraph
import app.akaread.presentation.theme.CustomThemeCodec
import app.akaread.presentation.theme.toColoredAmoled
import app.akaread.presentation.theme.toPureBlackAmoled
import app.akaread.ui.eink.LocalTrueEinkUiPolicy
import app.akaread.ui.eink.NoRippleIndication
import app.akaread.ui.eink.TrueEinkUiPolicy
import app.akaread.ui.eink.trueEinkColorScheme
import app.akaread.ui.eink.trueEinkTypography
import app.akaread.ui.main.compose.LocalBlurBarsEnabled
import app.akaread.ui.main.compose.rememberBlurBarsEnabled
import app.akaread.util.system.isInNightMode

/**
 * Builds a Compose [ColorScheme] from [this] context's currently active XML Material3 theme
 * attributes, so Compose content stays in sync with the app's dynamic theme (Lime, TokyoNight,
 * AMOLED, etc.) without depending on a separate (and, in the case of compose-theme-adapter-3,
 * deprecated/archived) theme-adapter library.
 */
fun Context.toComposeColorScheme(): ColorScheme {
    val typedValue = TypedValue()

    fun resolveColor(
        attr: Int,
        fallback: Color,
    ): Color {
        if (!theme.resolveAttribute(attr, typedValue, true)) return fallback
        return when {
            typedValue.resourceId != 0 ->
                runCatching { Color(ContextCompat.getColor(this, typedValue.resourceId)) }
                    .getOrDefault(fallback)
            typedValue.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT ->
                Color(typedValue.data)
            else -> fallback
        }
    }

    val lightFallback = lightColorScheme()
    val surface = resolveColor(R.attr.colorSurface, lightFallback.surface)
    val isLight = ColorUtils.calculateLuminance(surface.toArgb()) > 0.5
    val base = if (isLight) lightFallback else darkColorScheme()
    val primary = resolveColor(R.attr.colorPrimary, base.primary)

    return base.copy(
        primary = primary,
        onPrimary = resolveColor(R.attr.colorOnPrimary, base.onPrimary),
        primaryContainer = resolveColor(R.attr.colorPrimaryContainer, base.primaryContainer),
        onPrimaryContainer = resolveColor(R.attr.colorOnPrimaryContainer, base.onPrimaryContainer),
        inversePrimary = resolveColor(R.attr.colorPrimaryInverse, base.inversePrimary),
        secondary = resolveColor(R.attr.colorSecondary, base.secondary),
        onSecondary = resolveColor(R.attr.colorOnSecondary, base.onSecondary),
        secondaryContainer = resolveColor(R.attr.colorSecondaryContainer, base.secondaryContainer),
        onSecondaryContainer = resolveColor(R.attr.colorOnSecondaryContainer, base.onSecondaryContainer),
        tertiary = resolveColor(R.attr.colorTertiary, base.tertiary),
        onTertiary = resolveColor(R.attr.colorOnTertiary, base.onTertiary),
        tertiaryContainer = resolveColor(R.attr.colorTertiaryContainer, base.tertiaryContainer),
        onTertiaryContainer = resolveColor(R.attr.colorOnTertiaryContainer, base.onTertiaryContainer),
        background = resolveColor(android.R.attr.colorBackground, base.background),
        onBackground = resolveColor(R.attr.colorOnBackground, base.onBackground),
        surface = surface,
        onSurface = resolveColor(R.attr.colorOnSurface, base.onSurface),
        surfaceVariant = resolveColor(R.attr.colorSurfaceVariant, base.surfaceVariant),
        onSurfaceVariant = resolveColor(R.attr.colorOnSurfaceVariant, base.onSurfaceVariant),
        surfaceTint = primary,
        inverseSurface = resolveColor(R.attr.colorSurfaceInverse, base.inverseSurface),
        inverseOnSurface = resolveColor(R.attr.colorOnSurfaceInverse, base.inverseOnSurface),
        surfaceContainer = resolveColor(R.attr.colorSurfaceContainer, base.surfaceContainer),
        surfaceContainerHigh = resolveColor(R.attr.colorSurfaceContainerHigh, base.surfaceContainerHigh),
        surfaceContainerHighest = resolveColor(R.attr.colorSurfaceContainerHighest, base.surfaceContainerHighest),
        surfaceContainerLow = resolveColor(R.attr.colorSurfaceContainerLow, base.surfaceContainerLow),
        surfaceContainerLowest = resolveColor(R.attr.colorSurfaceContainerLowest, base.surfaceContainerLowest),
        surfaceDim = resolveColor(R.attr.colorSurfaceDim, base.surfaceDim),
        surfaceBright = resolveColor(R.attr.colorSurfaceBright, base.surfaceBright),
        outline = resolveColor(R.attr.colorOutline, base.outline),
        outlineVariant = resolveColor(R.attr.colorOutlineVariant, base.outlineVariant),
        scrim = Color.Black,
        error = resolveColor(R.attr.colorError, base.error),
        onError = resolveColor(R.attr.colorOnError, base.onError),
        errorContainer = resolveColor(R.attr.colorErrorContainer, base.errorContainer),
        onErrorContainer = resolveColor(R.attr.colorOnErrorContainer, base.onErrorContainer),
    )
}

/**
 * Material 3 Expressive theme for Compose content. Colors come from the active XML theme (which is
 * itself based on Theme.Material3Expressive); motion, shapes and typography use the expressive
 * defaults so Compose components (button groups, toggle buttons, loading indicators, etc.) get the
 * spring-based expressive motion scheme.
 */
@Composable
fun AppComposeTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val uiMode = LocalConfiguration.current.uiMode
    val prefs = remember { AppGraph.get().preferencesHelper }
    val trueEinkPref = remember(prefs) { prefs.trueEinkMode() }
    val trueEinkEnabled by trueEinkPref.asFlow().collectAsState(initial = trueEinkPref.get())
    val boldTypographyPref = remember(prefs) { prefs.trueEinkBoldTypography() }
    val boldTypography by boldTypographyPref.asFlow().collectAsState(initial = boldTypographyPref.get())
    val amoledPref = remember(prefs) { prefs.themeDarkAmoled() }
    val amoledEnabled by amoledPref.asFlow().collectAsState(initial = amoledPref.get())
    val coloredAmoledPref = remember(prefs) { prefs.themeColoredAmoled() }
    val coloredAmoledEnabled by coloredAmoledPref.asFlow().collectAsState(initial = coloredAmoledPref.get())
    val customThemesPref = remember(prefs) { prefs.customThemesJson() }
    val customThemesRaw by customThemesPref.asFlow().collectAsState(initial = customThemesPref.get())
    val activeLightCustomPref = remember(prefs) { prefs.activeLightCustomThemeId() }
    val activeLightCustomId by activeLightCustomPref.asFlow().collectAsState(initial = activeLightCustomPref.get())
    val activeDarkCustomPref = remember(prefs) { prefs.activeDarkCustomThemeId() }
    val activeDarkCustomId by activeDarkCustomPref.asFlow().collectAsState(initial = activeDarkCustomPref.get())

    val einkPolicy =
        remember(trueEinkEnabled, boldTypography) {
            TrueEinkUiPolicy.create(enabled = trueEinkEnabled, boldTypography = boldTypography)
        }
    val isDark = context.isInNightMode()
    val xmlColorScheme = remember(context, uiMode) { context.toComposeColorScheme() }
    val customThemes = remember(customThemesRaw) { CustomThemeCodec.parseSavedThemes(customThemesRaw) }
    val activeCustomTheme =
        remember(customThemes, isDark, activeLightCustomId, activeDarkCustomId) {
            val activeId = if (isDark) activeDarkCustomId else activeLightCustomId
            activeId.takeIf { it.isNotEmpty() }?.let { id -> customThemes.firstOrNull { it.id == id } }
        }
    val baseColorScheme =
        remember(xmlColorScheme, activeCustomTheme, isDark, amoledEnabled, coloredAmoledEnabled) {
            val rawScheme =
                if (activeCustomTheme != null) {
                    val palette = if (isDark) activeCustomTheme.dark else activeCustomTheme.light
                    palette.toColorScheme(isDark = isDark)
                } else {
                    xmlColorScheme
                }
            when {
                !isDark || !amoledEnabled -> rawScheme
                coloredAmoledEnabled -> rawScheme.toColoredAmoled()
                activeCustomTheme != null -> rawScheme.toPureBlackAmoled()
                else -> rawScheme
            }
        }
    val colorScheme = if (einkPolicy.enabled) remember { trueEinkColorScheme() } else baseColorScheme
    val blurBarsEnabled = if (einkPolicy.enabled) false else rememberBlurBarsEnabled()
    val baseTypography = MaterialTheme.typography
    val typography =
        remember(baseTypography, einkPolicy) {
            trueEinkTypography(baseTypography, einkPolicy)
        }
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        typography = typography,
    ) {
        val providers =
            buildList {
                add(LocalContentColor provides colorScheme.onSurface)
                add(LocalBlurBarsEnabled provides blurBarsEnabled)
                add(LocalTrueEinkUiPolicy provides einkPolicy)
                if (!einkPolicy.ripplesEnabled) {
                    add(LocalIndication provides NoRippleIndication)
                }
            }
        CompositionLocalProvider(*providers.toTypedArray()) {
            content()
        }
    }
}
