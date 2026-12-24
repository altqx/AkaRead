package app.akaread.ui.setting

import android.annotation.SuppressLint
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import com.google.android.material.color.DynamicColors
import app.akaread.R
import app.akaread.data.preference.PreferenceValues.RelativeTime
import app.akaread.data.preference.PreferenceValues.TimeFormat
import app.akaread.data.preference.asImmediateFlow
import app.akaread.data.preference.asImmediateFlowIn
import app.akaread.ui.main.MainActivity
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.appearance.AppearanceScreen
import app.akaread.ui.setting.compose.appearance.darkThemesForPicker
import app.akaread.ui.setting.compose.appearance.isThemeSelected
import app.akaread.ui.setting.compose.appearance.lightThemesForPicker
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.util.system.SideNavMode
import app.akaread.util.system.ThemeUtil
import app.akaread.util.system.Themes
import app.akaread.util.system.appDelegateNightMode
import app.akaread.util.system.dpToPx
import app.akaread.util.system.getPrefTheme
import app.akaread.util.system.isInNightMode
import app.akaread.util.view.activityBinding
import app.akaread.util.view.moveRecyclerViewUp
import kotlinx.coroutines.flow.launchIn
import java.util.Date
import kotlin.math.max
import app.akaread.data.preference.PreferenceKeys as Keys

class SettingsAppearanceController : ComposeSettingsController() {
    var lastThemeXLight: Int? = null
    var lastThemeXDark: Int? = null
    var themePreference: ThemePreference? = null

    override val settingsTitleRes: Int = R.string.appearance

    private var isThemeRecreating = false

