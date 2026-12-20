package app.akaread.ui.manga.chapter.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DisabledByDefault
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.database.models.Manga
import app.akaread.presentation.core.components.HostWindowBlurEffect
import app.akaread.ui.main.compose.rememberBlurBarsEnabled
import app.akaread.ui.manga.MangaDetailsPresenter
import app.akaread.ui.manga.compose.formatLanguageDisplayName
import app.akaread.util.chapter.ChapterUtil
import app.akaread.widget.SortTextView
import app.akaread.widget.TriStateCheckBox
import java.util.Locale

private val SectionCardShape = RoundedCornerShape(16.dp)
private val SortOptionShape = RoundedCornerShape(12.dp)
private val ChipShape = RoundedCornerShape(12.dp)

private enum class DefaultSettingsTarget { SORT, FILTER }

private data class SortOptionStates(
    val source: SortTextView.State = SortTextView.State.NONE,
    val number: SortTextView.State = SortTextView.State.NONE,
    val date: SortTextView.State = SortTextView.State.NONE,
    val alphabet: SortTextView.State = SortTextView.State.NONE,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChaptersSortSheetContent(
    presenter: MangaDetailsPresenter,
    pillAlpha: Float,
    modifier: Modifier = Modifier,
) {
    val manga = presenter.manga
    val preferences = presenter.preferences

    fun computeSortStates(): SortOptionStates {
        val activeState =
            if (presenter.sortDescending()) {
                SortTextView.State.DESCENDING
            } else {
                SortTextView.State.ASCENDING
            }
        return when (presenter.sortingOrder()) {
            Manga.CHAPTER_SORTING_NUMBER -> SortOptionStates(number = activeState)
            Manga.CHAPTER_SORTING_UPLOAD_DATE -> SortOptionStates(date = activeState)
            Manga.CHAPTER_SORTING_ALPHABET -> SortOptionStates(alphabet = activeState)
            else -> SortOptionStates(source = activeState)
        }
    }

    fun readFilterState(): TriStateCheckBox.State =
        when (manga.readFilter(preferences)) {
            Manga.CHAPTER_SHOW_UNREAD -> TriStateCheckBox.State.CHECKED
            Manga.CHAPTER_SHOW_READ -> TriStateCheckBox.State.IGNORE
            else -> TriStateCheckBox.State.UNCHECKED
        }

    fun downloadFilterState(): TriStateCheckBox.State =
        when (manga.downloadedFilter(preferences)) {
            Manga.CHAPTER_SHOW_DOWNLOADED -> TriStateCheckBox.State.CHECKED
            Manga.CHAPTER_SHOW_NOT_DOWNLOADED -> TriStateCheckBox.State.IGNORE
            else -> TriStateCheckBox.State.UNCHECKED
        }

    fun bookmarkFilterState(): TriStateCheckBox.State =
        when (manga.bookmarkedFilter(preferences)) {
            Manga.CHAPTER_SHOW_BOOKMARKED -> TriStateCheckBox.State.CHECKED
            Manga.CHAPTER_SHOW_NOT_BOOKMARKED -> TriStateCheckBox.State.IGNORE
            else -> TriStateCheckBox.State.UNCHECKED
        }

    fun accessFilterState(): TriStateCheckBox.State =
        when (manga.accessFilter(preferences)) {
            Manga.CHAPTER_SHOW_LOCKED -> TriStateCheckBox.State.CHECKED
            Manga.CHAPTER_SHOW_ACCESSIBLE -> TriStateCheckBox.State.IGNORE
            else -> TriStateCheckBox.State.UNCHECKED
        }

    val initialSortStates = remember { computeSortStates() }
    var bySourceState by remember { mutableStateOf(initialSortStates.source) }
    var byNumberState by remember { mutableStateOf(initialSortStates.number) }
    var byDateState by remember { mutableStateOf(initialSortStates.date) }
    var byAlphabetState by remember { mutableStateOf(initialSortStates.alphabet) }
    var showSortDefaultButtons by remember { mutableStateOf(!presenter.mangaSortMatchesDefault()) }

    fun applySortStateFromPresenter() {
        val states = computeSortStates()
        bySourceState = states.source
        byNumberState = states.number
        byDateState = states.date
        byAlphabetState = states.alphabet
    }

    var showUnreadState by remember { mutableStateOf(readFilterState()) }
    var showDownloadState by remember { mutableStateOf(downloadFilterState()) }
    var showBookmarkState by remember { mutableStateOf(bookmarkFilterState()) }
    var showAccessState by remember { mutableStateOf(accessFilterState()) }
    var showAllState by remember {
        mutableStateOf(
            if (
                showUnreadState == TriStateCheckBox.State.UNCHECKED &&
                showDownloadState == TriStateCheckBox.State.UNCHECKED &&
                showBookmarkState == TriStateCheckBox.State.UNCHECKED &&
                showAccessState == TriStateCheckBox.State.UNCHECKED
            ) {
                TriStateCheckBox.State.CHECKED
            } else {
                TriStateCheckBox.State.UNCHECKED
            },
        )
    }
    var showFilterDefaultButtons by remember { mutableStateOf(!presenter.mangaFilterMatchesDefault()) }
    var hideTitles by remember { mutableStateOf(manga.hideChapterTitle(preferences)) }
    var showThumbnails by remember { mutableStateOf(manga.showChapterThumbnails(preferences)) }
    val canShowThumbnails = presenter.hasChapterThumbnails() || manga.usesLocalChapterThumbnails
    val availableLanguages = presenter.availableChapterLanguages
    var selectedLanguages by remember { mutableStateOf(presenter.selectedChapterLanguages) }

    fun refreshFilterDefaultButtons() {
        showFilterDefaultButtons = !presenter.mangaFilterMatchesDefault()
    }

    fun syncFilterStatesFromPresenter() {
        showUnreadState = readFilterState()
        showDownloadState = downloadFilterState()
        showBookmarkState = bookmarkFilterState()
        showAccessState = accessFilterState()
        showAllState =
            if (
                showUnreadState == TriStateCheckBox.State.UNCHECKED &&
                showDownloadState == TriStateCheckBox.State.UNCHECKED &&
                showBookmarkState == TriStateCheckBox.State.UNCHECKED &&
                showAccessState == TriStateCheckBox.State.UNCHECKED
            ) {
                TriStateCheckBox.State.CHECKED
            } else {
                TriStateCheckBox.State.UNCHECKED
            }
        hideTitles = manga.hideChapterTitle(preferences)
        showThumbnails = manga.showChapterThumbnails(preferences)
        selectedLanguages = presenter.selectedChapterLanguages
    }

    fun onShowAllClicked() {
        showUnreadState = TriStateCheckBox.State.UNCHECKED
        showDownloadState = TriStateCheckBox.State.UNCHECKED
        showBookmarkState = TriStateCheckBox.State.UNCHECKED
        showAccessState = TriStateCheckBox.State.UNCHECKED
        showAllState = TriStateCheckBox.State.CHECKED
        presenter.setFilters(showUnreadState, showDownloadState, showBookmarkState, showAccessState)
        refreshFilterDefaultButtons()
    }

    fun onChildTriStateClicked(
        clicked: TriStateCheckBox.State,
        applyNext: (TriStateCheckBox.State) -> Unit,
    ) {
        val next =
            when (clicked) {
                TriStateCheckBox.State.CHECKED -> TriStateCheckBox.State.IGNORE
                TriStateCheckBox.State.UNCHECKED -> TriStateCheckBox.State.CHECKED
                TriStateCheckBox.State.IGNORE -> TriStateCheckBox.State.UNCHECKED
            }
        applyNext(next)
        showAllState =
            if (
                showUnreadState == TriStateCheckBox.State.UNCHECKED &&
                showDownloadState == TriStateCheckBox.State.UNCHECKED &&
                showBookmarkState == TriStateCheckBox.State.UNCHECKED &&
                showAccessState == TriStateCheckBox.State.UNCHECKED
            ) {
                TriStateCheckBox.State.CHECKED
            } else {
                TriStateCheckBox.State.UNCHECKED
            }
        presenter.setFilters(showUnreadState, showDownloadState, showBookmarkState, showAccessState)
        refreshFilterDefaultButtons()
    }

    fun sortClicked(
        order: Int,
        current: SortTextView.State,
        applyState: (SortTextView.State) -> Unit,
    ) {
        val next =
            when (current) {
                SortTextView.State.DESCENDING -> SortTextView.State.ASCENDING
                else -> SortTextView.State.DESCENDING
            }
        bySourceState = SortTextView.State.NONE
        byNumberState = SortTextView.State.NONE
        byDateState = SortTextView.State.NONE
        byAlphabetState = SortTextView.State.NONE
        applyState(next)
        presenter.setSortOrder(order, next == SortTextView.State.DESCENDING)
        showSortDefaultButtons = !presenter.mangaSortMatchesDefault()
    }

    var excludedScanlators by remember(manga.filtered_scanlators) {
        mutableStateOf(ChapterUtil.getExcludedScanlators(manga.filtered_scanlators))
    }
    var showScanlatorDialog by remember { mutableStateOf(false) }
    var pendingDefaultTarget by remember { mutableStateOf<DefaultSettingsTarget?>(null) }
    val availableScanlators = presenter.allChapterScanlators
    val canFilterScanlators = availableScanlators.isNotEmpty() || excludedScanlators.isNotEmpty()
    val filteredScanlatorCount = excludedScanlators.size
    val hasChangesFromDefault = showSortDefaultButtons || showFilterDefaultButtons || selectedLanguages.isNotEmpty()
    val maxHeight = (LocalConfiguration.current.screenHeightDp - 100).dp
    val handleAlpha =
        if (pillAlpha.isNaN()) {
            0.35f
        } else {
            (0.20f + pillAlpha * 0.6f).coerceIn(0.20f, 0.35f)
        }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .background(
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = handleAlpha),
                            shape = RoundedCornerShape(2.dp),
                        ),
            )
        }

        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.sort_and_filter),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (hasChangesFromDefault) {
                FilledTonalButton(
                    onClick = {
                        if (showSortDefaultButtons) {
                            presenter.resetSortingToDefault()
                            applySortStateFromPresenter()
                            showSortDefaultButtons = false
                        }
                        if (showFilterDefaultButtons) {
                            presenter.resetFilterToDefault()
                            syncFilterStatesFromPresenter()
                            showFilterDefaultButtons = false
                        } else if (selectedLanguages.isNotEmpty()) {
                            presenter.clearChapterLanguageFilter()
                            selectedLanguages = emptySet()
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 34.dp),
                ) {
                    Text(
                        text = stringResource(R.string.reset),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }

        SectionHeaderRow(
            titleRes = R.string.sort,
            showSetDefault = showSortDefaultButtons,
            onSetDefaultClick = { pendingDefaultTarget = DefaultSettingsTarget.SORT },
            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
        )

        Surface(
            shape = SectionCardShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
        ) {
            Column(
                modifier = Modifier.padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SortOptionRow(
                    labelRes = R.string.by_source_order,
                    state = bySourceState,
                    onClick = {
                        sortClicked(Manga.CHAPTER_SORTING_SOURCE, bySourceState) { bySourceState = it }
                    },
                )
                SortOptionRow(
                    labelRes = R.string.by_chapter_number,
                    state = byNumberState,
                    onClick = {
                        sortClicked(Manga.CHAPTER_SORTING_NUMBER, byNumberState) { byNumberState = it }
                    },
                )
                SortOptionRow(
                    labelRes = R.string.by_update_date,
                    state = byDateState,
                    onClick = {
                        sortClicked(Manga.CHAPTER_SORTING_UPLOAD_DATE, byDateState) { byDateState = it }
                    },
                )
                SortOptionRow(
                    labelRes = R.string.alphabetically,
                    state = byAlphabetState,
                    onClick = {
                        sortClicked(Manga.CHAPTER_SORTING_ALPHABET, byAlphabetState) { byAlphabetState = it }
                    },
                )
            }
        }

        SectionHeaderRow(
            titleRes = R.string.filter,
            showSetDefault = showFilterDefaultButtons,
            onSetDefaultClick = { pendingDefaultTarget = DefaultSettingsTarget.FILTER },
            modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
        )

        FlowRow(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TriStateFilterChip(
                label = stringResource(R.string.show_all),
                state = showAllState,
                onClick = ::onShowAllClicked,
            )
            TriStateFilterChip(
                label = stringResource(R.string.unread),
                state = showUnreadState,
                onClick = { onChildTriStateClicked(showUnreadState) { showUnreadState = it } },
            )
            TriStateFilterChip(
                label = stringResource(R.string.downloaded),
                state = showDownloadState,
                onClick = { onChildTriStateClicked(showDownloadState) { showDownloadState = it } },
            )
            TriStateFilterChip(
                label = stringResource(R.string.bookmarked),
                state = showBookmarkState,
                onClick = { onChildTriStateClicked(showBookmarkState) { showBookmarkState = it } },
            )
            TriStateFilterChip(
                label = stringResource(R.string.chapter_filter_locked),
                state = showAccessState,
                onClick = { onChildTriStateClicked(showAccessState) { showAccessState = it } },
            )
        }

        if (availableLanguages.size >= 2) {
            Text(
                text = stringResource(R.string.chapter_language_filter),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
            )

            FlowRow(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val normalizedSelected =
                    selectedLanguages.mapTo(mutableSetOf()) { it.replace('_', '-').lowercase(Locale.ROOT) }
                ChapterLanguageFilterChip(
                    label = stringResource(R.string.show_all),
                    selected = selectedLanguages.isEmpty(),
                    onClick = {
                        presenter.clearChapterLanguageFilter()
                        selectedLanguages = presenter.selectedChapterLanguages
                    },
                )
                availableLanguages.forEach { lang ->
                    val isSelected = lang.replace('_', '-').lowercase(Locale.ROOT) in normalizedSelected
                    ChapterLanguageFilterChip(
                        label = formatLanguageDisplayName(lang),
                        selected = isSelected,
                        onClick = {
                            presenter.toggleChapterLanguage(lang)
                            selectedLanguages = presenter.selectedChapterLanguages
                        },
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.display_options),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
        )

        Surface(
            shape = SectionCardShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.Switch) {
                                hideTitles = !hideTitles
                                presenter.hideTitle(hideTitles)
                                refreshFilterDefaultButtons()
                            }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.hide_chapter_titles),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = hideTitles,
                        onCheckedChange = null,
                    )
                }

                if (canShowThumbnails) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable(role = Role.Switch) {
                                    showThumbnails = !showThumbnails
                                    presenter.setShowChapterThumbnails(showThumbnails)
                                    refreshFilterDefaultButtons()
                                }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.show_chapter_thumbnails),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = showThumbnails,
                            onCheckedChange = null,
                        )
                    }
                }

                if (canFilterScanlators) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable(role = Role.Button, onClick = { showScanlatorDialog = true })
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Groups,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.filter_groups),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (filteredScanlatorCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.padding(end = 6.dp),
                            ) {
                                Text(
                                    text = filteredScanlatorCount.toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }

    if (showScanlatorDialog) {
        ScanlatorFilterDialog(
            availableScanlators = availableScanlators,
            excludedScanlators = excludedScanlators,
            onDismissRequest = { showScanlatorDialog = false },
            onConfirm = { selected ->
                excludedScanlators = selected
                presenter.setScanlatorFilter(selected)
                refreshFilterDefaultButtons()
            },
        )
    }

    pendingDefaultTarget?.let { target ->
        SetDefaultChapterSettingsDialog(
            onDismissRequest = { pendingDefaultTarget = null },
            onConfirm = { applyToAll ->
                when (target) {
                    DefaultSettingsTarget.SORT -> {
                        presenter.setGlobalChapterSort(
                            manga.sorting,
                            manga.sortDescending,
                            applyToAll = applyToAll,
                        )
                        showSortDefaultButtons = false
                    }
                    DefaultSettingsTarget.FILTER -> {
                        presenter.setGlobalChapterFilters(
                            showUnreadState,
                            showDownloadState,
                            showBookmarkState,
                            showAccessState,
                            applyToAll = applyToAll,
                        )
                        showFilterDefaultButtons = false
                    }
                }
                pendingDefaultTarget = null
            },
        )
    }
}

