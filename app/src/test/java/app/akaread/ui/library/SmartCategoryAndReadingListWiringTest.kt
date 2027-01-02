package app.akaread.ui.library

import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Track
import app.akaread.data.preference.InMemoryPreferenceStore
import app.akaread.data.readinglist.ReadingListManager
import app.akaread.data.track.TrackManager
import app.akaread.ui.library.smart.CategoryDisplayEntry
import app.akaread.ui.library.smart.CategorySubFolderManager
import app.akaread.ui.library.smart.SeriesSubFolder
import app.akaread.ui.library.smart.SmartCategory
import app.akaread.ui.library.smart.SmartCategoryManager
import app.akaread.ui.setting.importAndRelinkCblReadingList
import eu.kanade.tachiyomi.source.model.SManga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class SmartCategoryAndReadingListWiringTest {
    private val nowMs: Long =
        LocalDate
            .of(2026, 12, 24)
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    @Test
    fun smartCategoryEvaluationCollectsEnabledMatchesDeduplicatesSeriesAndSkipsDisabledOrEmpty() {
        val store = InMemoryPreferenceStore()
        val manager = SmartCategoryManager(store)
        manager.setEnabled("preset_binge_ready", false)
        manager.upsert(
            SmartCategory(
                id = "custom_action_unread",
                name = "Action Unread",
                query = "tag:Action unread>0 -status:completed",
                enabled = true,
            ),
        )

        val duplicateInTwoCategoriesA =
            libraryManga(id = 1L, title = "Dandadan", status = SManga.ONGOING, unread = 15, score = 9.0f, category = 1).apply {
                genre = "Action, Sci-Fi"
                next_update = nowMs + TimeUnit.DAYS.toMillis(2)
            }
        val duplicateInTwoCategoriesB =
            libraryManga(id = 1L, title = "Dandadan", status = SManga.ONGOING, unread = 15, score = 9.0f, category = 2).apply {
                genre = "Action, Sci-Fi"
                next_update = nowMs + TimeUnit.DAYS.toMillis(2)
            }
        val completedBacklog =
            libraryManga(id = 2L, title = "Fullmetal Alchemist", status = SManga.COMPLETED, unread = 4, score = 9.5f, category = 1).apply {
                genre = "Action, Adventure"
                next_update = nowMs + TimeUnit.DAYS.toMillis(30)
            }
        val caughtUpLowScore =
            libraryManga(id = 3L, title = "Slice of Life", status = SManga.ONGOING, unread = 0, score = 7.0f, category = 1).apply {
                genre = "Comedy"
                next_update = nowMs + TimeUnit.DAYS.toMillis(30)
            }

        val evaluated =
            evaluateEnabledSmartCategories(
                smartCategoryManager = manager,
                series = listOf(duplicateInTwoCategoriesA, duplicateInTwoCategoriesB, completedBacklog, caughtUpLowScore),
                startOrder = 5,
                nowMillis = nowMs,
            )

        val byId = evaluated.associateBy { it.smartCategory.id }
        assertFalse(byId.containsKey("preset_binge_ready"))
        assertEquals(listOf(1L, 2L), byId.getValue("preset_top_unread").matchedSeries.map { it.id })
        assertEquals(listOf(1L), byId.getValue("preset_dropping_soon").matchedSeries.map { it.id })
        assertEquals(listOf(2L), byId.getValue("preset_completed_backlog").matchedSeries.map { it.id })
        assertEquals(listOf(1L), byId.getValue("custom_action_unread").matchedSeries.map { it.id })
        assertEquals(listOf(5, 6, 7, 8), evaluated.map { it.virtualCategory.order })
        assertTrue(evaluated.all { it.virtualCategory.isDynamic && (it.virtualCategory.id ?: 0) <= -10_000 })

        val reset = manager.resetToDefaults()
        assertEquals(SmartCategoryManager.BUILT_IN_PRESETS.size, reset.size)
        assertTrue(reset.all { it.enabled })
    }

    @Test
    fun categoryHierarchyOrdersSlashChildrenUnderParentsAndSubFoldersResolveCards() {
        val defaultCat = Category.create("Default").apply { id = 0; order = -1 }
        val manga = Category.create("Manga").apply { id = 1; order = 0 }
        val manhwa = Category.create("Manhwa").apply { id = 2; order = 1 }
        val shonen = Category.create("Manga/Shonen").apply { id = 3; order = 2 }
        val tower = Category.create("Manhwa/Tower").apply { id = 4; order = 3 }
        val shonenAction = Category.create("Manga/Shonen/Action").apply { id = 5; order = 4 }

        val ordered = orderCategoriesByHierarchy(listOf(defaultCat, manga, manhwa, shonen, tower, shonenAction))
        assertEquals(
            listOf(0, 1, 3, 5, 2, 4),
            ordered.map { it.id },
        )

        val flatOrdered = orderCategoriesByHierarchy(listOf(defaultCat, manga, manhwa))
        assertEquals(listOf(0, 1, 2), flatOrdered.map { it.id })

        val subFolderManager = CategorySubFolderManager(InMemoryPreferenceStore())
        subFolderManager.upsertFolder(
            SeriesSubFolder(
                id = "monogatari",
                categoryId = 1,
                name = "Monogatari",
                seriesIds = listOf(10L, 11L),
                collapsed = true,
            ),
        )
        val seriesInCategory =
            listOf(
                libraryManga(id = 10L, title = "Bakemonogatari", unread = 3, read = 5, category = 1),
                libraryManga(id = 11L, title = "Kizumonogatari", unread = 4, read = 2, category = 1),
                libraryManga(id = 12L, title = "Vagabond", unread = 1, read = 10, category = 1),
                LibraryManga.createBlank(1),
                LibraryManga.createHide(1, "Hidden", 1),
            )

        val grouped = resolveSubFolderEntriesByCategory(mapOf(1 to seriesInCategory), subFolderManager) { it }
        val entries = grouped.getValue(1)
        assertEquals(2, entries.size)
        val card = entries[0] as CategoryDisplayEntry.SubFolderCard
        assertEquals("Monogatari", card.folder.name)
        assertEquals(7, card.unreadCount)
        assertEquals(2, card.seriesCount)
        assertEquals(12L, (entries[1] as CategoryDisplayEntry.SingleSeries).series.id)

        assertFalse(subFolderManager.toggleCollapsed("monogatari"))
        val expanded = resolveSubFolderEntriesByCategory(mapOf(1 to seriesInCategory), subFolderManager) { it }.getValue(1)
        assertEquals(4, expanded.size)
        assertFalse((expanded[0] as CategoryDisplayEntry.SubFolderCard).collapsed)
        assertEquals(10L, (expanded[1] as CategoryDisplayEntry.SingleSeries).series.id)
        assertEquals(11L, (expanded[2] as CategoryDisplayEntry.SingleSeries).series.id)
        assertEquals(12L, (expanded[3] as CategoryDisplayEntry.SingleSeries).series.id)
    }

    @Test
    fun cblReadingListImportParsesXmlAndRelinksByTitleAltTitleAndTrackerId() {
        val manager = ReadingListManager(InMemoryPreferenceStore())
        val cblXml =
            """
            <?xml version="1.0" encoding="utf-8"?>
            <ReadingList>
              <Name>Raildex Sisters Arc</Name>
              <Publisher>Kadokawa</Publisher>
              <Books>
                <Book Series="A Certain Magical Index" Number="14" IssueType="core" />
                <Book Series="Railgun Alias" Number="18.5" IssueType="tie-in" />
                <Book Series="Unknown Tracker Title" Number="1" IssueType="core">
                  <Database Name="AniList" Series="424242" />
                </Book>
                <Book Series="Missing Spinoff" Number="3" IssueType="tie-in" />
              </Books>
            </ReadingList>
            """.trimIndent()

        val indexManga = libraryManga(id = 100L, title = "A Certain Magical Index", category = 1)
        val railgunManga =
            libraryManga(id = 200L, title = "A Certain Scientific Railgun", category = 1).apply {
                altTitles = listOf("Railgun Alias")
            }
        val acceleratorManga = libraryManga(id = 300L, title = "A Certain Scientific Accelerator", category = 1)

        val chapters =
            listOf(
                chapter(id = 1001L, mangaId = 100L, number = 14f, name = "Chapter 14"),
                chapter(id = 2001L, mangaId = 200L, number = 18.5f, name = "Chapter 18.5"),
                chapter(id = 3001L, mangaId = 300L, number = 1f, name = "Chapter 1"),
            )
        val tracks =
            listOf(
                Track.create(TrackManager.ANILIST).apply {
                    manga_id = 300L
                    media_id = 424242L
                },
            )

        val summary =
            importAndRelinkCblReadingList(
                raw = cblXml,
                formatHint = "raildex_sisters.cbl",
                readingListManager = manager,
                libraryMangas = listOf(indexManga, railgunManga, acceleratorManga),
                chapters = chapters,
                tracks = tracks,
            )

        assertEquals("Raildex Sisters Arc", summary.list.name)
        assertEquals(3, summary.newlyLinkedCount)
        assertEquals(1, summary.remainingGhostCount)
        assertEquals(1, manager.getLists().size)
        assertEquals(1, manager.listsFlow.value.size)

        val persisted = manager.getList(summary.list.id)!!
        assertEquals(100L, persisted.entries[0].linkedMangaId)
        assertEquals(1001L, persisted.entries[0].linkedChapterId)
        assertEquals(200L, persisted.entries[1].linkedMangaId)
        assertEquals(2001L, persisted.entries[1].linkedChapterId)
        assertEquals(300L, persisted.entries[2].linkedMangaId)
        assertEquals(3001L, persisted.entries[2].linkedChapterId)
        assertNull(persisted.entries[3].linkedMangaId)
        assertTrue(persisted.entries[3].isGhost)

        val nextTarget =
            manager.resolveNextChapter(
                listId = persisted.id,
                currentMangaId = 100L,
                currentChapterId = 1001L,
                coreOnly = true,
            )
        assertEquals(300L, nextTarget?.mangaId)
        assertEquals(3001L, nextTarget?.chapterId)
    }

    private fun libraryManga(
        id: Long,
        title: String,
        status: Int = SManga.ONGOING,
        unread: Int = 0,
        read: Int = 0,
        score: Float = 0f,
        category: Int = 0,
    ): LibraryManga =
        LibraryManga().apply {
            this.id = id
            this.title = title
            this.favorite = false
            this.status = status
            this.unread = unread
            this.read = read
            this.score = score
            this.category = category
        }

    private fun chapter(
        id: Long,
        mangaId: Long,
        number: Float,
        name: String,
    ): Chapter =
        Chapter.create().apply {
            this.id = id
            this.manga_id = mangaId
            this.chapter_number = number
            this.name = name
        }
}
