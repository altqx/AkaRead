package app.akaread.ui.extension.compose

import android.content.Context
import app.akaread.R
import app.akaread.extension.model.Extension
import app.akaread.extension.model.InstallStep
import app.akaread.extension.model.InstalledExtensionsOrder
import app.akaread.extension.util.ExtensionLoader
import app.akaread.presentation.browse.ExtensionInstallStepUi
import app.akaread.presentation.browse.ExtensionItemUi
import app.akaread.presentation.browse.ExtensionKindUi
import app.akaread.presentation.browse.ExtensionSectionUi
import app.akaread.presentation.browse.ExtensionsSheetState
import app.akaread.presentation.browse.ExtensionsSheetTab
import app.akaread.ui.extension.ExtensionItem
import app.akaread.util.system.LocaleHelper
import app.akaread.util.system.timeSpanFromNow

fun ExtensionItem.toUi(
    context: Context,
    sortOrderValue: Int,
    updateDates: Map<String, Long> = emptyMap(),
    installDates: Map<String, Long> = emptyMap(),
): ExtensionItemUi {
    val ext = extension
    val updatedText =
        if (ext is Extension.Installed && !ext.hasUpdate) {
            when (InstalledExtensionsOrder.fromValue(sortOrderValue)) {
                InstalledExtensionsOrder.RecentlyUpdated ->
                    (updateDates[ext.pkgName] ?: ExtensionLoader.extensionUpdateDate(context, ext))
                        .takeUnless { it == 0L }
                        ?.let { context.timeSpanFromNow(R.string.updated_, it) }
                InstalledExtensionsOrder.RecentlyInstalled ->
                    (installDates[ext.pkgName] ?: ExtensionLoader.extensionInstallDate(context, ext))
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
    updateDates: Map<String, Long> = emptyMap(),
    installDates: Map<String, Long> = emptyMap(),
): ExtensionsSheetState {
    val installed = filter { it.extension !is Extension.Available }
    val availableByLang = LinkedHashMap<String, MutableList<ExtensionItemUi>>()
    var availableCount = 0
    forEach { item ->
        val ext = item.extension
        if (ext is Extension.Available) {
            availableCount++
            val title = item.header?.name ?: LocaleHelper.getSourceDisplayName(ext.lang, context)
            availableByLang
                .getOrPut(title) { mutableListOf() }
                .add(item.toUi(context, sortOrderValue, updateDates, installDates))
        }
    }
    return ExtensionsSheetState(
        installed = installed.map { it.toUi(context, sortOrderValue, updateDates, installDates) },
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
