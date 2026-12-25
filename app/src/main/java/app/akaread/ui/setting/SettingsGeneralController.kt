package app.akaread.ui.setting

import android.app.StatusBarManager
import android.content.Intent
import android.content.res.XmlResourceParser
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.quicksettings.TileService
import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import androidx.preference.PreferenceScreen
import app.akaread.BuildConfig
import app.akaread.R
import app.akaread.data.notification.LiveUpdateNotificationHelper
import app.akaread.data.qs.IncognitoTileService
import app.akaread.data.qs.LibraryUpdateTileService
import app.akaread.data.qs.OfflineModeTileService
import app.akaread.data.qs.QuickSettingsTileSync
import app.akaread.data.updater.AppDownloadInstallJob
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.general.LanguageOptions
import app.akaread.ui.setting.compose.general.SettingsGeneralScreen
import app.akaread.util.lang.addBetaTag
import app.akaread.util.lang.compareToCaseInsensitiveNaturalOrder
import app.akaread.util.system.systemLangContext
import app.akaread.util.system.toast
import java.util.Date
import java.util.Locale
import app.akaread.data.preference.PreferenceKeys as Keys

class SettingsGeneralController : ComposeSettingsController() {
    private val isUpdaterEnabled = BuildConfig.INCLUDE_UPDATER

    override val settingsTitleRes: Int = R.string.general

    var lastThemeXLight: Int? = null
    var lastThemeXDark: Int? = null
    var themePreference: ThemePreference? = null