@Composable
private fun SetDefaultChapterSettingsDialog(
    onDismissRequest: () -> Unit,
    onConfirm: (applyToAll: Boolean) -> Unit,
) {
    var applyToAll by remember { mutableStateOf(false) }
    HostWindowBlurEffect()
    val blurEnabled = rememberBlurBarsEnabled()
    AlertDialog(
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(28.dp),
        containerColor =
            if (blurEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        title = {
            Text(
                text = stringResource(R.string.set_as_default),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Checkbox) { applyToAll = !applyToAll }
                        .padding(vertical = 4.dp),
            ) {
                Checkbox(
                    checked = applyToAll,
                    onCheckedChange = null,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.also_set_for_all_library_entries),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(R.string.cancel))
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(applyToAll) }) {
                Text(text = stringResource(R.string.set_as_default))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScanlatorFilterDialog(
    availableScanlators: Set<String>,
    excludedScanlators: Set<String>,
    onDismissRequest: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    val sortedScanlators =
        remember(availableScanlators, excludedScanlators) {
            (availableScanlators + excludedScanlators).sortedWith(
                compareBy<String> { it.isEmpty() }.thenComparing(String.CASE_INSENSITIVE_ORDER),
            )
        }
    val mutableExcluded = remember(excludedScanlators) { excludedScanlators.toMutableStateList() }
    HostWindowBlurEffect()
    val blurEnabled = rememberBlurBarsEnabled()
    AlertDialog(
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(28.dp),
        containerColor =
            if (blurEnabled) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        title = {
            Text(
                text = stringResource(R.string.filter_groups),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Box(modifier = Modifier.heightIn(max = 420.dp)) {
                val listState = rememberLazyListState()
                LazyColumn(state = listState) {
                    items(sortedScanlators, key = { it }) { scanlator ->
                        val isExcluded = scanlator in mutableExcluded
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (isExcluded) {
                                            mutableExcluded.remove(scanlator)
                                        } else {
                                            mutableExcluded.add(scanlator)
                                        }
                                    }.padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector =
                                    if (isExcluded) {
                                        Icons.Rounded.DisabledByDefault
                                    } else {
                                        Icons.Rounded.CheckBoxOutlineBlank
                                    },
                                tint =
                                    if (isExcluded) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        LocalContentColor.current
                                    },
                                contentDescription = null,
                            )
                            if (scanlator.isEmpty()) {
                                Column(modifier = Modifier.padding(start = 16.dp)) {
                                    Text(
                                        text = stringResource(R.string.unknown),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontStyle = FontStyle.Italic,
                                    )
                                    Text(
                                        text = stringResource(R.string.scanlator_unknown_summary),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                Text(
                                    text = scanlator,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.padding(start = 16.dp),
                                )
                            }
                        }
                    }
                }
                if (listState.canScrollBackward) {
                    HorizontalDivider(modifier = Modifier.align(Alignment.TopCenter))
                }
                if (listState.canScrollForward) {
                    HorizontalDivider(modifier = Modifier.align(Alignment.BottomCenter))
                }
            }
        },
        confirmButton = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.Center,
            ) {
                if (mutableExcluded.isEmpty()) {
                    TextButton(onClick = { mutableExcluded.addAll(sortedScanlators) }) {
                        Text(text = stringResource(R.string.select_all))
                    }
                } else {
                    TextButton(onClick = { mutableExcluded.clear() }) {
                        Text(text = stringResource(R.string.reset))
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onDismissRequest) {
                    Text(text = stringResource(R.string.cancel))
                }
                TextButton(
                    onClick = {
                        onConfirm(mutableExcluded.toSet())
                        onDismissRequest()
                    },
                ) {
                    Text(text = stringResource(R.string.filter))
                }
            }
        },
    )
}

