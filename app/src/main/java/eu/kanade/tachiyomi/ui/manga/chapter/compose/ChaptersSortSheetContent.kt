package eu.kanade.tachiyomi.ui.manga.chapter.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.ui.base.controller.compose.TriStateDialogField
import eu.kanade.tachiyomi.ui.manga.MangaDetailsPresenter
import eu.kanade.tachiyomi.widget.SortTextView
import eu.kanade.tachiyomi.widget.TriStateCheckBox

@Composable
fun ChaptersSortSheetContent(
    presenter: MangaDetailsPresenter,
    pillAlpha: Float,
    onFilterGroupsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val manga = presenter.manga
    val preferences = presenter.preferences

    fun computeSortStates(): Triple<SortTextView.State, SortTextView.State, SortTextView.State> {
        val activeState =
            if (presenter.sortDescending()) {
                SortTextView.State.DESCENDING
            } else {
                SortTextView.State.ASCENDING
            }
        return when (presenter.sortingOrder()) {
            Manga.CHAPTER_SORTING_NUMBER ->
                Triple(SortTextView.State.NONE, activeState, SortTextView.State.NONE)
            Manga.CHAPTER_SORTING_UPLOAD_DATE ->
                Triple(SortTextView.State.NONE, SortTextView.State.NONE, activeState)
            else ->
                Triple(activeState, SortTextView.State.NONE, SortTextView.State.NONE)
        }
    }

    val initialSortStates = remember { computeSortStates() }
    var bySourceState by remember { mutableStateOf(initialSortStates.first) }
    var byNumberState by remember { mutableStateOf(initialSortStates.second) }
    var byDateState by remember { mutableStateOf(initialSortStates.third) }
    var showSortDefaultButtons by remember { mutableStateOf(!presenter.mangaSortMatchesDefault()) }

    fun applySortStateFromPresenter() {
        val states = computeSortStates()
        bySourceState = states.first
        byNumberState = states.second
        byDateState = states.third
    }

    var showUnreadState by remember {
        mutableStateOf(
            when (manga.readFilter(preferences)) {
                Manga.CHAPTER_SHOW_UNREAD -> TriStateCheckBox.State.CHECKED
                Manga.CHAPTER_SHOW_READ -> TriStateCheckBox.State.IGNORE
                else -> TriStateCheckBox.State.UNCHECKED
            },
        )
    }
    var showDownloadState by remember {
        mutableStateOf(
            when (manga.downloadedFilter(preferences)) {
                Manga.CHAPTER_SHOW_DOWNLOADED -> TriStateCheckBox.State.CHECKED
                Manga.CHAPTER_SHOW_NOT_DOWNLOADED -> TriStateCheckBox.State.IGNORE
                else -> TriStateCheckBox.State.UNCHECKED
            },
        )
    }
    var showBookmarkState by remember {
        mutableStateOf(
            when (manga.bookmarkedFilter(preferences)) {
                Manga.CHAPTER_SHOW_BOOKMARKED -> TriStateCheckBox.State.CHECKED
                Manga.CHAPTER_SHOW_NOT_BOOKMARKED -> TriStateCheckBox.State.IGNORE
                else -> TriStateCheckBox.State.UNCHECKED
            },
        )
    }
    var showAllState by remember {
        mutableStateOf(
            if (
                showUnreadState == TriStateCheckBox.State.UNCHECKED &&
                showDownloadState == TriStateCheckBox.State.UNCHECKED &&
                showBookmarkState == TriStateCheckBox.State.UNCHECKED
            ) {
                TriStateCheckBox.State.CHECKED
            } else {
                TriStateCheckBox.State.UNCHECKED
            },
        )
    }
    var showFilterDefaultButtons by remember { mutableStateOf(!presenter.mangaFilterMatchesDefault()) }
    var hideTitles by remember { mutableStateOf(manga.hideChapterTitle(preferences)) }

    fun refreshFilterDefaultButtons() {
        showFilterDefaultButtons = !presenter.mangaFilterMatchesDefault()
    }

    fun onShowAllClicked() {
        val clicked = showAllState
        val next =
            when (clicked) {
                TriStateCheckBox.State.CHECKED -> TriStateCheckBox.State.IGNORE
                TriStateCheckBox.State.UNCHECKED -> TriStateCheckBox.State.CHECKED
                TriStateCheckBox.State.IGNORE -> TriStateCheckBox.State.UNCHECKED
            }
        showAllState = next
        if (next != TriStateCheckBox.State.UNCHECKED) {
            if (next == TriStateCheckBox.State.CHECKED) {
                showUnreadState = TriStateCheckBox.State.UNCHECKED
                showDownloadState = TriStateCheckBox.State.UNCHECKED
                showBookmarkState = TriStateCheckBox.State.UNCHECKED
            } else {
                showAllState = TriStateCheckBox.State.CHECKED
            }
        } else if (
            showUnreadState == TriStateCheckBox.State.UNCHECKED &&
            showDownloadState == TriStateCheckBox.State.UNCHECKED &&
            showBookmarkState == TriStateCheckBox.State.UNCHECKED
        ) {
            showAllState = TriStateCheckBox.State.CHECKED
        }
        presenter.setFilters(showUnreadState, showDownloadState, showBookmarkState)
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
        if (next != TriStateCheckBox.State.UNCHECKED) {
            showAllState = TriStateCheckBox.State.UNCHECKED
        } else if (
            showUnreadState == TriStateCheckBox.State.UNCHECKED &&
            showDownloadState == TriStateCheckBox.State.UNCHECKED &&
            showBookmarkState == TriStateCheckBox.State.UNCHECKED
        ) {
            showAllState = TriStateCheckBox.State.CHECKED
        }
        presenter.setFilters(showUnreadState, showDownloadState, showBookmarkState)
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
        applyState(next)
        presenter.setSortOrder(order, next == SortTextView.State.DESCENDING)
        showSortDefaultButtons = !presenter.mangaSortMatchesDefault()
    }

    val maxHeight = (LocalConfiguration.current.screenHeightDp - 100).dp

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(top = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.sort),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 16.dp, end = 12.dp),
                )
                if (showSortDefaultButtons) {
                    TextButton(
                        onClick = {
                            presenter.setGlobalChapterSort(manga.sorting, manga.sortDescending)
                            showSortDefaultButtons = false
                        },
                        modifier = Modifier.padding(start = 6.dp),
                    ) {
                        Text(stringResource(R.string.set_as_default))
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            presenter.resetSortingToDefault()
                            applySortStateFromPresenter()
                            showSortDefaultButtons = false
                        },
                        modifier = Modifier.padding(end = 6.dp),
                    ) {
                        Text(stringResource(R.string.reset))
                    }
                }
            }

            SortRow(
                labelRes = R.string.by_source_order,
                state = bySourceState,
                onClick = {
                    sortClicked(Manga.CHAPTER_SORTING_SOURCE, bySourceState) { bySourceState = it }
                },
            )
            SortRow(
                labelRes = R.string.by_chapter_number,
                state = byNumberState,
                onClick = {
                    sortClicked(Manga.CHAPTER_SORTING_NUMBER, byNumberState) { byNumberState = it }
                },
            )
            SortRow(
                labelRes = R.string.by_update_date,
                state = byDateState,
                onClick = {
                    sortClicked(Manga.CHAPTER_SORTING_UPLOAD_DATE, byDateState) { byDateState = it }
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.filter),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 16.dp, end = 12.dp),
                )
                if (showFilterDefaultButtons) {
                    TextButton(
                        onClick = {
                            presenter.setGlobalChapterFilters(
                                showUnreadState,
                                showDownloadState,
                                showBookmarkState,
                            )
                            showFilterDefaultButtons = false
                        },
                        modifier = Modifier.padding(start = 6.dp),
                    ) {
                        Text(stringResource(R.string.set_as_default))
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            presenter.resetFilterToDefault()
                            showUnreadState =
                                when (manga.readFilter(preferences)) {
                                    Manga.CHAPTER_SHOW_UNREAD -> TriStateCheckBox.State.CHECKED
                                    Manga.CHAPTER_SHOW_READ -> TriStateCheckBox.State.IGNORE
                                    else -> TriStateCheckBox.State.UNCHECKED
                                }
                            showDownloadState =
                                when (manga.downloadedFilter(preferences)) {
                                    Manga.CHAPTER_SHOW_DOWNLOADED -> TriStateCheckBox.State.CHECKED
                                    Manga.CHAPTER_SHOW_NOT_DOWNLOADED -> TriStateCheckBox.State.IGNORE
                                    else -> TriStateCheckBox.State.UNCHECKED
                                }
                            showBookmarkState =
                                when (manga.bookmarkedFilter(preferences)) {
                                    Manga.CHAPTER_SHOW_BOOKMARKED -> TriStateCheckBox.State.CHECKED
                                    Manga.CHAPTER_SHOW_NOT_BOOKMARKED -> TriStateCheckBox.State.IGNORE
                                    else -> TriStateCheckBox.State.UNCHECKED
                                }
                            showAllState =
                                if (
                                    showUnreadState == TriStateCheckBox.State.UNCHECKED &&
                                    showDownloadState == TriStateCheckBox.State.UNCHECKED &&
                                    showBookmarkState == TriStateCheckBox.State.UNCHECKED
                                ) {
                                    TriStateCheckBox.State.CHECKED
                                } else {
                                    TriStateCheckBox.State.UNCHECKED
                                }
                            hideTitles = manga.hideChapterTitle(preferences)
                            showFilterDefaultButtons = false
                        },
                        modifier = Modifier.padding(end = 6.dp),
                    ) {
                        Text(stringResource(R.string.reset))
                    }
                }
            }

            TriStateRow(R.string.show_all, showAllState) { onShowAllClicked() }
            TriStateRow(R.string.show_unread_chapters, showUnreadState) {
                onChildTriStateClicked(showUnreadState) { showUnreadState = it }
            }
            TriStateRow(R.string.show_downloaded_chapters, showDownloadState) {
                onChildTriStateClicked(showDownloadState) { showDownloadState = it }
            }
            TriStateRow(R.string.show_bookmarked_chapters, showBookmarkState) {
                onChildTriStateClicked(showBookmarkState) { showBookmarkState = it }
            }

            if (presenter.allChapterScanlators.size > 1) {
                TextButton(
                    onClick = onFilterGroupsClick,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                ) {
                    Text(stringResource(R.string.filter_groups))
                }
            }

            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            hideTitles = !hideTitles
                            presenter.hideTitle(hideTitles)
                            refreshFilterDefaultButtons()
                        }.padding(start = 4.dp, end = 12.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = hideTitles, onCheckedChange = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.hide_chapter_titles),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }

        Box(
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 5.dp)
                    .size(width = 50.dp, height = 4.dp)
                    .alpha(pillAlpha)
                    .background(
                        color = MaterialTheme.colorScheme.onBackground,
                        shape =
                            androidx.compose.foundation.shape
                                .RoundedCornerShape(20.dp),
                    ),
        )
    }
}

@Composable
private fun SortRow(
    @StringRes labelRes: Int,
    state: SortTextView.State,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        val iconRes =
            when (state) {
                SortTextView.State.ASCENDING -> R.drawable.ic_arrow_upward_24dp
                SortTextView.State.DESCENDING -> R.drawable.ic_arrow_downward_24dp
                SortTextView.State.NONE -> R.drawable.ic_blank_24dp
            }
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            colorFilter =
                ColorFilter.tint(
                    if (state == SortTextView.State.NONE) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                ),
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun TriStateRow(
    @StringRes labelRes: Int,
    state: TriStateCheckBox.State,
    onClick: () -> Unit,
) {
    Box(modifier = Modifier.padding(horizontal = 12.dp)) {
        TriStateDialogField(
            label = stringResource(labelRes),
            state = state,
            onStateChange = { onClick() },
        )
    }
}
