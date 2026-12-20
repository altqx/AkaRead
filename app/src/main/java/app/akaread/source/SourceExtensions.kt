package app.akaread.source

import eu.kanade.tachiyomi.source.Source

import android.graphics.drawable.Drawable
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.ExtensionManager
import app.akaread.extension.model.Extension
import app.akaread.di.AppGraph
import eu.kanade.tachiyomi.source.online.HttpSource

fun Source.includeLangInName(
    enabledLanguages: Set<String>,
    extensionManager: ExtensionManager? = null,
): Boolean {
    val httpSource = this as? HttpSource ?: return true
    val extManager = extensionManager ?: AppGraph.get().extensionManager
    val allExt = httpSource.getExtension(extManager)?.lang == "all"
    val onlyAll = httpSource.extOnlyHasAllLanguage(extManager)
    val isMultiLingual = enabledLanguages.filterNot { it == "all" }.size > 1
    return (isMultiLingual && allExt) || (lang == "all" && !onlyAll) || lang !in enabledLanguages
}

fun Source.nameBasedOnEnabledLanguages(
    enabledLanguages: Set<String>,
    extensionManager: ExtensionManager? = null,
): String = if (includeLangInName(enabledLanguages, extensionManager)) toString() else name

fun Source.icon(): Drawable? = AppGraph.get().extensionManager.getAppIconForSource(this)

fun Source.pkgName(): String? = AppGraph.get().extensionManager.getPackageName(id)

fun Source.isIncognitoMode(): Boolean = isIncognitoModeForSource(id)

/**
 * Whether [sourceId] should be treated as incognito, either because global incognito mode
 * is on or because the extension providing it has per-extension incognito mode enabled.
 */
fun isIncognitoModeForSource(
    sourceId: Long?,
    preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
): Boolean {
    if (preferences.incognitoMode().get()) return true
    if (sourceId == null) return false
    val pkgName = AppGraph.get().extensionManager.getPackageName(sourceId) ?: return false
    return pkgName in preferences.incognitoExtensions().get()
}

fun HttpSource.getExtension(extensionManager: ExtensionManager? = null): Extension.Installed? =
    (extensionManager ?: AppGraph.get().extensionManager).installedExtensionsFlow.value.find { it.sources.contains(this) }

fun HttpSource.extOnlyHasAllLanguage(extensionManager: ExtensionManager? = null): Boolean =
    getExtension(extensionManager)?.sources?.all { it.lang == "all" } ?: true