@Composable
private fun SectionHeaderRow(
    @StringRes titleRes: Int,
    showSetDefault: Boolean,
    onSetDefaultClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 32.dp)
                .padding(start = 20.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (showSetDefault) {
            TextButton(
                onClick = onSetDefaultClick,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 32.dp),
            ) {
                Text(
                    text = stringResource(R.string.set_as_default),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

@Composable
private fun SortOptionRow(
    @StringRes labelRes: Int,
    state: SortTextView.State,
    onClick: () -> Unit,
) {
    val selected = state != SortTextView.State.NONE
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(SortOptionShape)
                .background(
                    if (selected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        Color.Transparent
                    },
                ).clickable(role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes),
            style =
                MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
            color =
                if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            modifier = Modifier.weight(1f),
        )
        when (state) {
            SortTextView.State.ASCENDING -> {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            SortTextView.State.DESCENDING -> {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            SortTextView.State.NONE -> Unit
        }
    }
}

@Composable
private fun TriStateFilterChip(
    label: String,
    state: TriStateCheckBox.State,
    onClick: () -> Unit,
) {
    val isInclude = state == TriStateCheckBox.State.CHECKED
    val isExclude = state == TriStateCheckBox.State.IGNORE
    val selected = isInclude || isExclude

    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = ChipShape,
        label = {
            Text(
                text = label,
                style =
                    MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
            )
        },
        leadingIcon =
            when {
                isInclude -> {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                isExclude -> {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                else -> null
            },
        colors =
            FilterChipDefaults.filterChipColors(
                selectedContainerColor =
                    if (isExclude) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                selectedLabelColor =
                    if (isExclude) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                selectedLeadingIconColor =
                    if (isExclude) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        border =
            when {
                isExclude -> BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                isInclude -> null
                else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            },
    )
}

@Composable
private fun ChapterLanguageFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = ChipShape,
        label = {
            Text(
                text = label,
                style =
                    MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
            )
        },
        leadingIcon =
            if (selected) {
                {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                null
            },
        colors =
            FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    )
}
