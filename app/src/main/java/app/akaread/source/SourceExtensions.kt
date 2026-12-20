package app.akaread.source

import eu.kanade.tachiyomi.source.Source

import android.graphics.drawable.Drawable
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.ExtensionManager
import app.akaread.extension.model.Extension
import eu.kanade.tachiyomi.source.online.HttpSource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

fun Source.includeLangInName(
    enabledLanguages: Set<String>,
    extensionManager: ExtensionManager? = null,
): Boolean {
    val httpSource = this as? HttpSource ?: return true
    val extManager = extensionManager ?: Injekt.get()
    val allExt = httpSource.getExtension(extManager)?.lang == "all"
    val onlyAll = httpSource.extOnlyHasAllLanguage(extManager)
    val isMultiLingual = enabledLanguages.filterNot { it == "all" }.size > 1
    return (isMultiLingual && allExt) || (lang == "all" && !onlyAll) || lang !in enabledLanguages
}

fun Source.nameBasedOnEnabledLanguages(
    enabledLanguages: Set<String>,
    extensionManager: ExtensionManager? = null,
): String = if (includeLangInName(enabledLanguages, extensionManager)) toString() else name

fun Source.icon(): Drawable? = Injekt.get<ExtensionManager>().getAppIconForSource(this)

fun Source.pkgName(): String? = Injekt.get<ExtensionManager>().getPackageName(id)

fun Source.isIncognitoMode(): Boolean = isIncognitoModeForSource(id)

/**
 * Whether [sourceId] should be treated as incognito, either because global incognito mode
 * is on or because the extension providing it has per-extension incognito mode enabled.
 */
fun isIncognitoModeForSource(
    sourceId: Long?,
    preferences: PreferencesHelper = Injekt.get(),
): Boolean {
    if (preferences.incognitoMode().get()) return true
    if (sourceId == null) return false
    val pkgName = Injekt.get<ExtensionManager>().getPackageName(sourceId) ?: return false
    return pkgName in preferences.incognitoExtensions().get()
}

fun HttpSource.getExtension(extensionManager: ExtensionManager? = null): Extension.Installed? =
    (extensionManager ?: Injekt.get()).installedExtensionsFlow.value.find { it.sources.contains(this) }

fun HttpSource.extOnlyHasAllLanguage(extensionManager: ExtensionManager? = null): Boolean =
    getExtension(extensionManager)?.sources?.all { it.lang == "all" } ?: true
