package app.akaread.ui.main

import app.akaread.presentation.browse.BrowseSourceUi
import app.akaread.presentation.browse.SourceLanguageSectionUi
import app.akaread.presentation.browse.SourceListState
import app.akaread.presentation.library.CategoryUi
import app.akaread.presentation.library.LibrarySelectionState
import app.akaread.presentation.library.LibraryUiState
import app.akaread.presentation.library.MangaItemUi
import app.akaread.presentation.recents.RecentChapterUiState
import app.akaread.presentation.recents.RecentsSectionUiState
import app.akaread.presentation.recents.RecentsUiState
import app.akaread.presentation.recents.RecentsViewTab
import app.akaread.presentation.recents.UpcomingDateGroupUiState
import app.akaread.ui.library.sanitizeLibraryUiStateForCache
import app.akaread.ui.recents.sanitizeRecentsUiStateForCache
import app.akaread.ui.source.sanitizeSourceListStateForCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TabUiStateCacheTest {
    @Test
    fun sanitizeLibraryUiStateStripsTransientStateWhilePreservingContent() {
        val item = MangaItemUi(id = 42L, title = "Berserk")
        val state =
            LibraryUiState(
                categories =
                    listOf(
                        CategoryUi(id = 1, name = "Reading", total = 1, isRefreshing = true, isSelected = true),
                    ),
                itemsByCategory = listOf(listOf(item)),
                selectedCategoryIndex = 0,
                selectionMode = LibrarySelectionState(isActive = true, selectedIds = setOf(42L)),
                hopperVisible = false,
                isLoading = true,
                isRefreshing = true,
                errorMessage = "network error",
                globalSearchQuery = "berserk",
                scrollToTopToken = 7,
            )

        val sanitized = sanitizeLibraryUiStateForCache(state)

        assertEquals(listOf(listOf(item)), sanitized.itemsByCategory)
        assertEquals("Reading", sanitized.categories.single().name)
        assertFalse(sanitized.categories.single().isRefreshing)
        assertFalse(sanitized.categories.single().isSelected)
        assertFalse(sanitized.selectionMode.isActive)
        assertTrue(sanitized.selectionMode.selectedIds.isEmpty())
        assertTrue(sanitized.hopperVisible)
        assertFalse(sanitized.isLoading)
        assertFalse(sanitized.isRefreshing)
        assertNull(sanitized.errorMessage)
        assertNull(sanitized.globalSearchQuery)
        assertEquals(0, sanitized.scrollToTopToken)
    }

    @Test
    fun sanitizeRecentsUiStateStripsSelectionSheetsAndLoadingFlags() {
        val nestedSelected = RecentChapterUiState(id = 2L, coverModel = null, titleText = "Ch. 2", mangaId = 10L, selected = true)
        val row =
            RecentChapterUiState(
                id = 1L,
                coverModel = null,
                titleText = "Ch. 1",
                mangaId = 10L,
                selected = true,
                extraChapters = listOf(nestedSelected),
            )
        val state =
            RecentsUiState(
                viewType = RecentsViewTab.Updates,
                sections = listOf(RecentsSectionUiState(id = "today", headerText = "Today", items = listOf(row))),
                items = listOf(row),
                isLoading = true,
                isRefreshing = true,
                emptyMessage = "No results",
                errorMessage = "boom",
                downloadsSheetVisible = true,
                upcomingSheetVisible = true,
                upcomingGroups = listOf(UpcomingDateGroupUiState(dateKey = "2026-12-21", headerText = "Tomorrow", items = emptyList())),
                updatesFilterSheetVisible = true,
                selectionMode = true,
            )

        val sanitized = sanitizeRecentsUiStateForCache(state)

        assertEquals(RecentsViewTab.Updates, sanitized.viewType)
        assertFalse(sanitized.isLoading)
        assertFalse(sanitized.isRefreshing)
        assertNull(sanitized.emptyMessage)
        assertNull(sanitized.errorMessage)
        assertFalse(sanitized.downloadsSheetVisible)
        assertFalse(sanitized.upcomingSheetVisible)
        assertTrue(sanitized.upcomingGroups.isEmpty())
        assertFalse(sanitized.updatesFilterSheetVisible)
        assertFalse(sanitized.selectionMode)
        assertFalse(sanitized.items.single().selected)
        assertFalse(sanitized.items.single().extraChapters.single().selected)
        assertFalse(sanitized.sections.single().items.single().selected)
        assertFalse(sanitized.sections.single().items.single().extraChapters.single().selected)
    }

    @Test
    fun sanitizeSourceListStateStripsLoadingQueryAndEmptyText() {
        val source = BrowseSourceUi(id = 7L, name = "MangaDex", langCode = "en", isPinned = true)
        val state =
            SourceListState(
                lastUsed = source,
                pinned = listOf(source),
                sections = listOf(SourceLanguageSectionUi(langCode = "en", title = "English", sources = listOf(source))),
                isLoading = true,
                query = "dex",
                emptyText = "None",
            )

        val sanitized = sanitizeSourceListStateForCache(state)

        assertEquals(source, sanitized.lastUsed)
        assertEquals(listOf(source), sanitized.pinned)
        assertEquals(1, sanitized.sections.size)
        assertFalse(sanitized.isLoading)
        assertEquals("", sanitized.query)
        assertNull(sanitized.emptyText)
    }
}
