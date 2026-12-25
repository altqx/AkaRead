package app.akaread.ui.setting.compose.appearance

import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.presentation.theme.ThemedContent
import app.akaread.presentation.theme.toColoredAmoled
import app.akaread.util.system.Themes
import kotlin.math.max

fun lightThemesForPicker(supportsDynamic: Boolean): List<Themes> =
    Themes.entries.filter { (!it.isDarkTheme || it.followsSystem) && (it.styleRes != R.style.Theme_AkaRead_Monet || supportsDynamic) }

fun darkThemesForPicker(supportsDynamic: Boolean): List<Themes> =
    Themes.entries.filter { (it.isDarkTheme || it.followsSystem) && (it.styleRes != R.style.Theme_AkaRead_Monet || supportsDynamic) }

fun isThemeSelected(
    theme: Themes,
    isDarkList: Boolean,
    lightTheme: Themes,
    darkTheme: Themes,
    nightMode: Int,
): Boolean =
    when (nightMode) {
        AppCompatDelegate.MODE_NIGHT_YES -> darkTheme == theme && isDarkList
        AppCompatDelegate.MODE_NIGHT_NO -> lightTheme == theme && !isDarkList
        else -> (darkTheme == theme && isDarkList) || (lightTheme == theme && !isDarkList)
    }

@Composable
fun ThemePickerSection(
    lightThemes: List<Themes>,
    darkThemes: List<Themes>,
    lightTheme: Themes,
    darkTheme: Themes,
    nightMode: Int,
    systemInDarkTheme: Boolean,
    amoledDark: Boolean,
    coloredAmoled: Boolean = false,
    hasActiveCustomLight: Boolean = false,
    hasActiveCustomDark: Boolean = false,
    onLightThemeClick: (Themes) -> Unit,
    onDarkThemeClick: (Themes) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lightInitialIndex =
        max(
            lightThemes.indexOfFirst { isThemeSelected(it, false, lightTheme, darkTheme, nightMode) } - 1,
            0,
        )
    val darkInitialIndex =
        max(
            darkThemes.indexOfFirst { isThemeSelected(it, true, lightTheme, darkTheme, nightMode) } - 1,
            0,
        )
    val lightListState = rememberLazyListState(lightInitialIndex)
    val darkListState = rememberLazyListState(darkInitialIndex)

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.light_theme),
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, top = 2.dp, bottom = 4.dp),
        )
        LazyRow(
            state = lightListState,
            contentPadding = PaddingValues(horizontal = 10.dp),
        ) {
            items(lightThemes, key = { it.name }) { theme ->
                ThemePreviewCard(
                    theme = theme,
                    isDarkList = false,
                    selected = !hasActiveCustomLight && isThemeSelected(theme, false, lightTheme, darkTheme, nightMode),
                    systemInDarkTheme = systemInDarkTheme,
                    amoledBlack = false,
                    coloredAmoled = false,
                    onClick = { onLightThemeClick(theme) },
                )
            }
        }
        Text(
            text = stringResource(R.string.dark_theme),
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp),
        )
        LazyRow(
            state = darkListState,
            contentPadding = PaddingValues(horizontal = 10.dp),
        ) {
            items(darkThemes, key = { it.name }) { theme ->
                ThemePreviewCard(
                    theme = theme,
                    isDarkList = true,
                    selected = !hasActiveCustomDark && isThemeSelected(theme, true, lightTheme, darkTheme, nightMode),
                    systemInDarkTheme = systemInDarkTheme,
                    amoledBlack = amoledDark,
                    coloredAmoled = coloredAmoled,
                    onClick = { onDarkThemeClick(theme) },
                )
            }
        }
    }
}

