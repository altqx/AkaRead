package app.akaread.data.merged

import app.akaread.data.backup.BackupFileValidator
import app.akaread.data.backup.models.Backup
import app.akaread.data.backup.models.BackupProtoBuf
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.MangaImpl
import app.akaread.data.download.DownloadFallbackResolver
import app.akaread.data.download.FallbackAttemptKey
import app.akaread.data.preference.InMemoryPreferenceStore
import app.akaread.util.chapter.ScanlatorFilterMode
import app.akaread.util.chapter.ScanlatorPriorityConfig
import app.akaread.util.chapter.ScanlatorPriorityEngine
import app.akaread.util.chapter.ScanlatorPriorityStore
import app.akaread.util.chapter.filterChaptersByFlags
import app.akaread.util.chapter.filterChaptersForReaderInternal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MergedSeriesAndScanlatorPriorityTest {
    private fun chapter(
        id: Long,
        url: String,
        number: Float,
        scanlator: String? = null,
        read: Boolean = false,
        mangaId: Long = 1L,
        name: String = "Chapter $number",
    ): ChapterImpl =
        ChapterImpl().apply {
            this.id = id
            this.manga_id = mangaId
            this.url = url
            this.name = name
            this.chapter_number = number
            this.scanlator = scanlator
            this.read = read
            this.last_page_scroll_fraction = if (read) 0f else 0.5f
        }

    private fun manga(
        id: Long = 1L,
        source: Long = 100L,
        url: String = "/series/primary",
    ): MangaImpl =
        MangaImpl().apply {
            this.id = id
            this.source = source
            this.url = url
            this.title = "Test Series"
        }

    @Test
    fun mergedChapterMergerHonorsSourcePriorityAndDeduplicatesRecognizedNumbers() {
        val sourceA = 100L
        val sourceB = 200L
        val sourceC = 300L

        val chaptersBySource =
            mapOf(
                sourceA to
                    listOf(
                        chapter(1, "/a/ch1", 1f, "GroupA"),
                        chapter(2, "/a/ch2", 2f, "GroupA"),
                    ),
                sourceB to
                    listOf(
                        chapter(3, "/b/ch2", 2f, "GroupB"),
                        chapter(4, "/b/ch3", 3f, "GroupB"),
                    ),
                sourceC to
                    listOf(
                        chapter(5, "/c/ch1", 1f, "GroupC"),
                        chapter(6, "/c/ch3", 3f, "GroupC"),
                        chapter(7, "/c/ch4", 4f, "GroupC"),
                    ),
            )

        val settings =
            MergeSettings(
                dedupeMode = MergedDedupeMode.PRIORITY,
                sourcePriorityOrder = listOf(sourceB, sourceC, sourceA),
            )

        val merged =
            MergedChapterMerger.mergeBySourceMap(
                chaptersBySource = chaptersBySource,
                seriesUrlBySource =
                    mapOf(
                        sourceA to "/series/a",
                        sourceB to "/series/b",
                        sourceC to "/series/c",
                    ),
                settings = settings,
            )

        assertEquals(listOf(4f, 3f, 2f, 1f), merged.map { it.chapter.chapter_number })
        assertEquals(listOf(sourceC, sourceB, sourceB, sourceC), merged.map { it.sourceId })
        assertEquals(listOf("/c/ch4", "/b/ch3", "/b/ch2", "/c/ch1"), merged.map { it.chapter.url })

        val noDedupe =
            MergedChapterMerger.mergeBySourceMap(
                chaptersBySource = chaptersBySource,
                settings = settings.copy(dedupeMode = MergedDedupeMode.NONE),
            )
        assertEquals(7, noDedupe.size)
    }

    @Test
    fun unrecognizedChapterNumbersAreNeverDeduplicatedAcrossMergeScanlatorOrReader() {
        val specialA1 = chapter(10, "/a/special-1", -1f, "Alpha", name = "Special: Beach")
        val specialA2 = chapter(11, "/a/special-2", -1f, "Alpha", name = "Omake: Epilogue")
        val specialB1 = chapter(12, "/b/spinoff-1", -1f, "Beta", name = "Spin-off Oneshot")
        val negTwo = chapter(13, "/b/extra", -2f, "Beta", name = "Bonus Gallery")
        val ch1A = chapter(14, "/a/ch1", 1f, "Alpha")
        val ch1B = chapter(15, "/b/ch1", 1f, "Beta")

        val merged =
            MergedChapterMerger.merge(
                chaptersBySource =
                    listOf(
                        MergedChapterEntry(ch1A, 100L, "/a"),
                        MergedChapterEntry(ch1B, 200L, "/b"),
                        MergedChapterEntry(specialA1, 100L, "/a"),
                        MergedChapterEntry(specialA2, 100L, "/a"),
                        MergedChapterEntry(specialB1, 200L, "/b"),
                        MergedChapterEntry(negTwo, 200L, "/b"),
                    ),
                settings =
                    MergeSettings(
                        dedupeMode = MergedDedupeMode.PRIORITY,
                        sourcePriorityOrder = listOf(100L, 200L),
                    ),
            )

        val mergedRecognized = merged.filter { it.chapter.isRecognizedNumber }
        val mergedUnrecognized = merged.filterNot { it.chapter.isRecognizedNumber }
        assertEquals(listOf("/a/ch1"), mergedRecognized.map { it.chapter.url })
        assertEquals(
            listOf("/a/special-1", "/a/special-2", "/b/spinoff-1", "/b/extra"),
            mergedUnrecognized.map { it.chapter.url },
        )

        val scanlatorPreferred =
            ScanlatorPriorityEngine.selectPreferredByScanlatorPriority(
                chapters = listOf(ch1B, ch1A, specialA1, specialA2, specialB1),
                config = ScanlatorPriorityConfig(priorities = mapOf("Alpha" to 0, "Beta" to 1)),
            )
        assertEquals(
            listOf("/a/ch1", "/a/special-1", "/a/special-2", "/b/spinoff-1"),
            scanlatorPreferred.map { it.url },
        )

        val readerFiltered =
            filterChaptersForReaderInternal(
                chapters = listOf(ch1B, ch1A, specialA1, specialA2, specialB1),
                manga = manga(),
                skipDupe = true,
                scanlatorPriorityConfig = ScanlatorPriorityConfig(priorities = mapOf("Alpha" to 0, "Beta" to 1)),
            )
        assertEquals(
            listOf("/a/ch1", "/a/special-1", "/a/special-2", "/b/spinoff-1"),
            readerFiltered.map { it.url },
        )
    }

    @Test
    fun numericScanlatorPriorityExclusionWhitelistBlacklistAndBlankToggle() {
        val chapters =
            listOf(
                chapter(1, "/ch1-low", 1f, "LowTier"),
                chapter(2, "/ch1-top", 1f, "TopScans"),
                chapter(3, "/ch1-banned", 1f, "BannedGroup"),
                chapter(4, "/ch1-blank", 1f, null),
                chapter(5, "/ch2-collab", 2f, "BannedGroup & MidScans"),
                chapter(6, "/ch2-empty", 2f, "   "),
            )

        val blacklistConfig =
            ScanlatorPriorityConfig(
                priorities =
                    mapOf(
                        "topscans" to 0,
                        "MidScans" to 1,
                        "LowTier" to 2,
                        "BannedGroup" to -1,
                    ),
                filterMode = ScanlatorFilterMode.BLACKLIST,
                excludeBlankScanlators = true,
            )

        assertEquals(0, ScanlatorPriorityEngine.priorityFor("TopScans", blacklistConfig))
        assertEquals(1, ScanlatorPriorityEngine.priorityFor("BannedGroup & MidScans", blacklistConfig))
        assertEquals(-1, ScanlatorPriorityEngine.priorityFor("BannedGroup", blacklistConfig))
        assertEquals(-1, ScanlatorPriorityEngine.priorityFor(null, blacklistConfig))

        val filteredBlacklist =
            filterChaptersByFlags(
                chapters = chapters,
                manga = manga(),
                scanlatorPriorityConfig = blacklistConfig,
            )
        assertEquals(
            listOf("/ch1-low", "/ch1-top", "/ch2-collab"),
            filteredBlacklist.map { it.url },
        )

        val preferred =
            ScanlatorPriorityEngine.selectPreferredByScanlatorPriority(
                chapters = chapters,
                config = blacklistConfig,
            )
        assertEquals(listOf("/ch1-top", "/ch2-collab"), preferred.map { it.url })

        val whitelistConfig =
            ScanlatorPriorityConfig(
                priorities = mapOf("TopScans" to 0, "BannedGroup" to -1),
                filterMode = ScanlatorFilterMode.WHITELIST,
                whitelist = setOf("TopScans", "BannedGroup"),
                excludeBlankScanlators = false,
            )
        val filteredWhitelist =
            ScanlatorPriorityEngine.filterByScanlatorPriority(chapters, whitelistConfig)
        assertEquals(listOf("/ch1-top"), filteredWhitelist.map { it.url })

        val blankIncludedConfig = blacklistConfig.copy(excludeBlankScanlators = false)
        val withBlanks = ScanlatorPriorityEngine.filterByScanlatorPriority(chapters, blankIncludedConfig)
        assertTrue(withBlanks.any { it.url == "/ch1-blank" })
        assertTrue(withBlanks.any { it.url == "/ch2-empty" })

        val prefStore = InMemoryPreferenceStore()
        val priorityStore = ScanlatorPriorityStore(prefStore)
        val key = ScanlatorPriorityStore.seriesKey(100L, "/series/primary")
        priorityStore.setConfig(key, blacklistConfig)
        val reloaded = ScanlatorPriorityStore(prefStore).getConfig(key)
        assertEquals(blacklistConfig, reloaded)
    }

    @Test
    fun syncReadFlagsPropagatesAcrossScanlatorsAndLinkedSourcesButNotUnrecognized() {
        val ch5Primary = chapter(1, "/a/ch5", 5f, "Alpha", read = true, mangaId = 1L)
        val ch5AltScanlator = chapter(2, "/a/ch5-beta", 5f, "Beta", read = false, mangaId = 1L)
        val ch5LinkedSource = chapter(3, "/b/ch5", 5f, "Gamma", read = false, mangaId = 2L)
        val ch6Unrelated = chapter(4, "/b/ch6", 6f, "Gamma", read = false, mangaId = 2L)
        val specialPrimary = chapter(5, "/a/sp1", -1f, "Alpha", read = true, mangaId = 1L)
        val specialPeer = chapter(6, "/b/sp2", -1f, "Beta", read = false, mangaId = 2L)

        val mutatedRead =
            ScanlatorPriorityEngine.syncReadFlagsAcrossDuplicates(
                updatedChapters = listOf(ch5Primary, specialPrimary),
                allSeriesChapters =
                    listOf(
                        ch5Primary,
                        ch5AltScanlator,
                        ch5LinkedSource,
                        ch6Unrelated,
                        specialPrimary,
                        specialPeer,
                    ),
            )

        assertEquals(listOf(2L, 3L), mutatedRead.map { it.id })
        assertTrue(ch5AltScanlator.read)
        assertEquals(0f, ch5AltScanlator.last_page_scroll_fraction, 0.0001f)
        assertTrue(ch5LinkedSource.read)
        assertFalse(ch6Unrelated.read)
        assertFalse(specialPeer.read)

        ch5Primary.read = false
        val mutatedUnread =
            ScanlatorPriorityEngine.syncReadFlagsAcrossDuplicates(
                updatedChapters = listOf(ch5Primary),
                allSeriesChapters = listOf(ch5Primary, ch5AltScanlator, ch5LinkedSource),
            )
        assertEquals(listOf(2L, 3L), mutatedUnread.map { it.id })
        assertFalse(ch5AltScanlator.read)
        assertFalse(ch5LinkedSource.read)
    }

    @Test
    fun portableBackupMergedEntryRoundtripAndDeferredDownloadFallbackOrdering() {
        val store = InMemoryPreferenceStore()
        val manager = MergedSeriesManager(store)
        manager.linkSeries(
            primaryUrl = "/manga/one",
            primarySourceId = 100L,
            reference = MergedSeriesReference(url = "/series/one-mirror", sourceId = 200L, title = "One Mirror", priority = 1),
        )
        manager.linkSeries(
            primaryUrl = "/manga/one",
            primarySourceId = 100L,
            reference = MergedSeriesReference(url = "/series/one-backup", sourceId = 300L, title = "One Backup", priority = 2),
        )
        manager.reorderSources("/manga/one", 100L, listOf(200L, 100L, 300L))
        manager.updateSettings(
            primaryUrl = "/manga/one",
            primarySourceId = 100L,
            settings =
                MergeSettings(
                    dedupeMode = MergedDedupeMode.SCANLATOR_PRIORITY,
                    sourcePriorityOrder = listOf(200L, 100L, 300L),
                    downloadFallbackEnabled = true,
                    syncReadAcrossMerged = true,
                ),
        )

        val backup = Backup(backupMergedSeries = manager.exportBackupEntries())
        assertTrue(BackupFileValidator.hasRestorableContent(backup, hasManga = false))
        val encoded = BackupProtoBuf.encodeToByteArray(Backup.serializer(), backup)
        val decoded = BackupProtoBuf.decodeFromByteArray(Backup.serializer(), encoded)

        val restoredManager = MergedSeriesManager(InMemoryPreferenceStore())
        assertEquals(1, restoredManager.restoreBackupEntries(decoded.backupMergedSeries))
        val restoredConfig = restoredManager.getConfig("/manga/one", 100L)
        assertNotNull(restoredConfig)
        assertEquals(listOf(200L, 100L, 300L), restoredConfig!!.settings.sourcePriorityOrder)
        assertEquals(MergedDedupeMode.SCANLATOR_PRIORITY, restoredConfig.settings.dedupeMode)
        assertEquals(
            listOf(MergedSeriesKey("/series/one-mirror", 200L), MergedSeriesKey("/series/one-backup", 300L)),
            restoredConfig.orderedEnabledReferences().map { it.key },
        )

        val resolver = DownloadFallbackResolver()
        val failedPrimary = chapter(1, "/src100/ch10-a", 10f, "Alpha")
        val sameSourceAlt = chapter(2, "/src100/ch10-b", 10f, "Beta")
        val mirrorLowScan = chapter(3, "/src200/ch10-c", 10f, "Gamma")
        val mirrorTopScan = chapter(4, "/src200/ch10-a", 10f, "Alpha")
        val mirrorExcluded = chapter(5, "/src200/ch10-bad", 10f, "Banned")
        val backupSource = chapter(6, "/src300/ch10-a", 10f, "Alpha")
        val differentChapter = chapter(7, "/src200/ch11", 11f, "Alpha")

        val entries =
            listOf(
                MergedChapterEntry(failedPrimary, 100L, "/manga/one"),
                MergedChapterEntry(sameSourceAlt, 100L, "/manga/one"),
                MergedChapterEntry(mirrorLowScan, 200L, "/series/one-mirror"),
                MergedChapterEntry(mirrorTopScan, 200L, "/series/one-mirror"),
                MergedChapterEntry(mirrorExcluded, 200L, "/series/one-mirror"),
                MergedChapterEntry(backupSource, 300L, "/series/one-backup"),
                MergedChapterEntry(differentChapter, 200L, "/series/one-mirror"),
            )

        val scanlatorConfig =
            ScanlatorPriorityConfig(
                priorities = mapOf("Alpha" to 0, "Beta" to 1, "Gamma" to 2, "Banned" to -1),
            )

        val ranked =
            resolver.resolveCandidates(
                failedChapter = failedPrimary,
                primarySourceId = 100L,
                availableEntries = entries,
                mergeSettings = restoredConfig.settings,
                scanlatorConfig = scanlatorConfig,
            )
        assertEquals(
            listOf("/src200/ch10-a", "/src200/ch10-c", "/src100/ch10-b", "/src300/ch10-a"),
            ranked.map { it.chapter.url },
        )

        val nextAfterFirstRetry =
            resolver.resolveNextCandidate(
                failedChapter = failedPrimary,
                primarySourceId = 100L,
                availableEntries = entries,
                attemptedKeys = setOf(FallbackAttemptKey(200L, "/src200/ch10-a")),
                mergeSettings = restoredConfig.settings,
                scanlatorConfig = scanlatorConfig,
            )
        assertEquals("/src200/ch10-c", nextAfterFirstRetry?.chapter?.url)

        val disabledCrossSource =
            resolver.resolveCandidates(
                failedChapter = failedPrimary,
                primarySourceId = 100L,
                availableEntries = entries,
                mergeSettings = restoredConfig.settings.copy(downloadFallbackEnabled = false),
                scanlatorConfig = scanlatorConfig,
            )
        assertEquals(listOf("/src100/ch10-b"), disabledCrossSource.map { it.chapter.url })

        val unrecognizedFailed = chapter(99, "/src100/special", -1f, "Alpha")
        assertNull(
            resolver.resolveNextCandidate(
                failedChapter = unrecognizedFailed,
                primarySourceId = 100L,
                availableEntries = listOf(MergedChapterEntry(chapter(100, "/src200/special", -1f, "Alpha"), 200L, "/series/one-mirror")),
                mergeSettings = restoredConfig.settings,
            ),
        )
    }
}
