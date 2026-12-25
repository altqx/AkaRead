package app.akaread.ui.setting

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.core.content.getSystemService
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
import app.akaread.presentation.theme.AkaCustomThemeDocument
import app.akaread.presentation.theme.CustomThemeCodec
import app.akaread.ui.main.MainActivity
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.appearance.AppearanceScreen
import app.akaread.ui.setting.compose.appearance.darkThemesForPicker
import app.akaread.ui.setting.compose.appearance.isThemeSelected
import app.akaread.ui.setting.compose.appearance.lightThemesForPicker
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.util.compose.toComposeColorScheme
import app.akaread.util.storage.getUriCompat
import app.akaread.util.system.SideNavMode
import app.akaread.util.system.ThemeUtil
import app.akaread.util.system.Themes
import app.akaread.util.system.appDelegateNightMode
import app.akaread.util.system.dpToPx
import app.akaread.util.system.getPrefTheme
import app.akaread.util.system.isInNightMode
import app.akaread.util.system.toast
import app.akaread.util.view.activityBinding
import app.akaread.util.view.moveRecyclerViewUp
import kotlinx.coroutines.flow.launchIn
import java.io.File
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
        val themeColoredAmoled by preferences.themeColoredAmoled().collectAsState()
        val customThemesRaw by preferences.customThemesJson().collectAsState()
        val customThemes = remember(customThemesRaw) { CustomThemeCodec.parseSavedThemes(customThemesRaw) }
        val activeLightCustomThemeId by preferences.activeLightCustomThemeId().collectAsState()
        val activeDarkCustomThemeId by preferences.activeDarkCustomThemeId().collectAsState()
        val importThemeFileLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                runCatching {
                    val bytes =
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            val buffer = ByteArray(CustomThemeCodec.MAX_DOCUMENT_BYTES + 1)
                            var offset = 0
                            while (offset < buffer.size) {
                                val read = stream.read(buffer, offset, buffer.size - offset)
                                if (read <= 0) break
                                offset += read
                            }
                            if (offset > CustomThemeCodec.MAX_DOCUMENT_BYTES) {
                                error("File exceeds ${CustomThemeCodec.MAX_DOCUMENT_BYTES} bytes")
                            }
                            buffer.decodeToString(0, offset, throwOnInvalidSequence = true)
                        } ?: error("Unable to read selected file")
                    importCustomTheme(bytes, context)
                }.onFailure { err ->
                    context.toast(context.getString(R.string.sys_custom_theme_import_error, err.message.orEmpty()))
                }
            }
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
            themeColoredAmoled = themeColoredAmoled,
            customThemes = customThemes,
            activeLightCustomThemeId = activeLightCustomThemeId,
            activeDarkCustomThemeId = activeDarkCustomThemeId,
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
            onThemeColoredAmoledChange = { enabled ->
                preferences.themeColoredAmoled().set(enabled)
                if (context.isInNightMode() && preferences.themeDarkAmoled().get()) {
                    recreateActivity()
                }
            },
            onImportCustomThemeJson = { raw -> importCustomTheme(raw, context) },
            onImportCustomThemeFileClick = {
                importThemeFileLauncher.launch(arrayOf("application/json", "text/plain"))
            },
            onExportCurrentThemeJsonClick = { exportCurrentThemeToClipboard(context, lightTheme, darkTheme) },
            onApplyCustomLightTheme = { id ->
                preferences.activeLightCustomThemeId().set(if (activeLightCustomThemeId == id) "" else id)
            },
            onApplyCustomDarkTheme = { id ->
                preferences.activeDarkCustomThemeId().set(if (activeDarkCustomThemeId == id) "" else id)
            },
            onCopyCustomThemeJson = { doc -> copyCustomThemeJson(context, doc) },
            onShareCustomThemeJson = { doc -> shareCustomThemeJson(context, doc) },
            onDeleteCustomTheme = { id -> deleteCustomTheme(id) },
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
            preferences.activeDarkCustomThemeId().set("")
            preferences.darkTheme().set(theme)
        } else {
            preferences.activeLightCustomThemeId().set("")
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

    private fun importCustomTheme(
        raw: String,
        context: Context,
    ) {
        runCatching {
            val parsed = CustomThemeCodec.parseDocument(raw)
            val existing = CustomThemeCodec.parseSavedThemes(preferences.customThemesJson().get())
            val updated = CustomThemeCodec.upsertTheme(existing, parsed)
            preferences.customThemesJson().set(CustomThemeCodec.encodeSavedThemes(updated))
            if (context.isInNightMode()) {
                preferences.activeDarkCustomThemeId().set(parsed.id)
            } else {
                preferences.activeLightCustomThemeId().set(parsed.id)
            }
            context.toast(context.getString(R.string.sys_custom_theme_imported, parsed.name))
        }.onFailure { err ->
            context.toast(context.getString(R.string.sys_custom_theme_import_error, err.message.orEmpty()))
        }
    }

    private fun exportCurrentThemeToClipboard(
        context: Context,
        lightTheme: Themes,
        darkTheme: Themes,
    ) {
        val lightScheme =
            resolveVariantColorScheme(context, lightTheme, isDark = false)
        val darkScheme =
            resolveVariantColorScheme(context, darkTheme, isDark = true)
        val name = context.getString(if (context.isInNightMode()) darkTheme.darkNameRes else lightTheme.nameRes)
        val doc =
            CustomThemeCodec.fromColorSchemes(
                id = CustomThemeCodec.slugify(name),
                name = name,
                light = lightScheme,
                dark = darkScheme,
            )
        copyCustomThemeJson(context, doc)
    }

    private fun resolveVariantColorScheme(
        context: Context,
        theme: Themes,
        isDark: Boolean,
    ): androidx.compose.material3.ColorScheme {
        val config =
            Configuration(context.resources.configuration).apply {
                uiMode =
                    (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (isDark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
        val wrapped = ContextThemeWrapper(context.createConfigurationContext(config), theme.styleRes)
        return wrapped.toComposeColorScheme()
    }

    private fun copyCustomThemeJson(
        context: Context,
        doc: AkaCustomThemeDocument,
    ) {
        val encoded = CustomThemeCodec.encodeDocument(doc)
        val clipboard = context.getSystemService<ClipboardManager>()
        clipboard?.setPrimaryClip(ClipData.newPlainText(doc.name, encoded))
        context.toast(R.string.sys_custom_theme_exported_clipboard)
    }

    private fun shareCustomThemeJson(
        context: Context,
        doc: AkaCustomThemeDocument,
    ) {
        val encoded = CustomThemeCodec.encodeDocument(doc)
        val themesDir = File(context.cacheDir, "themes").apply { mkdirs() }
        val file = File(themesDir, "${doc.id}.akaread-theme.json")
        runCatching {
            file.writeText(encoded)
            val uri = file.getUriCompat(context)
            val intent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_SUBJECT, "${doc.name}.akaread-theme.json")
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(doc.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            startActivity(Intent.createChooser(intent, context.getString(R.string.sys_custom_theme_share)))
        }.onFailure { err ->
            context.toast(err.message ?: context.getString(R.string.unknown_error))
        }
    }

    private fun deleteCustomTheme(id: String) {
        val existing = CustomThemeCodec.parseSavedThemes(preferences.customThemesJson().get())
        val updated = CustomThemeCodec.removeTheme(existing, id)
        preferences.customThemesJson().set(CustomThemeCodec.encodeSavedThemes(updated))
        if (preferences.activeLightCustomThemeId().get() == id) {
            preferences.activeLightCustomThemeId().set("")
        }
        if (preferences.activeDarkCustomThemeId().get() == id) {
            preferences.activeDarkCustomThemeId().set("")
        }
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
                    bindTo(preferences.themeColoredAmoled())
                    titleRes = R.string.sys_colored_amoled
                    summaryRes = R.string.sys_colored_amoled_summary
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