    @Composable
    override fun ComposeContent() {
        val context = LocalContext.current
        val nightMode by preferences.nightMode().collectAsState()
        val lightTheme by preferences.lightTheme().collectAsState()
        val darkTheme by preferences.darkTheme().collectAsState()
        val themeDarkAmoled by preferences.themeDarkAmoled().collectAsState()
        val trueEinkMode by preferences.trueEinkMode().collectAsState()
        val trueEinkBoldTypography by preferences.trueEinkBoldTypography().collectAsState()
        val paginatedLibraryMode by preferences.paginatedLibraryMode().collectAsState()
        val useLargeToolbar by preferences.useLargeToolbar().collectAsState()
        val showChapterMissingWarnings by preferences.showChapterMissingWarnings().collectAsState()
        val renderDescriptionImages by preferences.renderDescriptionImages().collectAsState()
        val hideBottomNavOnScroll by preferences.hideBottomNavOnScroll().collectAsState()
        val blurBarsEnabled by preferences.blurBarsEnabled().collectAsState()
        val sideNavIconAlignment by preferences.sideNavIconAlignment().collectAsState()
        val sideNavMode by preferences.sideNavMode().collectAsState()
        val dateFormat by preferences.dateFormatPref().collectAsState()
        val timeFormat by preferences.timeFormatPref().collectAsState()
        val relativeTime by preferences.relativeTime().collectAsState()
        var themeMangaDetails by remember { mutableStateOf(preferences.themeMangaDetails()) }
        val supportsDynamic = remember { DynamicColors.isDynamicColorAvailable() }
        val previewNow = remember { Date() }
        val is24HourSystem =
            android.text.format.DateFormat
                .is24HourFormat(context)
        val formattedDateNow =
            remember(dateFormat, previewNow) {
                preferences.dateFormat(dateFormat).format(previewNow)
            }
        val timeFormatLabels =
            remember(context, previewNow, is24HourSystem) {
                TimeFormat.entries.associateWith { format ->
                    val formattedTime =
                        preferences.timeFormat(format, is24HourSystem = is24HourSystem).format(previewNow)
                    "${context.getString(format.titleResId)} ($formattedTime)"
                }
            }
        val showSideNavIconAlignment =
            remember(context) {
                max(
                    context.resources.displayMetrics.widthPixels,
                    context.resources.displayMetrics.heightPixels,
                ) >= 720.dpToPx
            }

        AppearanceScreen(
            lightThemes = lightThemesForPicker(supportsDynamic),
            darkThemes = darkThemesForPicker(supportsDynamic),
            lightTheme = lightTheme,
            darkTheme = darkTheme,
            nightMode = nightMode,
            followSystemTheme = nightMode == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            themeDarkAmoled = themeDarkAmoled,
            trueEinkMode = trueEinkMode,
            trueEinkBoldTypography = trueEinkBoldTypography,
            paginatedLibraryMode = paginatedLibraryMode,
            systemInDarkTheme = context.isInNightMode(),
            useLargeToolbar = useLargeToolbar,
            showChapterMissingWarnings = showChapterMissingWarnings,
            themeMangaDetails = themeMangaDetails,
            renderDescriptionImages = renderDescriptionImages,
            hideBottomNavOnScroll = hideBottomNavOnScroll,
            blurBarsEnabled = blurBarsEnabled,
            showSideNavIconAlignment = showSideNavIconAlignment,
            sideNavIconAlignment = sideNavIconAlignment,
            sideNavMode = sideNavMode,
            timeFormat = timeFormat,
            timeFormatLabels = timeFormatLabels,
            relativeTime = relativeTime,
            formattedDateNow = formattedDateNow,
            onLightThemeClick = { onThemeClicked(it, isDarkList = false, context) },
            onDarkThemeClick = { onThemeClicked(it, isDarkList = true, context) },
            onNightModeChange = { onNightModeChange(it, context) },
            onFollowSystemThemeChange = { onFollowSystemChange(it, context) },
            onThemeDarkAmoledChange = { onThemeDarkAmoledChange(it, context) },
            onTrueEinkModeChange = { enabled ->
                preferences.trueEinkMode().set(enabled)
                recreateActivity()
            },
            onTrueEinkBoldTypographyChange = { preferences.trueEinkBoldTypography().set(it) },
            onPaginatedLibraryModeChange = { preferences.paginatedLibraryMode().set(it) },
            onUseLargeToolbarChange = ::onUseLargeToolbarChange,
            onShowChapterMissingWarningsChange = { preferences.showChapterMissingWarnings().set(it) },
            onThemeMangaDetailsChange = { value ->
                themeMangaDetails = value
                PreferenceManager.getDefaultSharedPreferences(context).edit {
                    putBoolean(Keys.themeMangaDetails, value)
                }
            },
            onRenderDescriptionImagesChange = { preferences.renderDescriptionImages().set(it) },
            onHideBottomNavOnScrollChange = { preferences.hideBottomNavOnScroll().set(it) },
            onBlurBarsEnabledChange = { preferences.blurBarsEnabled().set(it) },
            onSideNavIconAlignmentChange = { preferences.sideNavIconAlignment().set(it) },
            onSideNavModeChange = { value ->
                preferences.sideNavMode().set(value)
                recreateActivity()
            },
            onTimeFormatChange = { preferences.timeFormatPref().set(it) },
            onRelativeTimeChange = { preferences.relativeTime().set(it) },
            contentPadding = contentPaddingValues(),
        )
    }

    private fun recreateActivity() {
        (activity as? MainActivity)?.recreateFully() ?: activity?.recreate()
    }

    private fun onNightModeChange(
        mode: Int,
        context: Context,
    ) {
        if (preferences.nightMode().get() == mode) return
        preferences.nightMode().set(mode)
        val systemMode = context.appDelegateNightMode()
        if (mode == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM || mode != systemMode || !isThemeRecreating) {
            isThemeRecreating = true
            recreateActivity()
        }
    }

