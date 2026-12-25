package app.akaread.presentation.browse

import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import app.akaread.R
import app.akaread.data.preference.PreferenceValues
import app.akaread.extension.model.ContentWarning
import app.akaread.presentation.core.components.AkaDropdownMenu
import app.akaread.presentation.core.components.AkaDropdownMenuItem
import app.akaread.util.compose.AppComposeTheme
import java.util.Locale

@Composable
fun ExtensionSheetToolbar(
    selectedOuterTab: Int,
    migrationTitle: String?,
    searchActive: Boolean,
    searchQuery: String,
    pendingSearchFocus: Boolean,
    onSearchFocusConsumed: () -> Unit,
    onSearchOpen: () -> Unit,
    onSearchClose: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCloseClick: () -> Unit,
    onFilterClick: () -> Unit,
    onReposClick: () -> Unit,
    migrationSortOrder: Int,
    onMigrationSortOrderChange: (Int) -> Unit,
    onSourcesSettingsClick: () -> Unit,
    onMigrationGuideClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onExtensionTab = selectedOuterTab == 0
    if (onExtensionTab && searchActive) {
        val focusRequester = remember { FocusRequester() }
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val textFieldState = rememberTextFieldState(initialText = searchQuery)
        val currentQuery by rememberUpdatedState(searchQuery)
        val currentOnQueryChange by rememberUpdatedState(onSearchQueryChange)

        LaunchedEffect(searchQuery) {
            if (textFieldState.text.toString() != searchQuery) {
                textFieldState.setTextAndPlaceCursorAtEnd(searchQuery)
            }
        }
        LaunchedEffect(textFieldState) {
            snapshotFlow { textFieldState.text.toString() }.collect { text ->
                if (text != currentQuery) {
                    currentOnQueryChange(text)
                }
            }
        }
        LaunchedEffect(pendingSearchFocus) {
            if (pendingSearchFocus) {
                onSearchFocusConsumed()
                try {
                    focusRequester.requestFocus()
                } catch (_: Exception) {
                }
                keyboardController?.show()
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().height(44.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                ) {
                    IconButton(
                        onClick = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            textFieldState.clearText()
                            onSearchClose()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.weight(1f).padding(end = if (textFieldState.text.isEmpty()) 12.dp else 0.dp),
                    ) {
                        if (textFieldState.text.isEmpty()) {
                            Text(
                                text = stringResource(R.string.search_extensions),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            state = textFieldState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle =
                                MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            onKeyboardAction = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            },
                            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                        )
                    }
                    if (textFieldState.text.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                textFieldState.clearText()
                                onSearchQueryChange("")
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.clear),
                            )
                        }
                    }
                }
            }
        }
        return
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
    ) {
        IconButton(onClick = onCloseClick) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.close),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text =
                if (onExtensionTab) {
                    stringResource(R.string.extensions)
                } else {
                    migrationTitle ?: stringResource(R.string.source_migration)
                },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        if (onExtensionTab) {
            IconButton(onClick = onSearchOpen) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = stringResource(R.string.search),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(onClick = onFilterClick) {
                Icon(
                    painter = painterResource(R.drawable.ic_language_24dp),
                    contentDescription = stringResource(R.string.filter_languages),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(onClick = onReposClick) {
                Icon(
                    painter = painterResource(R.drawable.ic_extension_update_24dp),
                    contentDescription = stringResource(R.string.extension_repos),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        } else {
            var sortMenuExpanded by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { sortMenuExpanded = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_sort_24dp),
                        contentDescription = stringResource(R.string.sort_by),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                AkaDropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                ) {
                    PreferenceValues.MigrationSourceOrder.entries.forEach { order ->
                        AkaDropdownMenuItem(
                            text = stringResource(order.titleResId),
                            selected = order.value == migrationSortOrder,
                            onClick = {
                                sortMenuExpanded = false
                                onMigrationSortOrderChange(order.value)
                            },
                        )
                    }
                }
            }
            IconButton(onClick = onSourcesSettingsClick) {
                Icon(
                    painter = painterResource(R.drawable.ic_tune_24dp),
                    contentDescription = stringResource(R.string.options),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(onClick = onMigrationGuideClick) {
                Icon(
                    painter = painterResource(R.drawable.ic_help_24dp),
                    contentDescription = stringResource(R.string.source_migration_guide),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

enum class ExtensionsSheetTab {
    INSTALLED,
    AVAILABLE,
}

enum class ExtensionKindUi {
    INSTALLED,
    AVAILABLE,
    UNTRUSTED,
    NOT_LOADED,
}

enum class ExtensionInstallStepUi {
    PENDING,
    DOWNLOADING,
    LOADING,
    INSTALLING,
    INSTALLED,
    ERROR,
    DONE,
}

data class ExtensionItemUi(
    val pkgName: String,
    val name: String,
    val versionName: String,
    val langDisplayName: String? = null,
    val iconModel: Any? = null,
    val kind: ExtensionKindUi,
    val hasUpdate: Boolean = false,
    val isObsolete: Boolean = false,
    val isNsfw: Boolean = false,
    val contentWarning: ContentWarning = if (isNsfw) ContentWarning.NSFW else ContentWarning.SAFE,
    val installStep: ExtensionInstallStepUi? = null,
    val installProgress: Float? = null,
    val showWebViewButton: Boolean = false,
    val updatedText: String? = null,
    val statusText: String? = null,
)

data class ExtensionSectionUi(
    val title: String,
    val items: List<ExtensionItemUi>,
)

data class ExtensionsSheetState(
    val installed: List<ExtensionItemUi> = emptyList(),
    val availableSections: List<ExtensionSectionUi> = emptyList(),
    val selectedTab: ExtensionsSheetTab = ExtensionsSheetTab.INSTALLED,
    val updateCount: Int = 0,
    val availableBadgeCount: Int? = null,
    val installedTabTitle: String? = null,
    val availableTabTitle: String? = null,
    val query: String = "",
    val isLoading: Boolean = false,
    val installPrivately: Boolean = false,
    val sortOrderValue: Int = 0,
)

@Composable
fun ExtensionsSheetContent(
    state: ExtensionsSheetState,
    modifier: Modifier = Modifier,
    onTabSelected: (ExtensionsSheetTab) -> Unit = {},
    onExtensionClick: (ExtensionItemUi) -> Unit = {},
    onActionButtonClick: (ExtensionItemUi) -> Unit = {},
    onInstallClick: (ExtensionItemUi) -> Unit = {},
    onUntrustedClick: (ExtensionItemUi) -> Unit = {},
    onCancelClick: (ExtensionItemUi) -> Unit = {},
    onWebViewClick: (ExtensionItemUi) -> Unit = {},
    onUpdateAllClick: () -> Unit = {},
    onSortOrderChange: ((Int) -> Unit)? = null,
    onQueryChange: ((String) -> Unit)? = null,
    onLongPress: (ExtensionItemUi) -> Unit = {},
) {
    val installedListState = rememberLazyListState()
    val availableListState = rememberLazyListState()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ExtensionsFilterPill(
                label = state.installedTabTitle ?: stringResource(R.string.installed),
                badgeCount = state.updateCount,
                selected = state.selectedTab == ExtensionsSheetTab.INSTALLED,
                onClick = { onTabSelected(ExtensionsSheetTab.INSTALLED) },
            )
            ExtensionsFilterPill(
                label = state.availableTabTitle ?: "Available",
                badgeCount = state.availableBadgeCount ?: 0,
                selected = state.selectedTab == ExtensionsSheetTab.AVAILABLE,
                onClick = { onTabSelected(ExtensionsSheetTab.AVAILABLE) },
            )
            Spacer(modifier = Modifier.weight(1f))
            if (state.selectedTab == ExtensionsSheetTab.INSTALLED && onSortOrderChange != null) {
                SortOrderMenuButton(
                    sortOrderValue = state.sortOrderValue,
                    onSortOrderChange = onSortOrderChange,
                )
            }
        }

        if (onQueryChange != null) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text(stringResource(R.string.search_extensions)) },
                singleLine = true,
            )
        }

        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        when (state.selectedTab) {
            ExtensionsSheetTab.INSTALLED ->
                InstalledExtensionsList(
                    state = state,
                    listState = installedListState,
                    onExtensionClick = onExtensionClick,
                    onActionButtonClick = onActionButtonClick,
                    onInstallClick = onInstallClick,
                    onUntrustedClick = onUntrustedClick,
                    onCancelClick = onCancelClick,
                    onWebViewClick = onWebViewClick,
                    onUpdateAllClick = onUpdateAllClick,
                    onLongPress = onLongPress,
                )
            ExtensionsSheetTab.AVAILABLE ->
                AvailableExtensionsList(
                    state = state,
                    listState = availableListState,
                    onExtensionClick = onExtensionClick,
                    onActionButtonClick = onActionButtonClick,
                    onInstallClick = onInstallClick,
                    onUntrustedClick = onUntrustedClick,
                    onCancelClick = onCancelClick,
                    onWebViewClick = onWebViewClick,
                    onLongPress = onLongPress,
                )
        }
    }
}

@Composable
private fun ExtensionsFilterPill(
    label: String,
    badgeCount: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors =
            FilterChipDefaults.filterChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
        border =
            FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = selected,
                borderColor = Color.Transparent,
                selectedBorderColor = Color.Transparent,
            ),
        label = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (badgeCount > 0) {
                    val bg =
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        }
                    val fg =
                        if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .clip(CircleShape)
                                .background(bg)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = fg,
                            maxLines = 1,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun InstalledExtensionsList(
    state: ExtensionsSheetState,
    listState: LazyListState,
    onExtensionClick: (ExtensionItemUi) -> Unit,
    onActionButtonClick: (ExtensionItemUi) -> Unit,
    onInstallClick: (ExtensionItemUi) -> Unit,
    onUntrustedClick: (ExtensionItemUi) -> Unit,
    onCancelClick: (ExtensionItemUi) -> Unit,
    onWebViewClick: (ExtensionItemUi) -> Unit,
    onUpdateAllClick: () -> Unit,
    onLongPress: (ExtensionItemUi) -> Unit,
) {
    val updates =
        remember(state.installed) {
            state.installed.filter { it.kind == ExtensionKindUi.INSTALLED && it.hasUpdate }
        }
    val installed =
        remember(state.installed) {
            state.installed.filter { it.kind == ExtensionKindUi.INSTALLED && !it.hasUpdate }
        }
    val untrusted =
        remember(state.installed) {
            state.installed.filter { it.kind == ExtensionKindUi.UNTRUSTED }
        }
    val notLoaded =
        remember(state.installed) {
            state.installed.filter { it.kind == ExtensionKindUi.NOT_LOADED }
        }
    val updateKeys = remember(updates) { buildExtensionKeys(updates, "updates") }
    val installedKeys = remember(installed) { buildExtensionKeys(installed, "installed") }
    val untrustedKeys = remember(untrusted) { buildExtensionKeys(untrusted, "untrusted") }
    val notLoadedKeys = remember(notLoaded) { buildExtensionKeys(notLoaded, "notLoaded") }
    val canUpdateAll = updates.any { it.installStep == null || it.installStep == ExtensionInstallStepUi.ERROR }
    val nestedScrollInterop = rememberNestedScrollInteropConnection()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().nestedScroll(nestedScrollInterop),
    ) {
        if (updates.isNotEmpty()) {
            item(key = "updates_header", contentType = "header") {
                ExtensionSectionHeader(
                    title = pluralStringResource(R.plurals._updates_pending, updates.size, updates.size),
                    actionText = stringResource(R.string.update_all),
                    actionEnabled = canUpdateAll,
                    onActionClick = onUpdateAllClick,
                )
            }
            itemsIndexed(
                items = updates,
                key = { index, item -> updateKeys.getOrElse(index) { "updates_${item.pkgName}#$index" } },
                contentType = { _, _ -> "extension" },
            ) { _, item ->
                ExtensionRow(
                    item = item,
                    state = state,
                    onExtensionClick = onExtensionClick,
                    onActionButtonClick = onActionButtonClick,
                    onInstallClick = onInstallClick,
                    onUntrustedClick = onUntrustedClick,
                    onCancelClick = onCancelClick,
                    onWebViewClick = onWebViewClick,
                    onLongPress = onLongPress,
                )
            }
        }

        if (installed.isNotEmpty() || untrusted.isNotEmpty() || notLoaded.isNotEmpty()) {
            if (updates.isNotEmpty()) {
                item(key = "installed_header", contentType = "header") {
                    ExtensionSectionHeader(title = stringResource(R.string.installed))
                }
            }
            itemsIndexed(
                items = installed,
                key = { index, item -> installedKeys.getOrElse(index) { "installed_${item.pkgName}#$index" } },
                contentType = { _, _ -> "extension" },
            ) { _, item ->
                ExtensionRow(
                    item = item,
                    state = state,
                    onExtensionClick = onExtensionClick,
                    onActionButtonClick = onActionButtonClick,
                    onInstallClick = onInstallClick,
                    onUntrustedClick = onUntrustedClick,
                    onCancelClick = onCancelClick,
                    onWebViewClick = onWebViewClick,
                    onLongPress = onLongPress,
                )
            }
            itemsIndexed(
                items = untrusted,
                key = { index, item -> untrustedKeys.getOrElse(index) { "untrusted_${item.pkgName}#$index" } },
                contentType = { _, _ -> "extension" },
            ) { _, item ->
                ExtensionRow(
                    item = item,
                    state = state,
                    onExtensionClick = onExtensionClick,
                    onActionButtonClick = onActionButtonClick,
                    onInstallClick = onInstallClick,
                    onUntrustedClick = onUntrustedClick,
                    onCancelClick = onCancelClick,
                    onWebViewClick = onWebViewClick,
                    onLongPress = onLongPress,
                )
            }
            itemsIndexed(
                items = notLoaded,
                key = { index, item -> notLoadedKeys.getOrElse(index) { "notLoaded_${item.pkgName}#$index" } },
                contentType = { _, _ -> "extension" },
            ) { _, item ->
                ExtensionRow(
                    item = item,
                    state = state,
                    onExtensionClick = onExtensionClick,
                    onActionButtonClick = onActionButtonClick,
                    onInstallClick = onInstallClick,
                    onUntrustedClick = onUntrustedClick,
                    onCancelClick = onCancelClick,
                    onWebViewClick = onWebViewClick,
                    onLongPress = onLongPress,
                )
            }
        }

        if (state.installed.isEmpty() && !state.isLoading) {
            item(key = "installed_empty", contentType = "empty") {
                ExtensionsEmptyText()
            }
        }
    }
}

@Composable
private fun SortOrderMenuButton(
    sortOrderValue: Int,
    onSortOrderChange: (Int) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val sortOptions =
        listOf(
            0 to R.string.alphabetically,
            1 to R.string.recently_updated,
            2 to R.string.recently_installed,
            3 to R.string.language,
        )
    Box {
        IconButton(
            onClick = { menuExpanded = true },
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Sort,
                contentDescription = stringResource(R.string.sort),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        AkaDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            sortOptions.forEach { (value, labelRes) ->
                AkaDropdownMenuItem(
                    text = stringResource(labelRes),
                    selected = value == sortOrderValue,
                    onClick = {
                        menuExpanded = false
                        onSortOrderChange(value)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AvailableExtensionsList(
    state: ExtensionsSheetState,
    listState: LazyListState,
    onExtensionClick: (ExtensionItemUi) -> Unit,
    onActionButtonClick: (ExtensionItemUi) -> Unit,
    onInstallClick: (ExtensionItemUi) -> Unit,
    onUntrustedClick: (ExtensionItemUi) -> Unit,
    onCancelClick: (ExtensionItemUi) -> Unit,
    onWebViewClick: (ExtensionItemUi) -> Unit,
    onLongPress: (ExtensionItemUi) -> Unit,
) {
    val nestedScrollInterop = rememberNestedScrollInteropConnection()
    val nonEmptySections =
        remember(state.availableSections) {
            state.availableSections.filter { it.items.isNotEmpty() }
        }
    val sectionItemKeys =
        remember(nonEmptySections) {
            nonEmptySections.mapIndexed { sectionIndex, section ->
                buildExtensionKeys(section.items, "avail_${sectionIndex}_${section.title}")
            }
        }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().nestedScroll(nestedScrollInterop),
    ) {
        nonEmptySections.forEachIndexed { sectionIndex, section ->
            item(key = "available_header_${sectionIndex}_${section.title}", contentType = "header") {
                ExtensionSectionHeader(title = section.title)
            }
            val keys = sectionItemKeys[sectionIndex]
            itemsIndexed(
                items = section.items,
                key = { itemIndex, item -> keys.getOrElse(itemIndex) { "avail_${sectionIndex}_${item.pkgName}_$itemIndex" } },
                contentType = { _, _ -> "extension" },
            ) { _, item ->
                ExtensionRow(
                    item = item,
                    state = state,
                    onExtensionClick = onExtensionClick,
                    onActionButtonClick = onActionButtonClick,
                    onInstallClick = onInstallClick,
                    onUntrustedClick = onUntrustedClick,
                    onCancelClick = onCancelClick,
                    onWebViewClick = onWebViewClick,
                    onLongPress = onLongPress,
                )
            }
        }

        if (state.availableSections.all { it.items.isEmpty() }) {
            item(key = "available_empty", contentType = "empty") {
                if (state.isLoading) {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        LoadingIndicator()
                    }
                } else {
                    ExtensionsEmptyText()
                }
            }
        }
    }
}

private fun buildExtensionKeys(
    items: List<ExtensionItemUi>,
    prefix: String,
): List<String> {
    if (items.isEmpty()) return emptyList()
    val counts = HashMap<String, Int>(items.size)
    return items.map { item ->
        val count = (counts[item.pkgName] ?: 0) + 1
        counts[item.pkgName] = count
        if (count == 1) "${prefix}_${item.pkgName}" else "${prefix}_${item.pkgName}#$count"
    }
}

@Composable
private fun ExtensionsEmptyText() {
    Text(
        text = stringResource(R.string.no_results_found),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(32.dp),
    )
}

@Composable
private fun ExtensionSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    actionEnabled: Boolean = true,
    onActionClick: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (actionText != null) {
                TextButton(onClick = onActionClick, enabled = actionEnabled) {
                    Text(actionText)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExtensionRow(
    item: ExtensionItemUi,
    state: ExtensionsSheetState,
    onExtensionClick: (ExtensionItemUi) -> Unit,
    onActionButtonClick: (ExtensionItemUi) -> Unit,
    onInstallClick: (ExtensionItemUi) -> Unit,
    onUntrustedClick: (ExtensionItemUi) -> Unit,
    onCancelClick: (ExtensionItemUi) -> Unit,
    onWebViewClick: (ExtensionItemUi) -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: (ExtensionItemUi) -> Unit = {},
) {
    val warningText =
        when {
            item.isObsolete -> stringResource(R.string.orphaned).uppercase(Locale.ROOT)
            item.contentWarning == ContentWarning.MIXED -> stringResource(R.string.ext_content_warning_mixed).uppercase(Locale.ROOT)
            item.isNsfw -> stringResource(R.string.nsfw_short).uppercase(Locale.ROOT)
            else -> null
        }
    val subtitleParts =
        buildList {
            if (item.updatedText == null &&
                item.kind != ExtensionKindUi.UNTRUSTED &&
                item.kind != ExtensionKindUi.NOT_LOADED &&
                !item.langDisplayName.isNullOrBlank()
            ) {
                add(item.langDisplayName)
            }
            add(item.versionName)
            item.statusText?.let { add(it) }
            item.updatedText?.let { add(it) }
        }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { if (item.kind == ExtensionKindUi.UNTRUSTED) onUntrustedClick(item) else onExtensionClick(item) },
                        onLongClick = { onLongPress(item) },
                    ).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (item.kind) {
                ExtensionKindUi.UNTRUSTED -> {
                    Icon(
                        painter = painterResource(R.drawable.ic_app_untrusted_24dp),
                        contentDescription = stringResource(R.string.untrusted_extension),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp).padding(12.dp),
                    )
                }
                ExtensionKindUi.NOT_LOADED -> {
                    Icon(
                        painter = painterResource(R.drawable.ic_warning_white_24dp),
                        contentDescription = stringResource(R.string.extension_not_loaded),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp).padding(12.dp),
                    )
                }
                else -> {
                    AsyncImage(
                        model = item.iconModel,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = subtitleParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (warningText != null) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = warningText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            if (item.showWebViewButton &&
                item.kind == ExtensionKindUi.AVAILABLE &&
                item.installProgress == null &&
                item.installStep != ExtensionInstallStepUi.DONE
            ) {
                IconButton(onClick = { onWebViewClick(item) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_open_in_webview_24dp),
                        contentDescription = stringResource(R.string.open_in_webview),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            ExtensionActionButton(
                item = item,
                installPrivately = state.installPrivately,
                onActionButtonClick = { onActionButtonClick(item) },
                onInstallClick = { onInstallClick(item) },
                onUntrustedClick = { onUntrustedClick(item) },
            )
            if (item.installProgress != null) {
                IconButton(onClick = { onCancelClick(item) }) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cancel),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (item.installProgress != null) {
            LinearProgressIndicator(
                progress = { item.installProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(2.dp),
            )
        }
    }
}

@Composable
private fun ExtensionActionButton(
    item: ExtensionItemUi,
    installPrivately: Boolean,
    onActionButtonClick: () -> Unit,
    onInstallClick: () -> Unit,
    onUntrustedClick: () -> Unit,
) {
    when (item.installStep) {
        ExtensionInstallStepUi.DONE -> Unit
        ExtensionInstallStepUi.PENDING -> DisabledStepButton(stringResource(R.string.pending))
        ExtensionInstallStepUi.DOWNLOADING -> DisabledStepButton(stringResource(R.string.downloading))
        ExtensionInstallStepUi.LOADING -> DisabledStepButton(stringResource(R.string.loading))
        ExtensionInstallStepUi.INSTALLING -> DisabledStepButton(stringResource(R.string.installing))
        ExtensionInstallStepUi.INSTALLED -> DisabledStepButton(stringResource(R.string.installed))
        ExtensionInstallStepUi.ERROR -> TextButton(onClick = onActionButtonClick) { Text(stringResource(R.string.retry)) }
        null ->
            when (item.kind) {
                ExtensionKindUi.INSTALLED -> {
                    if (item.hasUpdate) {
                        Button(onClick = onActionButtonClick) { Text(stringResource(R.string.update)) }
                    } else {
                        TextButton(onClick = onActionButtonClick) { Text(stringResource(R.string.settings)) }
                    }
                }
                ExtensionKindUi.UNTRUSTED -> OutlinedButton(onClick = onUntrustedClick) { Text(stringResource(R.string.trust)) }
                ExtensionKindUi.NOT_LOADED ->
                    TextButton(onClick = onActionButtonClick) {
                        Text(stringResource(R.string.extension_not_loaded_details))
                    }
                ExtensionKindUi.AVAILABLE ->
                    OutlinedButton(onClick = onInstallClick) {
                        Text(stringResource(if (installPrivately) R.string.add else R.string.install))
                    }
            }
    }
}

@Composable
private fun DisabledStepButton(text: String) {
    TextButton(onClick = {}, enabled = false) { Text(text) }
}

private fun previewExtensionsState() =
    ExtensionsSheetState(
        installed =
            listOf(
                ExtensionItemUi(
                    pkgName = "app.akaread.extension.en.example",
                    name = "Example Source",
                    versionName = "1.4.2",
                    langDisplayName = "English",
                    kind = ExtensionKindUi.INSTALLED,
                    hasUpdate = true,
                ),
                ExtensionItemUi(
                    pkgName = "app.akaread.extension.ja.raw",
                    name = "Raw Senpai",
                    versionName = "0.9.0",
                    langDisplayName = "Japanese",
                    kind = ExtensionKindUi.INSTALLED,
                    updatedText = "Updated 3 days ago",
                ),
                ExtensionItemUi(
                    pkgName = "app.akaread.extension.unknown",
                    name = "Unknown Ext",
                    versionName = "13",
                    kind = ExtensionKindUi.UNTRUSTED,
                ),
            ),
        availableSections =
            listOf(
                ExtensionSectionUi(
                    title = "English",
                    items =
                        listOf(
                            ExtensionItemUi(
                                pkgName = "app.akaread.extension.en.available",
                                name = "Available Source",
                                versionName = "1.0.0",
                                langDisplayName = "English",
                                kind = ExtensionKindUi.AVAILABLE,
                                showWebViewButton = true,
                            ),
                        ),
                ),
            ),
        selectedTab = ExtensionsSheetTab.INSTALLED,
        updateCount = 1,
        availableTabTitle = "Available",
    )

@Preview(name = "ExtensionsSheet", showBackground = true)
@Composable
private fun ExtensionsSheetPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            ExtensionsSheetContent(state = previewExtensionsState())
        }
    }
}

@Preview(name = "ExtensionsSheet (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ExtensionsSheetNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            ExtensionsSheetContent(state = previewExtensionsState(), modifier = Modifier.fillMaxWidth())
        }
    }
}
