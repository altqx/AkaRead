package eu.kanade.tachiyomi.ui.extension.compose

import android.content.Context
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.InstallStep
import eu.kanade.tachiyomi.extension.model.InstalledExtensionsOrder
import eu.kanade.tachiyomi.extension.util.ExtensionLoader
import eu.kanade.tachiyomi.presentation.browse.ExtensionInstallStepUi
import eu.kanade.tachiyomi.presentation.browse.ExtensionItemUi
import eu.kanade.tachiyomi.presentation.browse.ExtensionKindUi
import eu.kanade.tachiyomi.presentation.browse.ExtensionSectionUi
import eu.kanade.tachiyomi.presentation.browse.ExtensionsSheetState
import eu.kanade.tachiyomi.presentation.browse.ExtensionsSheetTab
import eu.kanade.tachiyomi.ui.extension.ExtensionItem
import eu.kanade.tachiyomi.util.system.LocaleHelper
import eu.kanade.tachiyomi.util.system.timeSpanFromNow

fun ExtensionItem.toUi(
    context: Context,
    sortOrderValue: Int,
): ExtensionItemUi {
    val ext = extension
    val updatedText =
        if (ext is Extension.Installed && !ext.hasUpdate) {
            when (InstalledExtensionsOrder.fromValue(sortOrderValue)) {
                InstalledExtensionsOrder.RecentlyUpdated ->
                    ExtensionLoader
                        .extensionUpdateDate(context, ext)
                        .takeUnless { it == 0L }
                        ?.let { context.timeSpanFromNow(R.string.updated_, it) }
                InstalledExtensionsOrder.RecentlyInstalled ->
                    ExtensionLoader
                        .extensionInstallDate(context, ext)
                        .takeUnless { it == 0L }
                        ?.let {
                            context.timeSpanFromNow(
                                if (ext.isShared) R.string.installed_ else R.string.added_,
                                it,
                            )
                        }
                else -> null
            }
        } else {
            null
        }
    return ExtensionItemUi(
        pkgName = ext.pkgName,
        name = ext.name,
        versionName = ext.versionName,
        langDisplayName = ext.lang?.takeIf { it.isNotBlank() }?.let { LocaleHelper.getDisplayName(it) },
        iconModel =
            when (ext) {
                is Extension.Installed -> ext.icon
                is Extension.Available -> ext.iconUrl
                is Extension.Untrusted, is Extension.NotLoaded -> null
            },
        kind =
            when (ext) {
                is Extension.Installed -> ExtensionKindUi.INSTALLED
                is Extension.Available -> ExtensionKindUi.AVAILABLE
                is Extension.Untrusted -> ExtensionKindUi.UNTRUSTED
                is Extension.NotLoaded -> ExtensionKindUi.NOT_LOADED
            },
        hasUpdate = (ext as? Extension.Installed)?.hasUpdate ?: false,
        isObsolete = (ext as? Extension.Installed)?.isObsolete ?: false,
        isNsfw = ext.isNsfw,
        contentWarning = ext.contentWarning,
        installStep = installStep?.toUi(),
        installProgress = sessionProgress?.let { it / 100f },
        showWebViewButton =
            ext is Extension.Available && ext.sources.any { it.baseUrl.isNotBlank() },
        updatedText = updatedText,
        statusText =
            if (ext is Extension.NotLoaded) {
                context.getString(
                    when (ext.reason) {
                        is Extension.NotLoaded.Reason.Untrusted -> R.string.untrusted_extension
                        else -> R.string.extension_not_loaded
                    },
                )
            } else {
                null
            },
    )
}

fun InstallStep.toUi(): ExtensionInstallStepUi =
    when (this) {
        InstallStep.Pending -> ExtensionInstallStepUi.PENDING
        InstallStep.Downloading -> ExtensionInstallStepUi.DOWNLOADING
        InstallStep.Loading -> ExtensionInstallStepUi.LOADING
        InstallStep.Installing -> ExtensionInstallStepUi.INSTALLING
        InstallStep.Installed -> ExtensionInstallStepUi.INSTALLED
        InstallStep.Error -> ExtensionInstallStepUi.ERROR
        InstallStep.Done -> ExtensionInstallStepUi.DONE
    }

// Caller passes the already query-filtered list (mirrors the old drawExtensions filter).
fun List<ExtensionItem>.toExtensionsSheetState(
    context: Context,
    sortOrderValue: Int,
    selectedTab: ExtensionsSheetTab,
    updateCount: Int,
    installPrivately: Boolean,
    isLoading: Boolean = false,
): ExtensionsSheetState {
    val installed = filter { it.extension !is Extension.Available }
    val availableByLang = LinkedHashMap<String, MutableList<ExtensionItemUi>>()
    var availableCount = 0
    forEach { item ->
        val ext = item.extension
        if (ext is Extension.Available) {
            availableCount++
            val title = item.header?.name ?: LocaleHelper.getSourceDisplayName(ext.lang, context)
            availableByLang.getOrPut(title) { mutableListOf() }.add(item.toUi(context, sortOrderValue))
        }
    }
    return ExtensionsSheetState(
        installed = installed.map { it.toUi(context, sortOrderValue) },
        availableSections = availableByLang.map { (title, items) -> ExtensionSectionUi(title, items) },
        selectedTab = selectedTab,
        updateCount = updateCount,
        availableBadgeCount = availableCount.takeIf { it > 0 },
        query = "",
        isLoading = isLoading,
        installPrivately = installPrivately,
        sortOrderValue = sortOrderValue,
    )
}