    private fun onFollowSystemChange(
        enabled: Boolean,
        context: Context,
    ) {
        if (enabled) {
            preferences.nightMode().set(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
            recreateActivity()
        } else {
            preferences.nightMode().set(context.appDelegateNightMode())
        }
    }

    private fun onThemeDarkAmoledChange(
        value: Boolean,
        context: Context,
    ) {
        preferences.themeDarkAmoled().set(value)
        if (context.isInNightMode()) {
            recreateActivity()
        }
    }

    private fun onThemeClicked(
        theme: Themes,
        isDarkList: Boolean,
        context: Context,
    ) {
        val listNightMode =
            if (isDarkList) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        val selected =
            !isThemeSelected(
                theme,
                isDarkList,
                currentLightTheme(),
                currentDarkTheme(),
                preferences.nightMode().get(),
            )
        if (isDarkList) {
            preferences.darkTheme().set(theme)
        } else {
            preferences.lightTheme().set(theme)
        }
        if (!selected) {
            preferences.nightMode().set(listNightMode)
        } else if (preferences.nightMode().get() != AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM) {
            preferences.nightMode().set(listNightMode)
        }
        val notifyOnly =
            (
                preferences.nightMode().get() == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM &&
                    listNightMode != context.appDelegateNightMode()
            ) ||
                (!selected && listNightMode == context.appDelegateNightMode())
        // MUST KILL: notify-only path is a no-op in Compose; flow collection recomputes chips
        if (!notifyOnly && !isThemeRecreating) {
            isThemeRecreating = true
            recreateActivity()
        }
    }

    private fun currentLightTheme(): Themes =
        try {
            preferences.lightTheme().get()
        } catch (_: Exception) {
            ThemeUtil.convertNewThemes(preferences.context)
            preferences.lightTheme().get()
        }

    private fun currentDarkTheme(): Themes =
        try {
            preferences.darkTheme().get()
        } catch (_: Exception) {
            ThemeUtil.convertNewThemes(preferences.context)
            preferences.darkTheme().get()
        }

    private fun onUseLargeToolbarChange(useLarge: Boolean) {
        activityBinding?.appBar?.setToolbarModeBy(this@SettingsAppearanceController, !useLarge)
        activityBinding?.appBar?.hideBigView(!useLarge, !useLarge)
        activityBinding?.toolbar?.alpha = 1f
        activityBinding?.toolbar?.translationY = 0f
        activityBinding?.toolbar?.isVisible = true
        activityBinding?.appBar?.doOnNextLayout {
            view?.requestApplyInsets()
        }
        preferences.useLargeToolbar().set(useLarge)
    }

    // Settings search indexes via setupPreferenceScreen; the Compose UI path never calls it.
    @SuppressLint("NotifyDataSetChanged")
    override fun setupPreferenceScreen(screen: PreferenceScreen) =
        screen.apply {
            titleRes = R.string.appearance

            preferenceCategory {
                titleRes = R.string.app_theme

                themePreference =
                    themePreference {
                        key = "theme_preference"
                        titleRes = R.string.app_theme
                        lastScrollPostionLight = lastThemeXLight
                        lastScrollPostionDark = lastThemeXDark
                        summary = context.getString(context.getPrefTheme(preferences).nameRes)
                        activity = this@SettingsAppearanceController.activity
                    }

                switchPreference {
                    key = "night_mode_switch"
                    isPersistent = false
                    titleRes = R.string.follow_system_theme
                    isChecked =
                        preferences.nightMode().get() == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM

                    onChange {
                        if (it == true) {
                            preferences.nightMode().set(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                            (activity as? MainActivity)?.recreateFully() ?: activity?.recreate()
                        } else {
                            preferences.nightMode().set(context.appDelegateNightMode())
                            themePreference?.fastAdapterLight?.notifyDataSetChanged()
                            themePreference?.fastAdapterDark?.notifyDataSetChanged()
                        }
                        true
                    }
                    preferences
                        .nightMode()
                        .asImmediateFlow { mode ->
                            isChecked = mode == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                        }.launchIn(viewScope)
                }

                switchPreference {
                    key = Keys.themeDarkAmoled
                    titleRes = R.string.pure_black_dark_mode
                    defaultValue = false

                    preferences.nightMode().asImmediateFlowIn(viewScope) { mode ->
                        isVisible = mode != AppCompatDelegate.MODE_NIGHT_NO
                    }

                    onChange {
                        if (context.isInNightMode()) {
                            (activity as? MainActivity)?.recreateFully() ?: activity?.recreate()
                        } else {
                            themePreference?.fastAdapterDark?.notifyDataSetChanged()
                        }
                        true
                    }
                }
                switchPreference {
                    bindTo(preferences.trueEinkMode())
                    titleRes = R.string.true_eink_mode
                    summaryRes = R.string.true_eink_mode_summary
                }

                switchPreference {
                    bindTo(preferences.trueEinkBoldTypography())
                    titleRes = R.string.true_eink_bold_typography
                    summaryRes = R.string.true_eink_bold_typography_summary
                }

                switchPreference {
                    bindTo(preferences.paginatedLibraryMode())
                    titleRes = R.string.paginated_library_mode
                    summaryRes = R.string.paginated_library_mode_summary
                }
            }

            preferenceCategory {
                switchPreference {
                    bindTo(preferences.useLargeToolbar())
                    titleRes = R.string.expanded_toolbar
                    summaryRes = R.string.show_larger_toolbar

                    onChange {
                        val useLarge = it as Boolean
                        activityBinding?.appBar?.setToolbarModeBy(this@SettingsAppearanceController, !useLarge)
                        activityBinding?.appBar?.hideBigView(!useLarge, !useLarge)
                        activityBinding?.toolbar?.alpha = 1f
                        activityBinding?.toolbar?.translationY = 0f
                        activityBinding?.toolbar?.isVisible = true
                        activityBinding?.appBar?.doOnNextLayout {
                            listView.requestApplyInsets()
                            listView.post {
                                if (useLarge) {
                                    moveRecyclerViewUp(true)
                                } else {
                                    activityBinding?.appBar?.updateAppBarAfterY(listView)
                                }
                            }
                        }
                        true
                    }
                }
            }

            preferenceCategory {
                titleRes = R.string.details_page
                switchPreference {
                    bindTo(preferences.showChapterMissingWarnings())
                    titleRes = R.string.show_missing_chapters
                    summaryRes = R.string.show_missing_chapters_summary
                }
                switchPreference {
                    key = Keys.themeMangaDetails
                    titleRes = R.string.theme_buttons_based_on_cover
                    defaultValue = true
                }
                switchPreference {
                    key = Keys.renderDescriptionImages
                    titleRes = R.string.render_description_images
                    summaryRes = R.string.render_description_images_summary
                    defaultValue = true
                }
                switchPreference {
                    key = Keys.showChapterMissingWarnings
                    titleRes = R.string.show_missing_chapters
                    summaryRes = R.string.show_missing_chapters_summary
                    defaultValue = true
                }
            }

            preferenceCategory {
                titleRes = R.string.navigation

                switchPreference {
                    key = Keys.hideBottomNavOnScroll
                    titleRes = R.string.hide_bottom_nav
                    summaryRes = R.string.hides_on_scroll
                    defaultValue = true
                }

                switchPreference {
                    bindTo(preferences.blurBarsEnabled())
                    titleRes = R.string.pref_blur_bars
                    summaryRes = R.string.pref_blur_bars_summary
                    defaultValue = false
                }

                intListPreference(activity) {
                    key = Keys.sideNavIconAlignment
                    titleRes = R.string.side_nav_icon_alignment
                    entriesRes = arrayOf(R.string.top, R.string.center, R.string.bottom)
                    entryRange = 0..2
                    defaultValue = 1
                    isVisible = max(
                        context.resources.displayMetrics.widthPixels,
                        context.resources.displayMetrics.heightPixels,
                    ) >= 720.dpToPx
                }

                intListPreference(activity) {
                    key = Keys.sideNavMode
                    titleRes = R.string.use_side_navigation
                    val values = SideNavMode.entries
                    entriesRes = values.map { it.stringRes }.toTypedArray()
                    entryValues = values.map { it.prefValue }
                    defaultValue = SideNavMode.DEFAULT.prefValue

                    onChange {
                        (activity as? MainActivity)?.recreateFully() ?: activity?.recreate()
                        true
                    }
                }

                infoPreference(R.string.by_default_side_nav_info)
            }

            preferenceCategory {
                titleRes = R.string.pref_date_time

                listPreference(activity) {
                    bindTo(preferences.timeFormatPref())
                    titleRes = R.string.pref_time_format
                    val enumValues = TimeFormat.entries
                    entriesRes = enumValues.map { it.titleResId }.toTypedArray()
                    entryValues = enumValues.map { it.name }
                }

                intListPreference(activity) {
                    key = Keys.relativeTime
                    titleRes = R.string.pref_relative_format
                    val values = RelativeTime.entries
                    entriesRes = values.map { RelativeTime.titleResId(it) }.toTypedArray()
                    entryValues = values
                    defaultValue = RelativeTime.LONG
                }
            }
        }
}
