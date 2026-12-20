package app.akaread.util.system

import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import androidx.appcompat.app.AppCompatDelegate
import app.akaread.R

@Suppress("unused")
enum class Themes(
    @StyleRes val styleRes: Int,
    val nightMode: Int,
    @StringRes val nameRes: Int,
    @StringRes altNameRes: Int? = null,
) {
    MONET(
        R.style.Theme_AkaRead_Monet,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.a_brighter_you,
        R.string.a_calmer_you,
    ),
    DEFAULT(
        R.style.Theme_AkaRead,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.white_theme,
        R.string.dark,
    ),
    SPRING_AND_DUSK(
        R.style.Theme_AkaRead_MidnightDusk,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.spring_blossom,
        R.string.midnight_dusk,
    ),
    STRAWBERRIES(
        R.style.Theme_AkaRead_Strawberries,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.strawberry_daiquiri,
        R.string.chocolate_strawberries,
    ),
    TEAL_AND_SAPPHIRE(
        R.style.Theme_AkaRead_SapphireDusk,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.teal_ocean,
        R.string.sapphire_dusk,
    ),
    LAVENDER(
        R.style.Theme_AkaRead_Lavender,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.lavender,
        R.string.violet,
    ),
    TOKYO_NIGHT(
        R.style.Theme_AkaRead_TokyoNight,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.tokyo_light,
        R.string.tokyo_night,
    ),
    CATPPUCCIN(
        R.style.Theme_AkaRead_Catppuccin,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.theme_catppuccin,
    ),
    NORD(
        R.style.Theme_AkaRead_Nord,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.theme_nord,
    ),
    GREEN_APPLE(
        R.style.Theme_AkaRead_GreenApple,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.theme_greenapple,
    ),
    TIDAL_WAVE(
        R.style.Theme_AkaRead_TidalWave,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.theme_tidalwave,
    ),
    MONOCHROME(
        R.style.Theme_AkaRead_Monochrome,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.theme_monochrome,
    ),
    TAKO(
        R.style.Theme_AkaRead_Tako,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.tako,
    ),
    YIN_AND_YANG(
        R.style.Theme_AkaRead_YinYang,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.yang,
        R.string.yin,
    ),
    LIME(
        R.style.Theme_AkaRead_FlatLime,
        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        R.string.lime_time,
        R.string.flat_lime,
    ),
    YOTSUBA(
        R.style.Theme_AkaRead_Yotsuba,
        AppCompatDelegate.MODE_NIGHT_NO,
        R.string.yotsuba,
    ),
    ;

    val isDarkTheme = nightMode == AppCompatDelegate.MODE_NIGHT_YES
    val followsSystem = nightMode == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM

    @StringRes
    val darkNameRes: Int = altNameRes ?: nameRes
}
