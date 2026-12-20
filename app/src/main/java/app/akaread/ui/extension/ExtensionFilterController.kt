package app.akaread.ui.extension

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.akaread.R
import app.akaread.data.preference.minusAssign
import app.akaread.data.preference.plusAssign
import app.akaread.di.fromAppGraph
import app.akaread.extension.ExtensionManager
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.util.system.LocaleHelper

class ExtensionFilterController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.extensions

    private val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }

    @Composable
    override fun ComposeContent() {
        val enabledLangs by preferences.enabledLanguages().collectAsState()
        val availableExtensions by extensionManager.availableExtensionsFlow.collectAsState()
        val context = LocalContext.current
        val initialActiveLangs = remember { enabledLangs }

        val availableLangs =
            remember(availableExtensions, initialActiveLangs, context) {
                availableExtensions
                    .groupBy { it.lang }
                    .keys
                    .sortedWith(
                        compareBy(
                            { it !in initialActiveLangs },
                            { LocaleHelper.getSourceDisplayName(it, context) },
                        ),
                    )
            }

        ExtensionFilterScreen(
            languages = availableLangs,
            enabledLanguages = enabledLangs,
            contentPadding = contentPaddingValues(),
            onLanguageCheckedChange = { lang, checked ->
                if (checked) {
                    preferences.enabledLanguages() += lang
                } else {
                    preferences.enabledLanguages() -= lang
                }
            },
        )
    }
}

@Composable
private fun ExtensionFilterScreen(
    languages: List<String>,
    enabledLanguages: Set<String>,
    contentPadding: PaddingValues,
    onLanguageCheckedChange: (String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        items(languages, key = { it }) { lang ->
            val displayName = remember(lang, context) { LocaleHelper.getSourceDisplayName(lang, context) }
            SwitchPreferenceRow(
                title = displayName,
                checked = lang in enabledLanguages,
                onCheckedChange = { onLanguageCheckedChange(lang, it) },
            )
        }
    }
}
