package app.akaread.ui.library.smart

import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.preference.InMemoryPreferenceStore
import app.akaread.ui.recents.UpNextCandidate
import app.akaread.ui.recents.UpNextQueueBuilder
import app.akaread.ui.recents.UpNextReason
import app.akaread.ui.recents.formatUpNextChapterSubtitle
import eu.kanade.tachiyomi.source.model.SManga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class LibraryIntelligenceTest {
    private val nowMs: Long =
        LocalDate
            .of(2026, 12, 24)
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    @Test
    fun smartCategoriesPersistRoundtripAndEvaluateAstQueries() {
        val store = InMemoryPreferenceStore()
        val manager = SmartCategoryManager(store)

        val presets = manager.getAll()
        assertTrue(presets.any { it.query == "unread>0 score>=8" })
        assertTrue(presets.any { it.query == "nu<=7" })

        val custom =
            SmartCategory(
                id = "action_backlog",
                name = "Action Backlog",
                query = "(tag:Action || tag:Fantasy) unread>0 -status:completed",
            )
        manager.upsert(custom)
        manager.setEnabled("preset_binge_ready", false)
        manager.reorder(listOf("action_backlog", "preset_top_unread"))

        val reloaded = SmartCategoryManager(store)
        assertEquals("action_backlog", reloaded.getAll().first().id)
        assertFalse(reloaded.getById("preset_binge_ready")!!.enabled)
        assertFalse(reloaded.getEnabled().any { it.id == "preset_binge_ready" })

        val virtualCategories = reloaded.toVirtualCategories(startOrder = 10)
        assertTrue(virtualCategories.all { it.isDynamic && (it.id ?: 0) < -1 })
        assertEquals(10, virtualCategories.first().order)

        val topOngoing =
            series(id = 1L, title = "Dandadan", status = SManga.ONGOING, unread = 3, score = 8.9f).apply {
                genre = "Action, Sci-Fi"
                next_update = nowMs + TimeUnit.DAYS.toMillis(3)
            }
        val lowScoreDueSoon =
            series(id = 2L, title = "Filler Quest", status = SManga.ONGOING, unread = 2, score = 6.5f).apply {
                genre = "Fantasy"
                next_update = nowMs + TimeUnit.DAYS.toMillis(6)
            }
        val completedHighScore =
            series(id = 3L, title = "Fullmetal", status = SManga.COMPLETED, unread = 4, score = 9.4f).apply {
                genre = "Action"
                next_update = nowMs + TimeUnit.DAYS.toMillis(20)
            }
        val caughtUpHighScore =
            series(id = 4L, title = "Caught Up Peak", status = SManga.ONGOING, unread = 0, score = 9.2f).apply {
                genre = "Action"
                next_update = 0L
            }
        val library = listOf(topOngoing, lowScoreDueSoon, completedHighScore, caughtUpHighScore)

        val topUnread = reloaded.evaluateSeries(reloaded.getById("preset_top_unread")!!, library, nowMillis = nowMs)
        assertEquals(listOf(1L, 3L), topUnread.map { it.id })

        val droppingSoon = reloaded.evaluateSeries(reloaded.getById("preset_dropping_soon")!!, library, nowMillis = nowMs)
        assertEquals(listOf(1L, 2L), droppingSoon.map { it.id })

        val actionOngoing = reloaded.evaluateSeries(custom, library, nowMillis = nowMs)
        assertEquals(listOf(1L, 2L), actionOngoing.map { it.id })

        reloaded.getAll().forEach { reloaded.delete(it.id) }
        assertTrue(SmartCategoryManager(store).getAll().isEmpty())
    }

    @Test
    fun subFoldersSumUnreadBadgesAndDelimiterTreeAggregatesUnreadTotals() {
        val store = InMemoryPreferenceStore()
        val folderManager = CategorySubFolderManager(store)

        val mainSeries = series(id = 10L, title = "Fate/stay night", unread = 5, read = 12)
        val spinOff = series(id = 11L, title = "Fate/Zero", unread = 8, read = 4)
        val standalone = series(id = 12L, title = "Vagabond", unread = 2, read = 30)

        folderManager.upsertFolder(
            SeriesSubFolder(
                id = "fate_franchise",
                categoryId = 1,
                name = "Fate Franchise",
                seriesIds = listOf(10L, 11L),
                collapsed = true,
            ),
        )
        folderManager.upsertFolder(
            SeriesSubFolder(
                id = "empty_folder",
                categoryId = 1,
                name = "No Matching Series",
                seriesIds = listOf(999L),
                collapsed = true,
            ),
        )

        val reloadedFolders = CategorySubFolderManager(store)
        val collapsedEntries = reloadedFolders.groupSeries(1, listOf(mainSeries, spinOff, standalone))
        assertEquals(2, collapsedEntries.size)
        val folderCard = collapsedEntries[0] as CategoryDisplayEntry.SubFolderCard
        assertEquals("Fate Franchise", folderCard.folder.name)
        assertTrue(folderCard.collapsed)
        assertEquals(2, folderCard.seriesCount)
        assertEquals(13, folderCard.unreadCount)
        assertEquals(16, folderCard.readCount)
        assertEquals(12L, (collapsedEntries[1] as CategoryDisplayEntry.SingleSeries).series.id)

        assertFalse(reloadedFolders.toggleCollapsed("fate_franchise"))
        val expandedEntries = reloadedFolders.groupSeries(1, listOf(mainSeries, spinOff, standalone))
        assertEquals(4, expandedEntries.size)
        assertFalse((expandedEntries[0] as CategoryDisplayEntry.SubFolderCard).collapsed)
        assertEquals(10L, (expandedEntries[1] as CategoryDisplayEntry.SingleSeries).series.id)
        assertEquals(11L, (expandedEntries[2] as CategoryDisplayEntry.SingleSeries).series.id)
        assertEquals(12L, (expandedEntries[3] as CategoryDisplayEntry.SingleSeries).series.id)

        val catManga = category(id = 1, name = "Manga")
        val catShonen = category(id = 2, name = "Manga/Shonen")
        val catShonenAction = category(id = 3, name = "Manga / Shonen / Action")
        val catManhwaTower = category(id = 4, name = "Manhwa/Tower")
        val catOneshot = category(id = 5, name = "One-Shots")
        val categories = listOf(catManga, catShonen, catShonenAction, catManhwaTower, catOneshot)

        assertTrue(CategoryTreeBuilder.hasHierarchy(categories))
        assertFalse(CategoryTreeBuilder.hasHierarchy(listOf(catManga, catOneshot)))

        val unreadTotals =
            CategoryTreeBuilder.unreadChapterTotals(
                mapOf(
                    1 to listOf(series(1L, "A", unread = 3)),
                    2 to listOf(series(2L, "B", unread = 4), series(3L, "C", unread = 6)),
                    3 to listOf(series(4L, "D", unread = 15)),
                    4 to listOf(series(5L, "E", unread = 7)),
                    5 to listOf(series(6L, "F", unread = 1)),
                ),
            )
        val seriesCounts = mapOf(1 to 1, 2 to 2, 3 to 1, 4 to 1, 5 to 1)
        val roots = CategoryTreeBuilder.build(categories, unreadTotals, seriesCounts)

        assertEquals(listOf("Manga", "Manhwa", "One-Shots"), roots.map { it.segment })
        val mangaNode = roots[0]
        assertEquals(3, mangaNode.directUnreadChapters)
        assertEquals(28, mangaNode.totalUnreadChapters)
        assertEquals(4, mangaNode.totalSeriesCount)

        val shonenNode = mangaNode.children.single()
        assertEquals("Manga/Shonen", shonenNode.fullPath)
        assertEquals(10, shonenNode.directUnreadChapters)
        assertEquals(25, shonenNode.totalUnreadChapters)
        assertEquals("Action", shonenNode.children.single().segment)
        assertEquals(15, shonenNode.children.single().totalUnreadChapters)

        val virtualManhwaNode = roots[1]
        assertNull(virtualManhwaNode.category)
        assertEquals(0, virtualManhwaNode.directUnreadChapters)
        assertEquals(7, virtualManhwaNode.totalUnreadChapters)
        assertNotNull(virtualManhwaNode.children.single().category)

        val collapsedFlat = CategoryTreeBuilder.flatten(roots, expandedPaths = emptySet())
        assertEquals(listOf("Manga", "Manhwa", "One-Shots"), collapsedFlat.map { it.node.segment })
        assertTrue(collapsedFlat[0].hasChildren && !collapsedFlat[0].isExpanded)

        val expandedFlat = CategoryTreeBuilder.flatten(roots, expandedPaths = setOf("Manga", "Manga/Shonen"))
        assertEquals(
            listOf("Manga" to 0, "Shonen" to 1, "Action" to 2, "Manhwa" to 0, "One-Shots" to 0),
            expandedFlat.map { it.node.segment to it.depth },
        )
    }

    @Test
    fun autoMoveEngineTransitionsLifecycleAndBlocksNonCompletedFromCompleted() {
        val store = InMemoryPreferenceStore()
        val engine = CategoryAutoMoveEngine(store)
        val config =
            CategoryAutoMoveConfig(
                enabled = true,
                planToReadCategoryId = 10,
                readingCategoryId = 20,
                completedCategoryId = 30,
            )
        engine.saveConfig(config)
        assertEquals(config, CategoryAutoMoveEngine(store).getConfig())

        val ch1Unread = chapter(id = 1L, number = 1f, read = false)
        val ch2Read = chapter(id = 2L, number = 2f, read = true)
        val skippedCh1Decision =
            CategoryAutoMoveEngine.evaluate(
                config = config,
                seriesStatus = SManga.ONGOING,
                currentCategoryIds = listOf(10, 99),
                chapters = listOf(ch1Unread, ch2Read),
            )
        assertEquals(LifecycleTransition.NONE, skippedCh1Decision.transition)
        assertEquals(listOf(10, 99), skippedCh1Decision.targetCategoryIds)

        val startedDecision =
            CategoryAutoMoveEngine.evaluate(
                config = config,
                seriesStatus = SManga.ONGOING,
                currentCategoryIds = listOf(10, 99),
                chapters = listOf(chapter(id = 1L, number = 1f, read = true), chapter(id = 2L, number = 2f, read = false)),
            )
        assertEquals(LifecycleTransition.PLAN_TO_READ_TO_READING, startedDecision.transition)
        assertEquals(listOf(20, 99), startedDecision.targetCategoryIds)

        val completedAllRead =
            CategoryAutoMoveEngine.evaluate(
                config = config,
                seriesStatus = SManga.COMPLETED,
                currentCategoryIds = listOf(20, 99),
                chapters = listOf(chapter(id = 1L, number = 1f, read = true), chapter(id = 2L, number = 2f, read = true)),
            )
        assertEquals(LifecycleTransition.READING_TO_COMPLETED, completedAllRead.transition)
        assertEquals(listOf(30, 99), completedAllRead.targetCategoryIds)

        for (nonCompletedStatus in listOf(SManga.ONGOING, SManga.ON_HIATUS, SManga.PUBLISHING_FINISHED, SManga.UNKNOWN)) {
            val caughtUpDecision =
                CategoryAutoMoveEngine.evaluate(
                    config = config,
                    seriesStatus = nonCompletedStatus,
                    currentCategoryIds = listOf(20),
                    chapters = listOf(chapter(id = 1L, number = 1f, read = true), chapter(id = 2L, number = 2f, read = true)),
                )
            assertEquals(LifecycleTransition.NONE, caughtUpDecision.transition)
            assertEquals(listOf(20), caughtUpDecision.targetCategoryIds)
        }

        val disabledDecision =
            CategoryAutoMoveEngine.evaluate(
                config = config.copy(enabled = false),
                seriesStatus = SManga.COMPLETED,
                currentCategoryIds = listOf(20),
                chapters = listOf(chapter(id = 1L, number = 1f, read = true)),
            )
        assertEquals(LifecycleTransition.NONE, disabledDecision.transition)
    }

    @Test
    fun categoryPrivacyBitmasksRoundtripAndGateHistoryAndShelves() {
        val cat =
            category(id = 7, name = "Private").apply {
                flags = 0x0000_002A
            }
        assertFalse(cat.isIncognito)
        assertFalse(cat.isBiometricLocked)

        cat.setIncognito(true)
        assertTrue(cat.isIncognito)
        assertFalse(cat.isBiometricLocked)
        assertEquals(0x0000_002A or CategoryPrivacyFlags.INCOGNITO_MASK, cat.flags)

        cat.setBiometricLocked(true)
        assertTrue(cat.isIncognito)
        assertTrue(cat.isBiometricLocked)

        cat.setIncognito(false)
        assertFalse(cat.isIncognito)
        assertTrue(cat.isBiometricLocked)
        assertEquals(0x0000_002A or CategoryPrivacyFlags.BIOMETRIC_LOCK_MASK, cat.flags)

        val normalCat = category(id = 1, name = "Reading")
        val incognitoCat = category(id = 2, name = "Late Night").apply { setIncognito(true) }
        val hiddenCat = category(id = 3, name = "Archive").apply { isHidden = true }

        assertFalse(CategoryPrivacyFlags.shouldSuppressHistory(false, listOf(normalCat)))
        assertTrue(CategoryPrivacyFlags.shouldSuppressHistory(true, listOf(normalCat)))
        assertTrue(CategoryPrivacyFlags.shouldSuppressHistory(false, listOf(normalCat, incognitoCat)))

        assertTrue(CategoryPrivacyFlags.requiresBiometricUnlock(cat, emptySet()))
        assertFalse(CategoryPrivacyFlags.requiresBiometricUnlock(cat, setOf(7)))
        assertFalse(CategoryPrivacyFlags.requiresBiometricUnlock(normalCat, emptySet()))

        assertEquals(
            setOf(3, 7),
            CategoryPrivacyFlags.excludedCategoryIds(listOf(normalCat, incognitoCat, hiddenCat, cat)),
        )
    }

    @Test
    fun upNextQueuePrioritizesAllFourTiersAndExcludesHiddenOrLockedCategories() {
        val normalCat = category(id = 1, name = "Reading")
        val hiddenCat = category(id = 2, name = "Hidden").apply { isHidden = true }
        val lockedCat = category(id = 3, name = "Locked").apply { setBiometricLocked(true) }
        val categories = listOf(normalCat, hiddenCat, lockedCat)

        val dayMs = TimeUnit.DAYS.toMillis(1)

        val midChapterOlder =
            UpNextCandidate(
                series = series(id = 101L, title = "Mid Older", status = SManga.ONGOING, unread = 3, read = 41),
                categoryIds = setOf(1),
                chapters =
                    listOf(
                        chapter(id = 1011L, number = 41f, read = true),
                        chapter(id = 1012L, number = 42f, read = false, lastPageRead = 10, pagesLeft = 14, dateUpload = nowMs - 2 * dayMs),
                    ),
                lastReadTimestampMs = nowMs - 5 * dayMs,
            )

        val midChapterNewer =
            UpNextCandidate(
                series = series(id = 102L, title = "Mid Newer", status = SManga.ONGOING, unread = 1, read = 9),
                categoryIds = setOf(1),
                chapters =
                    listOf(
                        chapter(id = 1021L, number = 10f, read = false, lastPageRead = 11, pagesLeft = 13, dateUpload = nowMs - dayMs),
                    ),
                lastReadTimestampMs = nowMs - dayMs,
            )

        val freshDrop =
            UpNextCandidate(
                series = series(id = 201L, title = "Weekly Peak", status = SManga.ONGOING, unread = 1, read = 50),
                categoryIds = setOf(1),
                chapters =
                    listOf(
                        chapter(id = 2011L, number = 50f, read = true, dateUpload = nowMs - 8 * dayMs),
                        chapter(id = 2012L, number = 51f, read = false, dateUpload = nowMs - dayMs),
                    ),
                lastReadTimestampMs = nowMs - 10 * dayMs,
            )

        val activeBinge =
            UpNextCandidate(
                series = series(id = 301L, title = "Binge Saga", status = SManga.ONGOING, unread = 12, read = 20),
                categoryIds = setOf(1),
                chapters =
                    listOf(
                        chapter(id = 3011L, number = 20f, read = true, dateUpload = nowMs - 30 * dayMs),
                        chapter(id = 3012L, number = 21f, read = false, dateUpload = nowMs - 25 * dayMs),
                        chapter(id = 3013L, number = 22f, read = false, dateUpload = nowMs - 20 * dayMs),
                    ),
                lastReadTimestampMs = nowMs - 2 * dayMs,
            )

        val hiatusReturn =
            UpNextCandidate(
                series = series(id = 401L, title = "Hunter Return", status = SManga.ON_HIATUS, unread = 2, read = 400),
                categoryIds = setOf(1),
                chapters =
                    listOf(
                        chapter(id = 4011L, number = 400f, read = true, dateUpload = nowMs - 120 * dayMs),
                        chapter(id = 4012L, number = 401f, read = false, dateUpload = nowMs - 3 * dayMs),
                        chapter(id = 4013L, number = 402f, read = false, dateUpload = nowMs - 2 * dayMs),
                    ),
                lastReadTimestampMs = nowMs - 90 * dayMs,
            )

        val lockedMultiCategory =
            UpNextCandidate(
                series = series(id = 501L, title = "Secret Resume", status = SManga.ONGOING, unread = 2, read = 5),
                categoryIds = setOf(1, 3),
                chapters =
                    listOf(
                        chapter(id = 5011L, number = 6f, read = false, lastPageRead = 8, pagesLeft = 10, dateUpload = nowMs - dayMs),
                    ),
                lastReadTimestampMs = nowMs - 1_000L,
            )

        val hiddenSeries =
            UpNextCandidate(
                series = series(id = 502L, title = "Hidden Fresh Drop", status = SManga.ONGOING, unread = 1, read = 5),
                categoryIds = setOf(2),
                chapters =
                    listOf(
                        chapter(id = 5021L, number = 5f, read = true, dateUpload = nowMs - 10 * dayMs),
                        chapter(id = 5022L, number = 6f, read = false, dateUpload = nowMs - dayMs),
                    ),
                lastReadTimestampMs = nowMs - dayMs,
            )

        val queue =
            UpNextQueueBuilder.build(
                candidates =
                    listOf(
                        hiatusReturn,
                        lockedMultiCategory,
                        activeBinge,
                        hiddenSeries,
                        midChapterOlder,
                        freshDrop,
                        midChapterNewer,
                    ),
                categories = categories,
                nowMillis = nowMs,
            )

        assertEquals(listOf(102L, 101L, 201L, 301L, 401L), queue.map { it.seriesId })
        assertEquals(
            listOf(
                UpNextReason.MID_CHAPTER_RESUME,
                UpNextReason.MID_CHAPTER_RESUME,
                UpNextReason.FRESH_DROP,
                UpNextReason.ACTIVE_BINGE,
                UpNextReason.HIATUS_RETURN,
            ),
            queue.map { it.reason },
        )
        assertEquals(3012L, queue[3].chapterId)
        assertEquals(4012L, queue[4].chapterId)
        assertEquals("Ch. 42 · p. 11/24", formatUpNextChapterSubtitle(queue[1]))
        assertFalse(queue.any { it.seriesId == 501L || it.seriesId == 502L })
    }

    private fun category(
        id: Int,
        name: String,
    ): Category =
        Category.create(name).apply {
            this.id = id
        }

    private fun series(
        id: Long,
        title: String,
        status: Int = SManga.ONGOING,
        unread: Int = 0,
        read: Int = 0,
        score: Float = 0f,
    ): LibraryManga =
        LibraryManga().apply {
            this.id = id
            this.title = title
            this.favorite = false
            this.status = status
            this.unread = unread
            this.read = read
            this.score = score
        }

    private fun chapter(
        id: Long,
        number: Float,
        read: Boolean,
        lastPageRead: Int = 0,
        pagesLeft: Int = 0,
        dateUpload: Long = 0L,
        sourceOrder: Int = 0,
    ): Chapter =
        Chapter.create().apply {
            this.id = id
            this.name = "Chapter ${number.toInt()}"
            this.chapter_number = number
            this.read = read
            this.last_page_read = lastPageRead
            this.pages_left = pagesLeft
            this.date_upload = dateUpload
            this.source_order = sourceOrder
        }
}