    @Composable
    override fun ComposeContent() {
        val context = LocalContext.current
        val languageOptions = remember { buildLanguageOptions() }
        val languageTitle =
            stringResource(R.string.language).let {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    it.addBetaTag(context).toString()
                } else {
                    it
                }
            }
        SettingsGeneralScreen(
            preferences = preferences,
            showAutoUpdate = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isUpdaterEnabled,
            languageTitle = languageTitle,
            languageOptions = languageOptions,
            onManageNotificationsClick = ::openNotificationSettings,
            onOpenLiveUpdateSettingsClick = ::openLiveUpdateSettings,
            onAddIncognitoTileClick = {
                requestAddQuickSettingsTile(
                    IncognitoTileService::class.java,
                    R.string.sys_qs_tile_incognito_label,
                    R.drawable.ic_incognito_24dp,
                )
            },
            onAddLibraryUpdateTileClick = {
                requestAddQuickSettingsTile(
                    LibraryUpdateTileService::class.java,
                    R.string.sys_qs_tile_update_label,
                    R.drawable.ic_notification_refresh_24dp,
                )
            },
            onAddOfflineModeTileClick = {
                requestAddQuickSettingsTile(
                    OfflineModeTileService::class.java,
                    R.string.sys_qs_tile_offline_label,
                    R.drawable.ic_file_download_24dp,
                )
            },
            onLanguageSelected = ::applyLanguage,
            contentPadding = contentPaddingValues(),
        )
    }

    private fun openLiveUpdateSettings() {
        val ctx = activity ?: applicationContext ?: return
        runCatching { startActivity(LiveUpdateNotificationHelper.buildPromotionSettingsIntent(ctx)) }.onFailure {
            ctx.toast(it.message ?: ctx.getString(R.string.unknown_error))
        }
    }

    private fun requestAddQuickSettingsTile(
        serviceClass: Class<out TileService>,
        @StringRes labelRes: Int,
        @DrawableRes iconRes: Int,
    ) {
        val ctx = activity ?: return
        QuickSettingsTileSync.requestAddTile(
            context = ctx,
            serviceClass = serviceClass,
            labelRes = labelRes,
            iconRes = iconRes,
        ) { result ->
            when (result) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> ctx.toast(R.string.sys_qs_tile_added)
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> ctx.toast(R.string.sys_qs_tile_already_added)
            }
        }
    }

    private fun openNotificationSettings() {
        val intent =
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, (activity ?: applicationContext)?.packageName)
            }
        runCatching { startActivity(intent) }.onFailure {
            activity?.toast(it.message ?: (activity ?: applicationContext)?.getString(R.string.unknown_error))
        }
    }

    private fun applyLanguage(value: String) {
        val appLocale: LocaleListCompat =
            if (value.isBlank()) {
                preferences.appLanguage().delete()
                LocaleListCompat.getEmptyLocaleList()
            } else {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    preferences.appLanguage().set(value)
                }
                LocaleListCompat.forLanguageTags(value)
            }
        AppCompatDelegate.setApplicationLocales(appLocale)
    }

    private fun buildLanguageOptions(): LanguageOptions {
        val ctx =
            applicationContext
                ?: return LanguageOptions(entries = listOf(""), entryValues = listOf(""), selectedIndex = 0)
        val locales = mutableListOf<String>()
        val availLocales = Locale.getAvailableLocales()
        ctx.resources.getXml(R.xml.locales_config).use { parser ->
            while (parser.next() != XmlResourceParser.END_DOCUMENT) {
                if (parser.eventType == XmlResourceParser.START_TAG && parser.name == "locale") {
                    val locale =
                        parser.getAttributeValue(
                            "http://schemas.android.com/apk/res/android",
                            "name",
                        ) ?: continue
                    if (availLocales.contains(Locale.forLanguageTag(locale))) {
                        locales.add(locale)
                    }
                }
            }
        }
        val localesMap =
            locales
                .associateBy { Locale.forLanguageTag(it) }
                .toSortedMap { locale1, locale2 ->
                    val l1 =
                        locale1
                            .getDisplayName(locale1)
                            .replaceFirstChar { it.uppercase(locale1) }
                    val l2 =
                        locale2
                            .getDisplayName(locale2)
                            .replaceFirstChar { it.uppercase(locale2) }
                    l1.compareToCaseInsensitiveNaturalOrder(l2)
                }
        val localArray = localesMap.keys.filterNotNull().toTypedArray()
        val localeList = LocaleListCompat.create(*localArray)
        val sysDef = ctx.systemLangContext.getString(R.string.system_default)
        val entries =
            listOf(sysDef) +
                localesMap.keys.map { locale ->
                    locale.getDisplayName(locale).replaceFirstChar { it.uppercase(locale) }
                }
        val entryValues = listOf("") + localesMap.values
        val locale =
            AppCompatDelegate
                .getApplicationLocales()
                .getFirstMatch(locales.toTypedArray())
        var selectedIndex = 0
        if (locale != null) {
            selectedIndex =
                localArray.indexOf(
                    if (locales.contains(locale.toLanguageTag())) {
                        locale
                    } else {
                        localeList.getFirstMatch(arrayOf(locale.toLanguageTag()))
                    },
                ) + 1
        }
        return LanguageOptions(entries = entries, entryValues = entryValues, selectedIndex = selectedIndex)
    }

    // Settings search indexes via setupPreferenceScreen; the Compose UI path never calls it.
    override fun setupPreferenceScreen(screen: PreferenceScreen) =
        screen.apply {
            titleRes = R.string.general

            intListPreference(activity) {
                key = Keys.startingTab
                titleRes = R.string.starting_screen
                summaryRes =
                    when (preferences.startingTab().get()) {
                        -1 -> R.string.library
                        -2 -> R.string.recents
                        -3 -> R.string.browse
                        else -> R.string.last_used_library_recents
                    }
                entriesRes =
                    arrayOf(
                        R.string.last_used_library_recents,
                        R.string.library,
                        R.string.recents,
                        R.string.browse,
                    )
                entryValues = (0 downTo -3).toList()
                defaultValue = 0
                customSelectedValue =
                    when (val value = preferences.startingTab().get()) {
                        in -3..-1 -> value
                        else -> 0
                    }

                onChange { newValue ->
                    summaryRes =
                        when (newValue) {
                            0, 1 -> R.string.last_used_library_recents
                            -1 -> R.string.library
                            -2 -> R.string.recents
                            -3 -> R.string.browse
                            else -> R.string.last_used_library_recents
                        }
                    customSelectedValue =
                        when (newValue) {
                            in -3..-1 -> newValue as Int
                            else -> 0
                        }
                    true
                }
            }

            switchPreference {
                key = Keys.backToStart
                titleRes = R.string.back_to_start
                summaryRes = R.string.pressing_back_to_start
                defaultValue = true
            }
            preference {
                key = "pref_manage_notifications"
                titleRes = R.string.pref_manage_notifications
                onClick {
                    val intent =
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                    runCatching { startActivity(intent) }.onFailure {
                        activity?.toast(it.message ?: context.getString(R.string.unknown_error))
                    }
                }
            }
            if (LiveUpdateNotificationHelper.supportsLiveUpdates()) {
                switchPreference {
                    bindTo(preferences.liveUpdateNotifications())
                    titleRes = R.string.sys_live_update_notifications
                    summaryRes = R.string.sys_live_update_notifications_summary
                }
            }

            preferenceCategory {
                titleRes = R.string.app_shortcuts

                switchPreference {
                    key = Keys.showSeriesInShortcuts
                    titleRes = R.string.show_recent_series
                    summaryRes = R.string.includes_recently_read_updated_added
                    defaultValue = true
                }

                switchPreference {
                    key = Keys.showSourcesInShortcuts
                    titleRes = R.string.show_recent_sources
                    defaultValue = true
                }

                switchPreference {
                    key = Keys.openChapterInShortcuts
                    titleRes = R.string.series_opens_new_chapters
                    summaryRes = R.string.no_new_chapters_open_details
                    defaultValue = true
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isUpdaterEnabled) {
                preferenceCategory {
                    titleRes = R.string.auto_updates

                    intListPreference(activity) {
                        key = Keys.shouldAutoUpdate
                        titleRes = R.string.auto_update_app
                        entryRange = 0..2
                        entriesRes = arrayOf(R.string.over_any_network, R.string.over_wifi_only, R.string.dont_auto_update)
                        defaultValue = AppDownloadInstallJob.ONLY_ON_UNMETERED
                    }
                }
            }

            preferenceCategory {
                titleRes = R.string.locale
                listPreference(activity) {
                    key = Keys.dateFormat
                    titleRes = R.string.date_format
                    val now = Date()
                    entryValues =
                        listOf("", "MM/dd/yy", "dd/MM/yy", "yyyy-MM-dd", "dd MMM yyyy", "MMM dd, yyyy")
                    entries =
                        entryValues.map { value ->
                            val displayName =
                                value.ifEmpty { context.getString(R.string.system_default) }
                            val formattedDate = preferences.dateFormat(value).format(now)
                            "$displayName ($formattedDate)"
                        }
                    defaultValue = ""
                }
                listPreference(activity) {
                    key = "language"
                    isPersistent = false
                    title =
                        context.getString(R.string.language).let {
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                it.addBetaTag(context)
                            } else {
                                it
                            }
                        }
                    dialogTitleRes = R.string.language
                    val locales = mutableListOf<String>()
                    val availLocales = Locale.getAvailableLocales()
                    resources?.getXml(R.xml.locales_config).use { parser ->
                        parser ?: return@use
                        while (parser.next() != XmlResourceParser.END_DOCUMENT) {
                            if (parser.eventType == XmlResourceParser.START_TAG && parser.name == "locale") {
                                val locale =
                                    parser.getAttributeValue(
                                        "http://schemas.android.com/apk/res/android",
                                        "name",
                                    ) ?: continue
                                if (availLocales.contains(Locale.forLanguageTag(locale))) {
                                    locales.add(locale)
                                }
                            }
                        }
                    }
                    val localesMap =
                        locales
                            .associateBy { Locale.forLanguageTag(it) }
                            .toSortedMap { locale1, locale2 ->
                                val l1 =
                                    locale1
                                        .getDisplayName(locale1)
                                        .replaceFirstChar { it.uppercase(locale1) }
                                val l2 =
                                    locale2
                                        .getDisplayName(locale2)
                                        .replaceFirstChar { it.uppercase(locale2) }
                                l1.compareToCaseInsensitiveNaturalOrder(l2)
                            }
                    val localArray = localesMap.keys.filterNotNull().toTypedArray()
                    val localeList = LocaleListCompat.create(*localArray)
                    val sysDef = context.systemLangContext.getString(R.string.system_default)
                    entries = listOf(sysDef) +
                        localesMap.keys.map { locale ->
                            locale.getDisplayName(locale).replaceFirstChar { it.uppercase(locale) }
                        }
                    entryValues = listOf("") + localesMap.values
                    defaultValue = ""
                    val locale =
                        AppCompatDelegate
                            .getApplicationLocales()
                            .getFirstMatch(locales.toTypedArray())
                    if (locale != null) {
                        tempValue = localArray.indexOf(
                            if (locales.contains(locale.toLanguageTag())) {
                                locale
                            } else {
                                localeList.getFirstMatch(arrayOf(locale.toLanguageTag()))
                            },
                        ) + 1
                        tempEntry =
                            locale.getDisplayName(locale).replaceFirstChar { it.uppercase(locale) }
                    }

                    onChange {
                        val value = it as String
                        val appLocale: LocaleListCompat =
                            if (value.isBlank()) {
                                preferences.appLanguage().delete()
                                LocaleListCompat.getEmptyLocaleList()
                            } else {
                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                    preferences.appLanguage().set(value)
                                }
                                LocaleListCompat.forLanguageTags(value)
                            }
                        AppCompatDelegate.setApplicationLocales(appLocale)
                        true
                    }
                }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    infoPreference(R.string.language_requires_app_restart)
                }
            }
        }

    override fun onDestroyView(view: View) {
        super.onDestroyView(view)
        themePreference = null
    }

    override fun onSaveViewState(
        view: View,
        outState: Bundle,
    ) {
        outState.putInt(::lastThemeXLight.name, themePreference?.lastScrollPostionLight ?: 0)
        outState.putInt(::lastThemeXDark.name, themePreference?.lastScrollPostionDark ?: 0)
        super.onSaveInstanceState(outState)
    }

    override fun onRestoreViewState(
        view: View,
        savedViewState: Bundle,
    ) {
        super.onRestoreViewState(view, savedViewState)
        lastThemeXLight = savedViewState.getInt(::lastThemeXLight.name)
        lastThemeXDark = savedViewState.getInt(::lastThemeXDark.name)
        themePreference?.lastScrollPostionLight = lastThemeXLight
        themePreference?.lastScrollPostionDark = lastThemeXDark
    }
}
