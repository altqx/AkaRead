package eu.kanade.tachiyomi.ui.source.compose

import android.content.Context
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.presentation.browse.BrowseSourceUi
import eu.kanade.tachiyomi.presentation.browse.SourceLanguageSectionUi
import eu.kanade.tachiyomi.presentation.browse.SourceListState
import eu.kanade.tachiyomi.source.LocalSource
import eu.kanade.tachiyomi.source.icon
import eu.kanade.tachiyomi.source.includeLangInName
import eu.kanade.tachiyomi.ui.source.SourceItem
import eu.kanade.tachiyomi.ui.source.SourcePresenter
import eu.kanade.tachiyomi.util.system.LocaleHelper

fun SourceItem.toBrowseSourceUi(
    enabledLanguages: Set<String>,
    extensionManager: ExtensionManager?,
): BrowseSourceUi {
    val underPinned = header?.code == SourcePresenter.PINNED_KEY
    val underLastUsed = header?.code == SourcePresenter.LAST_USED_KEY
    val showLanguage = source.includeLangInName(enabledLanguages, extensionManager)
    return BrowseSourceUi(
        id = source.id,
        name = if (showLanguage && (underPinned || underLastUsed)) source.toString() else source.name,
        langCode = source.lang,
        langDisplayName =
            if ((underPinned || underLastUsed) && source.lang.isNotBlank()) {
                LocaleHelper.getDisplayName(source.lang)
            } else {
                null
            },
        iconModel = if (source.id == LocalSource.ID) R.mipmap.ic_local_source else source.icon(),
        isPinned = isPinned ?: underPinned,
        supportsLatest = source.supportsLatest,
    )
}

fun buildSourceListState(
    context: Context,
    sources: List<SourceItem>,
    lastUsed: SourceItem?,
    enabledLanguages: Set<String>,
    extensionManager: ExtensionManager?,
    isLoading: Boolean = false,
): SourceListState {
    val pinnedItems = sources.filter { it.header?.code == SourcePresenter.PINNED_KEY }
    val sectionItems = sources.filter { it.header?.code != SourcePresenter.PINNED_KEY }
    // groupBy onto LinkedHashMap preserves presenter order (by language, then name).
    val sections =
        sectionItems
            .groupBy { it.header?.code ?: it.source.lang }
            .map { (code, items) ->
                SourceLanguageSectionUi(
                    langCode = code,
                    title = LocaleHelper.getSourceDisplayName(code, context),
                    sources = items.map { it.toBrowseSourceUi(enabledLanguages, extensionManager) },
                )
            }
    return SourceListState(
        lastUsed = lastUsed?.toBrowseSourceUi(enabledLanguages, extensionManager),
        pinned = pinnedItems.map { it.toBrowseSourceUi(enabledLanguages, extensionManager) },
        sections = sections,
        isLoading = isLoading,
    )
}
