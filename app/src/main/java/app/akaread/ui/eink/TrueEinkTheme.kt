package app.akaread.ui.eink

import android.app.Activity
import android.app.Dialog
import android.os.Build
import android.view.View
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

val LocalTrueEinkUiPolicy = staticCompositionLocalOf { TrueEinkUiPolicy.DISABLED }

object TrueEinkColors {
    val Paper = Color(TrueEinkUiPolicy.PURE_WHITE_ARGB)
    val Ink = Color(TrueEinkUiPolicy.PURE_BLACK_ARGB)
    val BorderWidth: Dp = TrueEinkUiPolicy.DEFAULT_BORDER_DP.dp
}

fun trueEinkColorScheme(): ColorScheme =
    lightColorScheme(
        primary = TrueEinkColors.Ink,
        onPrimary = TrueEinkColors.Paper,
        primaryContainer = TrueEinkColors.Paper,
        onPrimaryContainer = TrueEinkColors.Ink,
        inversePrimary = TrueEinkColors.Paper,
        secondary = TrueEinkColors.Ink,
        onSecondary = TrueEinkColors.Paper,
        secondaryContainer = TrueEinkColors.Paper,
        onSecondaryContainer = TrueEinkColors.Ink,
        tertiary = TrueEinkColors.Ink,
        onTertiary = TrueEinkColors.Paper,
        tertiaryContainer = TrueEinkColors.Paper,
        onTertiaryContainer = TrueEinkColors.Ink,
        background = TrueEinkColors.Paper,
        onBackground = TrueEinkColors.Ink,
        surface = TrueEinkColors.Paper,
        onSurface = TrueEinkColors.Ink,
        surfaceVariant = TrueEinkColors.Paper,
        onSurfaceVariant = TrueEinkColors.Ink,
        surfaceTint = Color.Transparent,
        inverseSurface = TrueEinkColors.Ink,
        inverseOnSurface = TrueEinkColors.Paper,
        surfaceContainer = TrueEinkColors.Paper,
        surfaceContainerHigh = TrueEinkColors.Paper,
        surfaceContainerHighest = TrueEinkColors.Paper,
        surfaceContainerLow = TrueEinkColors.Paper,
        surfaceContainerLowest = TrueEinkColors.Paper,
        surfaceDim = TrueEinkColors.Paper,
        surfaceBright = TrueEinkColors.Paper,
        outline = TrueEinkColors.Ink,
        outlineVariant = TrueEinkColors.Ink,
        scrim = Color.Transparent,
        error = TrueEinkColors.Ink,
        onError = TrueEinkColors.Paper,
        errorContainer = TrueEinkColors.Paper,
        onErrorContainer = TrueEinkColors.Ink,
    )

fun trueEinkTypography(
    base: Typography,
    policy: TrueEinkUiPolicy,
): Typography {
    if (!policy.enabled) return base

    fun TextStyle.enforceEink(): TextStyle {
        val nextFontSize: TextUnit =
            if (fontSize.isSpecified && fontSize.isSp) {
                policy.resolveFontSizeSp(fontSize.value).sp
            } else {
                fontSize
            }
        val nextWeight =
            if (policy.boldTypography) {
                FontWeight.Bold
            } else {
                fontWeight
            }
        return copy(
            fontSize = nextFontSize,
            fontWeight = nextWeight,
        )
    }

    return base.copy(
        displayLarge = base.displayLarge.enforceEink(),
        displayMedium = base.displayMedium.enforceEink(),
        displaySmall = base.displaySmall.enforceEink(),
        headlineLarge = base.headlineLarge.enforceEink(),
        headlineMedium = base.headlineMedium.enforceEink(),
        headlineSmall = base.headlineSmall.enforceEink(),
        titleLarge = base.titleLarge.enforceEink(),
        titleMedium = base.titleMedium.enforceEink(),
        titleSmall = base.titleSmall.enforceEink(),
        bodyLarge = base.bodyLarge.enforceEink(),
        bodyMedium = base.bodyMedium.enforceEink(),
        bodySmall = base.bodySmall.enforceEink(),
        labelLarge = base.labelLarge.enforceEink(),
        labelMedium = base.labelMedium.enforceEink(),
        labelSmall = base.labelSmall.enforceEink(),
    )
}

object NoRippleIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = NoOpDrawNode()

    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = System.identityHashCode(this)

    private class NoOpDrawNode :
        Modifier.Node(),
        DrawModifierNode {
        override fun ContentDrawScope.draw() {
            drawContent()
        }
    }
}

object TrueEinkActivityHelper {
    @Suppress("DEPRECATION")
    fun applyToActivity(
        activity: Activity,
        enabled: Boolean,
    ) {
        if (!enabled) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            activity.overridePendingTransition(0, 0)
        }
        activity.window?.apply {
            setWindowAnimations(0)
            setDimAmount(0f)
        }
    }

    fun applyToDialog(
        dialog: Dialog,
        enabled: Boolean,
    ) {
        if (!enabled) return
        dialog.window?.apply {
            setWindowAnimations(0)
            setDimAmount(0f)
            // Onyx Boox system theme injects a secondary frame around AlertDialog's parentPanel.
            decorView
                .findViewById<View?>(androidx.appcompat.R.id.parentPanel)
                ?.setBackgroundColor(TrueEinkUiPolicy.PURE_WHITE_ARGB.toInt())
        }
    }
}
