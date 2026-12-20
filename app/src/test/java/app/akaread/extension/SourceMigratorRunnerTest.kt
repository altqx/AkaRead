package app.akaread.extension

import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.HistoryImpl
import app.akaread.data.database.models.MangaImpl
import app.akaread.data.database.models.TrackImpl
import app.akaread.extension.util.SourcePreferencesSnapshot
import app.akaread.extension.util.computeUnambiguousSourceRemaps
import app.akaread.extension.util.isMangaEligibleForMigrator
import app.akaread.extension.util.mergeMangaIntoExisting
import app.akaread.extension.util.remapSourcePreferences
import app.akaread.extension.util.resolveChapterMerge
import app.akaread.extension.util.resolveTrackMerge
import app.akaread.extension.util.validateAndOrderMigrators
import eu.kanade.tachiyomi.source.SourceMigrator
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceMigratorRunnerTest {
    private fun fakeMigrator(
        version: Int,
        sourceId: Long,
        fromSourceIds: Set<Long> = emptySet(),
    ): SourceMigrator =
        object : SourceMigrator {
            override val version: Int = version
            override val sourceId: Long = sourceId
            override val fromSourceIds: Set<Long> = fromSourceIds

            override suspend fun migrate(entries: List<SourceMigrator.Entry>): List<SManga?> =
                List(entries.size) { null }
        }

    @Test
    fun validateAndOrderMigratorsEnforcesOwnershipVersionAndAscendingOrder() {
        val extSources = setOf(100L, 101L)
        val otherInstalledSources = setOf(200L, 201L)
        val unownedLegacySource = 999L

        val validated =
            validateAndOrderMigrators(
                extensionSourceIds = extSources,
                otherInstalledSourceIds = otherInstalledSources,
                migrators =
                    listOf(
                        fakeMigrator(version = 3, sourceId = 100L, fromSourceIds = setOf(unownedLegacySource, 200L, 101L)),
                        fakeMigrator(version = 1, sourceId = 100L, fromSourceIds = setOf(201L)),
                        fakeMigrator(version = 2, sourceId = 300L, fromSourceIds = setOf(unownedLegacySource)),
                        fakeMigrator(version = 0, sourceId = 100L),
                        fakeMigrator(version = -4, sourceId = 101L),
                    ),
            )

        assertEquals(listOf(1, 3), validated.map { it.migrator.version })

        val v1 = validated[0]
        assertTrue(v1.validFromSourceIds.isEmpty())
        assertEquals(setOf(100L), v1.eligibleSourceIds)

        val v3 = validated[1]
        assertEquals(setOf(unownedLegacySource, 101L), v3.validFromSourceIds)
        assertEquals(setOf(unownedLegacySource, 101L, 100L), v3.eligibleSourceIds)
    }

    @Test
    fun remapSourcePreferencesRemapsUnambiguousUninstalledSourcesAndDeduplicatesTimestamps() {
        val validated =
            validateAndOrderMigrators(
                extensionSourceIds = setOf(100L, 101L),
                otherInstalledSourceIds = setOf(200L),
                migrators =
                    listOf(
                        fakeMigrator(version = 1, sourceId = 100L, fromSourceIds = setOf(900L, 901L, 101L, 200L)),
                        fakeMigrator(version = 1, sourceId = 101L, fromSourceIds = setOf(901L)),
                    ),
            )
        val allInstalled = setOf(100L, 101L, 200L)
        val remaps = computeUnambiguousSourceRemaps(validated, allInstalled)

        assertEquals(mapOf(900L to 100L), remaps)

        val snapshot =
            SourcePreferencesSnapshot(
                hiddenSources = setOf("900", "200", "901"),
                pinnedCatalogues = setOf("900", "101"),
                lastUsedSources = setOf("900:5000", "100:3000", "200:8000"),
                lastUsedCatalogueSource = 900L,
            )
        val remapped = remapSourcePreferences(snapshot, remaps)

        assertEquals(setOf("100", "200", "901"), remapped.hiddenSources)
        assertEquals(setOf("100", "101"), remapped.pinnedCatalogues)
        assertEquals(setOf("100:5000", "200:8000"), remapped.lastUsedSources)
        assertEquals(100L, remapped.lastUsedCatalogueSource)

        val untouched =
            remapSourcePreferences(
                snapshot.copy(lastUsedCatalogueSource = 200L),
                remaps,
            )
        assertEquals(200L, untouched.lastUsedCatalogueSource)
    }

    @Test
    fun resolveChapterMergeMatchesByUrlOrNumberMergesHistoryAndMovesUnmatched() {
        val existingCh1 =
            ChapterImpl().apply {
                id = 10L
                manga_id = 1L
                url = "/ch/1"
                name = "Ch 1"
                chapter_number = 1f
                read = false
                bookmark = true
                last_page_read = 4
                pages_left = 10
                date_fetch = 2000L
            }
        val existingCh2 =
            ChapterImpl().apply {
                id = 11L
                manga_id = 1L
                url = "/new/ch/2"
                name = "Ch 2"
                chapter_number = 2f
                read = true
                bookmark = false
                last_page_read = 12
                pages_left = 0
                date_fetch = 1500L
            }

        val absorbedCh1 =
            ChapterImpl().apply {
                id = 20L
                manga_id = 2L
                url = "/ch/1"
                name = "Ch 1"
                chapter_number = 1f
                read = true
                bookmark = false
                last_page_read = 9
                pages_left = 2
                date_fetch = 1000L
            }
        val absorbedCh2 =
            ChapterImpl().apply {
                id = 21L
                manga_id = 2L
                url = "/old/ch/2"
                name = "Ch 2"
                chapter_number = 2f
                read = false
                bookmark = true
                last_page_read = 3
                pages_left = 15
                date_fetch = 3000L
            }
        val absorbedUnmatched =
            ChapterImpl().apply {
                id = 22L
                manga_id = 2L
                url = "/old/extra"
                name = "Extra"
                chapter_number = -1f
                read = true
            }

        val existingHistory =
            listOf(
                HistoryImpl().apply {
                    id = 100L
                    chapter_id = 10L
                    last_read = 5000L
                    time_read = 120L
                },
            )
        val absorbedHistory =
            listOf(
                HistoryImpl().apply {
                    id = 200L
                    chapter_id = 20L
                    last_read = 9000L
                    time_read = 80L
                },
                HistoryImpl().apply {
                    id = 201L
                    chapter_id = 21L
                    last_read = 7000L
                    time_read = 45L
                },
            )

        val plan =
            resolveChapterMerge(
                existingMangaId = 1L,
                existingChapters = listOf(existingCh1, existingCh2),
                absorbedChapters = listOf(absorbedCh1, absorbedCh2, absorbedUnmatched),
                existingHistory = existingHistory,
                absorbedHistory = absorbedHistory,
            )

        assertEquals(listOf(10L, 11L), plan.updatedExistingChapters.map { it.id })
        assertTrue(existingCh1.read)
        assertTrue(existingCh1.bookmark)
        assertEquals(9, existingCh1.last_page_read)
        assertEquals(2, existingCh1.pages_left)
        assertEquals(1000L, existingCh1.date_fetch)

        assertTrue(existingCh2.read)
        assertTrue(existingCh2.bookmark)
        assertEquals(12, existingCh2.last_page_read)
        assertEquals(0, existingCh2.pages_left)
        assertEquals(1500L, existingCh2.date_fetch)

        assertEquals(listOf(22L), plan.chaptersToMove.map { it.id })
        assertEquals(1L, plan.chaptersToMove.single().manga_id)

        val historyByChapter = plan.historiesToUpsert.associateBy { it.chapter_id }
        assertEquals(setOf(10L, 11L), historyByChapter.keys)
        assertEquals(100L, historyByChapter.getValue(10L).id)
        assertEquals(9000L, historyByChapter.getValue(10L).last_read)
        assertEquals(200L, historyByChapter.getValue(10L).time_read)
        assertNull(historyByChapter.getValue(11L).id)
        assertEquals(7000L, historyByChapter.getValue(11L).last_read)
        assertEquals(45L, historyByChapter.getValue(11L).time_read)
    }

    @Test
    fun resolveTrackMergeKeepsHigherProgressPreservesPrivacyAndMovesNewSyncs() {
        val existingMal =
            TrackImpl().apply {
                id = 1L
                manga_id = 10L
                sync_id = 1
                media_id = 111L
                title = "Old"
                last_chapter_read = 5f
                private = false
            }
        val existingAniList =
            TrackImpl().apply {
                id = 2L
                manga_id = 10L
                sync_id = 2
                media_id = 222L
                title = "Existing AL"
                last_chapter_read = 20f
                private = false
            }
        val absorbedMal =
            TrackImpl().apply {
                id = 3L
                manga_id = 99L
                sync_id = 1
                media_id = 111L
                title = "New"
                last_chapter_read = 12f
                score = 8f
                private = true
            }
        val absorbedAniList =
            TrackImpl().apply {
                id = 4L
                manga_id = 99L
                sync_id = 2
                media_id = 222L
                title = "Behind AL"
                last_chapter_read = 10f
                private = true
            }
        val absorbedKitsu =
            TrackImpl().apply {
                id = 5L
                manga_id = 99L
                sync_id = 3
                media_id = 333L
                title = "Kitsu"
                last_chapter_read = 7f
            }

        val toUpsert =
            resolveTrackMerge(
                existingMangaId = 10L,
                existingTracks = listOf(existingMal, existingAniList),
                absorbedTracks = listOf(absorbedMal, absorbedAniList, absorbedKitsu),
            ).associateBy { it.sync_id }

        assertEquals(setOf(1, 2, 3), toUpsert.keys)
        assertEquals(1L, toUpsert.getValue(1).id)
        assertEquals(12f, toUpsert.getValue(1).last_chapter_read)
        assertEquals(8f, toUpsert.getValue(1).score)
        assertTrue(toUpsert.getValue(1).private)

        assertEquals(20f, toUpsert.getValue(2).last_chapter_read)
        assertTrue(toUpsert.getValue(2).private)

        assertNull(toUpsert.getValue(3).id)
        assertEquals(10L, toUpsert.getValue(3).manga_id)
        assertEquals(7f, toUpsert.getValue(3).last_chapter_read)
    }

    @Test
    fun mergeMangaIntoExistingCombinesLibraryFieldsMetadataAndVersion() {
        val existing =
            MangaImpl().apply {
                id = 1L
                source = 100L
                url = "/new"
                title = "Existing"
                favorite = false
                date_added = 5000L
                notes = "note A"
                author = "Kept Author"
                description = null
                thumbnail_url = ""
                status = SManga.UNKNOWN
                source_migrator_version = 1
            }
        val absorbed =
            MangaImpl().apply {
                id = 2L
                source = 900L
                url = "/old"
                title = "Old"
                favorite = true
                date_added = 2000L
                notes = "note B"
                author = "Other Author"
                description = "Absorbed desc"
                thumbnail_url = "https://img/old.jpg"
                status = SManga.ONGOING
                filtered_scanlators = "GroupA"
                memo = JsonObject(mapOf("k" to JsonPrimitive("v")))
                initialized = true
                source_migrator_version = 0
            }
        val migrated =
            SManga.create().apply {
                url = "/new"
                title = "Migrated"
                description = "Migrated desc"
            }

        mergeMangaIntoExisting(existing, absorbed, migrated, targetVersion = 2)

        assertTrue(existing.favorite)
        assertEquals(2000L, existing.date_added)
        assertEquals("note A\n\nnote B", existing.notes)
        assertEquals("Kept Author", existing.originalAuthor)
        assertEquals("Migrated desc", existing.originalDescription)
        assertEquals("https://img/old.jpg", existing.thumbnail_url)
        assertEquals(SManga.ONGOING, existing.originalStatus)
        assertEquals("GroupA", existing.filtered_scanlators)
        assertTrue(existing.initialized)
        assertEquals(JsonObject(mapOf("k" to JsonPrimitive("v"))), existing.memo)
        assertEquals(2, existing.source_migrator_version)
        assertFalse(existing.originalGenre != null)
    }

    @Test
    fun isMangaEligibleForMigratorGatesSameSourceByVersionButAlwaysAllowsCrossSource() {
        val targetSourceId = 200L
        val legacySourceId = 100L

        assertTrue(isMangaEligibleForMigrator(targetSourceId, 0, targetSourceId, 2))
        assertTrue(isMangaEligibleForMigrator(targetSourceId, 1, targetSourceId, 2))
        assertFalse(isMangaEligibleForMigrator(targetSourceId, 2, targetSourceId, 2))
        assertFalse(isMangaEligibleForMigrator(targetSourceId, 5, targetSourceId, 2))

        assertTrue(isMangaEligibleForMigrator(legacySourceId, 0, targetSourceId, 1))
        assertTrue(isMangaEligibleForMigrator(legacySourceId, 1, targetSourceId, 1))
        assertTrue(isMangaEligibleForMigrator(legacySourceId, 9, targetSourceId, 1))
    }

    @Test
    fun mergeMangaIntoExistingAndResolveChapterMergePreserveRichMetadata1_7Fields() {
        val existingManga =
            MangaImpl().apply {
                id = 1L
                source = 100L
                url = "/new"
                title = "Existing"
                trackers = mapOf(SManga.Tracker.AniList to "al-1")
                stats = SManga.Stats(followers = 100L)
            }
        val absorbedManga =
            MangaImpl().apply {
                id = 2L
                source = 900L
                url = "/old"
                title = "Old"
                altTitles = listOf("Absorbed Alt")
                banner = "https://cdn.example/absorbed-banner.webp"
                language = "en"
                originalLanguage = "ja"
                contentRating = SManga.ContentRating.SUGGESTIVE
                rating = SManga.Rating(value = 4.5, scale = 5.0, count = 200L)
                externalLinks = listOf(SManga.ExternalLink("Official", "https://example.com"))
                extraInfo = listOf(SManga.ExtraInfo("Year", "2024"))
                trackers = mapOf(SManga.Tracker.MyAnimeList to "mal-2")
                stats = SManga.Stats(views = 9_000L, likes = 450L)
                readingMode = SManga.ReadingMode.WEBTOON
            }
        val migratedSManga =
            SManga.create().apply {
                url = "/new"
                title = "Migrated"
                banner = "https://cdn.example/migrated-banner.webp"
                trackers = mapOf(SManga.Tracker.Kitsu to "k-3")
            }

        mergeMangaIntoExisting(existingManga, absorbedManga, migratedSManga, targetVersion = 3)

        assertEquals(listOf("Absorbed Alt"), existingManga.altTitles)
        assertEquals("https://cdn.example/migrated-banner.webp", existingManga.banner)
        assertEquals("en", existingManga.language)
        assertEquals("ja", existingManga.originalLanguage)
        assertEquals(SManga.ContentRating.SUGGESTIVE, existingManga.contentRating)
        assertEquals(SManga.Rating(value = 4.5, scale = 5.0, count = 200L), existingManga.rating)
        assertEquals(listOf(SManga.ExternalLink("Official", "https://example.com")), existingManga.externalLinks)
        assertEquals(listOf(SManga.ExtraInfo("Year", "2024")), existingManga.extraInfo)
        assertEquals(
            mapOf(
                SManga.Tracker.AniList to "al-1",
                SManga.Tracker.MyAnimeList to "mal-2",
                SManga.Tracker.Kitsu to "k-3",
            ),
            existingManga.trackers,
        )
        assertEquals(SManga.Stats(followers = 100L, views = 9_000L, likes = 450L), existingManga.stats)
        assertEquals(SManga.ReadingMode.WEBTOON, existingManga.readingMode)

        val existingChapter =
            ChapterImpl().apply {
                id = 10L
                manga_id = 1L
                url = "/ch/ex"
                name = "Special"
                chapter_number = -1f
                stats = SChapter.Stats(views = 10L)
            }
        val absorbedChapter =
            ChapterImpl().apply {
                id = 20L
                manga_id = 2L
                url = "/ch/ex"
                name = "Special"
                thumbnail = SChapter.Thumbnail("https://cdn.example/ch.webp", 1.6)
                volume = "2"
                number = "EX"
                language = "en"
                note = "TL note"
                stats = SChapter.Stats(views = 99L, likes = 33L)
                hasMusic = true
                contentAccess = SChapter.ContentAccess.Unlocked
                memo = JsonObject(mapOf("m" to JsonPrimitive("1")))
            }

        val plan =
            resolveChapterMerge(
                existingMangaId = 1L,
                existingChapters = listOf(existingChapter),
                absorbedChapters = listOf(absorbedChapter),
                existingHistory = emptyList(),
                absorbedHistory = emptyList(),
            )

        assertEquals(listOf(10L), plan.updatedExistingChapters.map { it.id })
        assertEquals(SChapter.Thumbnail("https://cdn.example/ch.webp", 1.6), existingChapter.thumbnail)
        assertEquals("2", existingChapter.volume)
        assertEquals("EX", existingChapter.number)
        assertEquals("en", existingChapter.language)
        assertEquals("TL note", existingChapter.note)
        assertEquals(SChapter.Stats(views = 10L, likes = 33L), existingChapter.stats)
        assertTrue(existingChapter.hasMusic)
        assertEquals(SChapter.ContentAccess.Unlocked, existingChapter.contentAccess)
        assertEquals(JsonObject(mapOf("m" to JsonPrimitive("1"))), existingChapter.memo)
    }
}
