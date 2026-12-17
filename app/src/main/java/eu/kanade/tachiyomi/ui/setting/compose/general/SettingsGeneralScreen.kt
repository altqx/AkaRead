package eu.kanade.tachiyomi.ui.setting.compose.general

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.preference.PreferenceManager
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.updater.AppDownloadInstallJob
import eu.kanade.tachiyomi.ui.setting.compose.CategoryHeader
import eu.kanade.tachiyomi.ui.setting.compose.ClickPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.ListPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.SwitchPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.collectAsState
import eu.kanade.tachiyomi.util.system.materialAlertDialog
import java.util.Date
import eu.kanade.tachiyomi.data.preference.PreferenceKeys as Keys

data class LanguageOptions(
    val entries: List<String>,
    val entryValues: List<String>,
    val selectedIndex: Int,
)

@Composable
fun SettingsGeneralScreen(
    preferences: PreferencesHelper,
    showAutoUpdate: Boolean,
    languageTitle: String,
    languageOptions: LanguageOptions,
    onManageNotificationsClick: () -> Unit,
    onLanguageSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val context = LocalContext.current

    val startingTab by preferences.startingTab().collectAsState()
    val backReturnsToStart by preferences.backReturnsToStart().collectAsState()

    val flowPrefs =
        remember { FlowSharedPreferences(PreferenceManager.getDefaultSharedPreferences(context)) }
    val showSeriesPref = remember { flowPrefs.getBoolean(Keys.showSeriesInShortcuts, true) }
    val showSeriesInShortcuts by showSeriesPref.collectAsState()
    val showSourcesPref = remember { flowPrefs.getBoolean(Keys.showSourcesInShortcuts, true) }
    val showSourcesInShortcuts by showSourcesPref.collectAsState()
    val openChapterPref = remember { flowPrefs.getBoolean(Keys.openChapterInShortcuts, true) }
    val openChapterInShortcuts by openChapterPref.collectAsState()

    val shouldAutoUpdate by
        preferences.getInt(Keys.shouldAutoUpdate, AppDownloadInstallJob.ONLY_ON_UNMETERED).collectAsState()
    val dateFormat by preferences.getStringPref(Keys.dateFormat, "").collectAsState()

    val startingTabEntriesRes =
        listOf(
            R.string.last_used_library_recents,
            R.string.library,
            R.string.recents,
            R.string.browse,
        )
    val startingTabEntryValues = listOf(0, -1, -2, -3)
    val startingTabSummaryRes =
        when (startingTab) {
            -1 -> R.string.library
            -2 -> R.string.recents
            -3 -> R.string.browse
            else -> R.string.last_used_library_recents
        }
    val startingTabSelectedIndex =
        startingTabEntryValues.indexOf(if (startingTab in -3..-1) startingTab else 0)

    val autoUpdateEntriesRes =
        listOf(R.string.over_any_network, R.string.over_wifi_only, R.string.dont_auto_update)
    val autoUpdateEntryValues = (0..2).toList()
    val autoUpdateSelectedIndex = autoUpdateEntryValues.indexOf(shouldAutoUpdate)

    val dateFormatEntryValues =
        listOf("", "MM/dd/yy", "dd/MM/yy", "yyyy-MM-dd", "dd MMM yyyy", "MMM dd, yyyy")
    val now = Date()
    val dateFormatEntries =
        dateFormatEntryValues.map { value ->
            val displayName = value.ifEmpty { context.getString(R.string.system_default) }
            val formattedDate = preferences.dateFormat(value).format(now)
            "$displayName ($formattedDate)"
        }
    val dateFormatSelectedIndex = dateFormatEntryValues.indexOf(dateFormat)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = Keys.startingTab) {
            ListPreferenceRow(
                title = stringResource(R.string.starting_screen),
                summary = stringResource(startingTabSummaryRes),
                onClick = {
                    showSingleChoiceDialog(
                        context = context,
                        title = context.getString(R.string.starting_screen),
                        entries = startingTabEntriesRes.map { context.getString(it) },
                        selectedIndex = startingTabSelectedIndex,
                    ) { pos ->
                        preferences.startingTab().set(startingTabEntryValues[pos])
                    }
                },
            )
        }
        item(key = Keys.backToStart) {
            SwitchPreferenceRow(
                title = stringResource(R.string.back_to_start),
                summary = stringResource(R.string.pressing_back_to_start),
                checked = backReturnsToStart,
                onCheckedChange = { preferences.backReturnsToStart().set(it) },
            )
        }
        item(key = "pref_manage_notifications") {
            ClickPreferenceRow(
                title = stringResource(R.string.pref_manage_notifications),
                onClick = onManageNotificationsClick,
            )
        }
        item(key = "category_app_shortcuts") {
            CategoryHeader(title = stringResource(R.string.app_shortcuts))
        }
        item(key = Keys.showSeriesInShortcuts) {
            SwitchPreferenceRow(
                title = stringResource(R.string.show_recent_series),
                summary = stringResource(R.string.includes_recently_read_updated_added),
                checked = showSeriesInShortcuts,
                onCheckedChange = { showSeriesPref.set(it) },
            )
        }
        item(key = Keys.showSourcesInShortcuts) {
            SwitchPreferenceRow(
                title = stringResource(R.string.show_recent_sources),
                checked = showSourcesInShortcuts,
                onCheckedChange = { showSourcesPref.set(it) },
            )
        }
        item(key = Keys.openChapterInShortcuts) {
            SwitchPreferenceRow(
                title = stringResource(R.string.series_opens_new_chapters),
                summary = stringResource(R.string.no_new_chapters_open_details),
                checked = openChapterInShortcuts,
                onCheckedChange = { openChapterPref.set(it) },
            )
        }
        if (showAutoUpdate) {
            item(key = "category_auto_updates") {
                CategoryHeader(title = stringResource(R.string.auto_updates))
            }
            item(key = Keys.shouldAutoUpdate) {
                ListPreferenceRow(
                    title = stringResource(R.string.auto_update_app),
                    summary =
                        autoUpdateSelectedIndex
                            .takeIf { it != -1 }
                            ?.let { stringResource(autoUpdateEntriesRes[it]) }
                            ?: "",
                    onClick = {
                        showSingleChoiceDialog(
                            context = context,
                            title = context.getString(R.string.auto_update_app),
                            entries = autoUpdateEntriesRes.map { context.getString(it) },
                            selectedIndex = autoUpdateSelectedIndex,
                        ) { pos ->
                            preferences
                                .getInt(Keys.shouldAutoUpdate, AppDownloadInstallJob.ONLY_ON_UNMETERED)
                                .set(autoUpdateEntryValues[pos])
                        }
                    },
                )
            }
        }
        item(key = "category_locale") {
            CategoryHeader(title = stringResource(R.string.locale))
        }
        item(key = Keys.dateFormat) {
            ListPreferenceRow(
                title = stringResource(R.string.date_format),
                summary = dateFormatEntries.getOrNull(dateFormatSelectedIndex) ?: "",
                onClick = {
                    showSingleChoiceDialog(
                        context = context,
                        title = context.getString(R.string.date_format),
                        entries = dateFormatEntries,
                        selectedIndex = dateFormatSelectedIndex,
                    ) { pos ->
                        preferences.getStringPref(Keys.dateFormat, "").set(dateFormatEntryValues[pos])
                    }
                },
            )
        }
        item(key = "language") {
            ListPreferenceRow(
                title = languageTitle,
                summary = languageOptions.entries.getOrNull(languageOptions.selectedIndex) ?: "",
                onClick = {
                    showSingleChoiceDialog(
                        context = context,
                        title = context.getString(R.string.language),
                        entries = languageOptions.entries,
                        selectedIndex = languageOptions.selectedIndex,
                    ) { pos ->
                        onLanguageSelected(languageOptions.entryValues[pos])
                    }
                },
            )
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            item(key = "language_requires_app_restart") {
                ClickPreferenceRow(
                    title = stringResource(R.string.language_requires_app_restart),
                    icon = painterResource(R.drawable.ic_info_outline_24dp),
                    iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = {},
                    enabled = false,
                )
            }
        }
    }
}

private fun showSingleChoiceDialog(
    context: Context,
    title: String,
    entries: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
) {
    context
        .materialAlertDialog()
        .setTitle(title)
        .setSingleChoiceItems(entries.toTypedArray(), selectedIndex) { dialog, pos ->
            onSelected(pos)
            dialog.dismiss()
        }.setNegativeButton(android.R.string.cancel, null)
        .show()
}