@Composable
private fun ThemePreviewCard(
    theme: Themes,
    isDarkList: Boolean,
    selected: Boolean,
    systemInDarkTheme: Boolean,
    amoledBlack: Boolean,
    coloredAmoled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val matchesCurrentMode = systemInDarkTheme == isDarkList
    Column(
        modifier =
            modifier
                .width(110.dp)
                .clickable(onClick = onClick),
    ) {
        Box(
            modifier =
                Modifier
                    .padding(6.dp)
                    .fillMaxWidth()
                    .height(140.dp)
                    .then(
                        if (selected) {
                            Modifier.border(
                                4.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = if (matchesCurrentMode) 1f else 0.45f),
                                RoundedCornerShape(20.dp),
                            )
                        } else {
                            Modifier
                        },
                    ).clip(RoundedCornerShape(16.dp)),
        ) {
            ThemePreviewContent(
                theme = theme,
                isDarkList = isDarkList,
                amoledBlack = amoledBlack,
                coloredAmoled = coloredAmoled,
                selected = selected,
            )
        }
        Text(
            text = stringResource(if (isDarkList) theme.darkNameRes else theme.nameRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 3,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, top = 2.dp),
        )
    }
}

@Composable
private fun ThemePreviewContent(
    theme: Themes,
    isDarkList: Boolean,
    amoledBlack: Boolean,
    coloredAmoled: Boolean,
    selected: Boolean,
) {
    val context = LocalContext.current
    val forcedConfig =
        remember(context, theme, isDarkList) {
            Configuration(context.resources.configuration).apply {
                uiMode =
                    (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    (if (isDarkList) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
            }
        }
    val forcedContext = remember(context, forcedConfig) { context.createConfigurationContext(forcedConfig) }
    CompositionLocalProvider(
        LocalContext provides forcedContext,
        LocalConfiguration provides forcedConfig,
    ) {
        ThemedContent(
            lightStyleRes = theme.styleRes,
            darkStyleRes = theme.styleRes,
        ) {
            val baseColors = MaterialTheme.colorScheme
            val colors =
                remember(baseColors, amoledBlack, coloredAmoled, isDarkList) {
                    if (isDarkList && amoledBlack && coloredAmoled) {
                        baseColors.toColoredAmoled()
                    } else {
                        baseColors
                    }
                }
            val pureBlackOnly = amoledBlack && !coloredAmoled
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(if (amoledBlack) Color.Black else colors.background),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(20.dp)
                                .background(if (pureBlackOnly) Color.Black else colors.surfaceContainer),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 10.dp)
                                    .fillMaxWidth(0.55f)
                                    .height(10.dp)
                                    .background(colors.onSurface, RoundedCornerShape(2.dp)),
                        )
                    }
                    Column(
                        modifier = Modifier.padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(20.dp)
                                    .background(colors.onBackground.copy(alpha = 0.7f), RoundedCornerShape(4.dp)),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .height(10.dp)
                                        .background(colors.onBackground, RoundedCornerShape(2.dp)),
                            )
                            Box(
                                modifier =
                                    Modifier
                                        .width(16.dp)
                                        .height(10.dp)
                                        .background(colors.primary, RoundedCornerShape(5.dp)),
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .height(10.dp)
                                        .background(colors.onSurfaceVariant, RoundedCornerShape(2.dp)),
                            )
                            Box(
                                modifier =
                                    Modifier
                                        .width(27.dp)
                                        .height(10.dp)
                                        .background(colors.onSurfaceVariant, RoundedCornerShape(2.dp)),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .background(if (pureBlackOnly) Color.Black else colors.surfaceContainer),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PreviewDot(colors.onSurfaceVariant)
                        PreviewDot(colors.primary)
                        PreviewDot(colors.onSurfaceVariant)
                    }
                }
                if (selected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check_circle_24dp),
                        contentDescription = stringResource(R.string.select_all),
                        tint = colors.primary,
                        modifier =
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(20.dp)
                                .background(colors.onPrimary, CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewDot(color: Color) {
    Box(
        modifier =
            Modifier
                .size(12.dp)
                .background(color, CircleShape),
    )
}
