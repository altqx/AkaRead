package app.akaread.data.backup

import app.akaread.core.preferences.PreferenceBackupMetadata
import app.akaread.data.backup.models.Backup
import app.akaread.data.backup.models.BackupCategory
import app.akaread.data.backup.models.BackupChapter
import app.akaread.data.backup.models.BackupExtensionStore
import app.akaread.data.backup.models.BackupHistory
import app.akaread.data.backup.models.BackupManga
import app.akaread.data.backup.models.BackupPreference
import app.akaread.data.backup.models.BackupSource
import app.akaread.data.backup.models.BackupSourcePreferences
import app.akaread.data.backup.models.BackupTracking
import app.akaread.data.backup.models.BooleanPreferenceValue
import app.akaread.data.backup.models.BrokenBackupHistory
import app.akaread.data.backup.models.StringSetPreferenceValue
import app.akaread.data.database.models.CategoryImpl
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.HistoryImpl
import app.akaread.data.database.models.MangaCategory
import app.akaread.data.database.models.TrackImpl
import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.track.TrackPreferences
import app.akaread.extension.model.RepoMetadata
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.source.model.toChapter
import app.akaread.util.BackupUtil
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import okio.Buffer
import okio.GzipSink
import okio.buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class BackupCompatibilityTest {
    @Test
    fun defaultBackupIncludesLibraryAndRepositoriesAndExcludesPrivateAndAppStatePreferences() {
        assertEquals(BackupConst.BACKUP_LIBRARY, BackupConst.BACKUP_ALL and BackupConst.BACKUP_LIBRARY)
        assertEquals(BackupConst.BACKUP_EXTENSION_REPOS, BackupConst.BACKUP_ALL and BackupConst.BACKUP_EXTENSION_REPOS)
        assertEquals(0, BackupConst.BACKUP_ALL and BackupConst.BACKUP_PRIVATE_PREFS)
        assertTrue(Preference.isPrivate(TrackPreferences.trackUsername(1)))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.flareSolverrUrl))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.useFlareSolverr))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.backupDirectory))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.downloadsDirectory))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.lastAutoBackupTimestamp))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.lastUsedCatalogueSource))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.lastUsedCategory))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.lastUsedCategoryAtTop))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.lastUnlock))
        assertFalse(BackupConst.isAppPreference("library_unseen_updates_count"))
        assertFalse(BackupConst.isAppPreference("library_update_last_timestamp"))
        assertFalse(BackupConst.isAppPreference("last_used_source"))
        assertFalse(BackupConst.isAppPreference("last_used_sources"))
        assertFalse(BackupConst.isAppPreference("last_version_code"))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.skipUpdateVersion))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.trackingsToAddOnline))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.deniedA11FilePermission))
        assertFalse(BackupConst.isAppPreference("__APP_STATE_custom_key"))
        assertTrue(BackupConst.isAppState(PreferenceKeys.lastAutoBackupTimestamp))
        assertTrue(BackupConst.isAppState(PreferenceKeys.skipUpdateVersion))
        assertTrue(BackupConst.isAppState(PreferenceKeys.trackingsToAddOnline))
        assertTrue(BackupConst.isAppState("__APP_STATE_custom_key"))
        assertTrue(BackupConst.isPrivatePreference(PreferenceKeys.browseSearchHistory))
        assertTrue(BackupConst.isPrivatePreference(PreferenceKeys.librarySearchSuggestion))
        assertFalse(BackupConst.shouldBackupAppPreference(PreferenceKeys.browseSearchHistory, includePrivate = false))
        assertFalse(BackupConst.shouldBackupAppPreference(PreferenceKeys.librarySearchSuggestion, includePrivate = false))
        assertTrue(BackupConst.shouldBackupAppPreference(PreferenceKeys.browseSearchHistory, includePrivate = true))
        assertTrue(BackupConst.shouldBackupAppPreference(PreferenceKeys.librarySearchSuggestion, includePrivate = true))
        assertTrue(BackupConst.isAppPreference(PreferenceKeys.dohProvider))
        assertFalse(BackupConst.isAppState(PreferenceKeys.dohProvider))
        PreferenceBackupMetadata.deviceOnlyKeys.forEach { key ->
            assertFalse("Expected device-only key $key excluded", BackupConst.isAppPreference(key))
        }
        PreferenceBackupMetadata.appStateKeys.forEach { key ->
            assertTrue("Expected app-state key $key classified as app state", BackupConst.isAppState(key))
            assertFalse("Expected app-state key $key excluded", BackupConst.isAppPreference(key))
        }
    }

    @Test
    fun batchBackupIndexersMapCategoriesAndHistoryWithoutOrphanRows() {
        val categories =
            listOf(
                CategoryImpl().apply {
                    id = 10
                    name = "Action"
                    order = 2
                },
                CategoryImpl().apply {
                    id = 20
                    name = "Sci-Fi"
                    order = 0
                },
                CategoryImpl().apply {
                    id = null
                    name = "Unsaved"
                    order = 9
                },
            )
        val mangaCategories =
            listOf(
                MangaCategory().apply {
                    manga_id = 1L
                    category_id = 10
                },
                MangaCategory().apply {
                    manga_id = 1L
                    category_id = 20
                },
                MangaCategory().apply {
                    manga_id = 1L
                    category_id = 999
                },
                MangaCategory().apply {
                    manga_id = 2L
                    category_id = 20
                },
            )
        assertEquals(
            mapOf(1L to listOf(2, 0), 2L to listOf(0)),
            indexBackupCategoryOrdersByMangaId(categories, mangaCategories),
        )
        assertEquals(emptyMap<Long, List<Int>>(), indexBackupCategoryOrdersByMangaId(emptyList(), mangaCategories))

        val ch1 =
            ChapterImpl().apply {
                id = 101L
                manga_id = 1L
                url = "/m1/c1"
            }
        val ch2 =
            ChapterImpl().apply {
                id = 102L
                manga_id = 1L
                url = "/m1/c2"
            }
        val ch3 =
            ChapterImpl().apply {
                id = 201L
                manga_id = 2L
                url = "/m2/c1"
            }
        val chUnsaved =
            ChapterImpl().apply {
                id = null
                manga_id = 2L
                url = "/m2/unsaved"
            }
        val histories =
            listOf(
                HistoryImpl().apply {
                    chapter_id = 101L
                    last_read = 1000L
                    time_read = 10L
                },
                HistoryImpl().apply {
                    chapter_id = 201L
                    last_read = 2000L
                    time_read = 20L
                },
                HistoryImpl().apply {
                    chapter_id = 999L
                    last_read = 3000L
                    time_read = 30L
                },
            )
        assertEquals(
            mapOf(
                1L to listOf(BackupHistory("/m1/c1", 1000L, 10L)),
                2L to listOf(BackupHistory("/m2/c1", 2000L, 20L)),
            ),
            indexBackupHistoryByMangaId(
                mapOf(1L to listOf(ch1, ch2), 2L to listOf(ch3, chUnsaved)),
                histories,
            ),
        )
        assertEquals(emptyMap<Long, List<BackupHistory>>(), indexBackupHistoryByMangaId(emptyMap(), histories))
    }

    @Test
    fun preservesMetadataAndPrivateTrackingWithoutALibraryId() {
        val track =
            TrackImpl().apply {
                title = "Amber"
                media_id = 4_000_000_000L
                private = true
                score = 8f
            }
        val original =
            BackupManga(
                source = 9123L,
                url = "/amber",
                tracking = listOf(BackupTracking.copyFrom(track)),
                excludedScanlators = listOf("Group A"),
                notes = "**Hiatus**\n- Check next season",
                memo = """{"key":"value"}""",
            )
        val restored = ProtoBuf.decodeFromByteArray<BackupManga>(ProtoBuf.encodeToByteArray(original))

        assertEquals(original, restored)
        assertEquals(original.notes, restored.getMangaImpl().notes)
        val entry = restored.tracking.single().getTrackingImpl()
        assertTrue(entry.private)
        assertEquals(track.media_id, entry.media_id)
        assertEquals(8f, entry.score)
        assertEquals(0L, entry.library_id)

        // Proto wire compatibility with Mihon: tag (110 << 3) | 2 = 0x372 -> varint [0xF2, 0x06]
        val mihonNotesPayload =
            byteArrayOf(
                0x08,
                0x01,
                0x12,
                0x02,
                '/'.code.toByte(),
                'a'.code.toByte(),
                0xF2.toByte(),
                0x06,
                0x02,
                'h'.code.toByte(),
                'i'.code.toByte(),
            )
        val decodedFromMihon = ProtoBuf.decodeFromByteArray<BackupManga>(mihonNotesPayload)
        assertEquals("hi", decodedFromMihon.notes)
        assertEquals(
            "",
            ProtoBuf.decodeFromByteArray<BackupManga>(byteArrayOf(0x08, 0x01, 0x12, 0x02, '/'.code.toByte(), 'a'.code.toByte())).notes,
        )
    }

    @Test
    fun backupCategoryIdRoundtripsAndDefaultsToZeroForLegacyPayloads() {
        val category =
            CategoryImpl().apply {
                id = 7
                name = "Action"
                order = 2
                flags = 4
                mangaSort = 'c'
            }
        val original = BackupCategory.copyFrom(category)
        assertEquals(7L, original.id)

        val restored = ProtoBuf.decodeFromByteArray<BackupCategory>(ProtoBuf.encodeToByteArray(original))
        assertEquals(7L, restored.id)
        assertEquals("Action", restored.name)
        assertEquals(2, restored.order)
        assertEquals(4, restored.flags)
        assertEquals('c', restored.mangaSort)

        val legacy = BackupCategory(name = "Legacy", order = 1)
        val decodedLegacy = ProtoBuf.decodeFromByteArray<BackupCategory>(ProtoBuf.encodeToByteArray(legacy))
        assertEquals(0L, decodedLegacy.id)
        assertEquals("Legacy", decodedLegacy.name)
    }

    @Test
    fun remapsDefaultCategoryAndCategoryPreferenceSetsAcrossMismatchedIds() {
        val backupCategories =
            listOf(
                BackupCategory(name = "Action", order = 0, id = 3L),
                BackupCategory(name = "Drama", order = 1, id = 9L),
                BackupCategory(name = "NoIdLegacy", order = 2, id = 0L),
            )
        val localCategoryIdsByName =
            mapOf(
                "Action" to 12,
                "Drama" to 42,
            )

        assertEquals(12, BackupRestorer.remapDefaultCategoryId(3, backupCategories, localCategoryIdsByName))
        assertEquals(42, BackupRestorer.remapDefaultCategoryId(9, backupCategories, localCategoryIdsByName))
        assertNull(BackupRestorer.remapDefaultCategoryId(99, backupCategories, localCategoryIdsByName))
        assertNull(BackupRestorer.remapDefaultCategoryId(5, listOf(BackupCategory(name = "Legacy", id = 0L)), localCategoryIdsByName))
        assertEquals(0, BackupRestorer.remapDefaultCategoryId(0, backupCategories, localCategoryIdsByName))
        assertEquals(-1, BackupRestorer.remapDefaultCategoryId(-1, backupCategories, localCategoryIdsByName))
        assertEquals(-2, BackupRestorer.remapDefaultCategoryId(-2, backupCategories, localCategoryIdsByName))

        assertEquals(
            setOf("12", "42", "0"),
            BackupRestorer.remapCategoryIds(setOf("3", "9", "0", "77"), backupCategories, localCategoryIdsByName),
        )
        assertEquals(
            setOf("0"),
            BackupRestorer.remapCategoryIds(setOf("0", "55"), listOf(BackupCategory(name = "Action", id = 0L)), localCategoryIdsByName),
        )
        assertEquals(
            emptySet<String>(),
            BackupRestorer.remapCategoryIds(setOf("3"), emptyList(), localCategoryIdsByName),
        )
    }

    @Test
    fun allowsNonLibraryBackupsAndRejectsEmptyOrLegacyJsonBackups() {
        assertFalse(BackupFileValidator.hasRestorableContent(Backup(emptyList())))
        assertFalse(
            BackupFileValidator.hasRestorableContent(
                Backup(
                    backupManga = emptyList(),
                    backupSourcePreferences = listOf(BackupSourcePreferences("source_1", emptyList())),
                ),
            ),
        )
        assertTrue(
            BackupFileValidator.hasRestorableContent(
                Backup(
                    backupManga = emptyList(),
                    backupCategories = listOf(BackupCategory(name = "Reading", id = 1L)),
                ),
            ),
        )
        assertTrue(
            BackupFileValidator.hasRestorableContent(
                Backup(
                    backupManga = emptyList(),
                    backupPreferences = listOf(BackupPreference("pref_key", BooleanPreferenceValue(true))),
                ),
            ),
        )
        assertTrue(
            BackupFileValidator.hasRestorableContent(
                Backup(
                    backupManga = emptyList(),
                    backupPreferences = listOf(BackupPreference("extension_repos", StringSetPreferenceValue(setOf("https://example.com")))),
                ),
            ),
        )
        assertTrue(
            BackupFileValidator.hasRestorableContent(
                Backup(
                    backupManga = emptyList(),
                    backupSourcePreferences =
                        listOf(
                            BackupSourcePreferences(
                                "source_1",
                                listOf(BackupPreference("pref", BooleanPreferenceValue(false))),
                            ),
                        ),
                ),
            ),
        )

        listOf("{}", "{\"version\":2}", "{\n  \"backup\": []\n}").forEach { json ->
            val error =
                assertThrows(IOException::class.java) {
                    BackupUtil.readBackupBytes(Buffer().writeUtf8(json)) { "JSON backup not supported" }
                }
            assertEquals("JSON backup not supported", error.message)
        }

        val payload = ProtoBuf.encodeToByteArray(Backup(emptyList(), listOf(BackupCategory(name = "Sci-Fi", id = 4L))))
        val gzipped = Buffer()
        GzipSink(gzipped).buffer().use { it.write(payload) }
        val decodedBytes = BackupUtil.readBackupBytes(gzipped) { "JSON backup not supported" }
        assertArrayEquals(payload, decodedBytes)
    }

    @Test
    fun backupChapterThumbnailUrlRoundtripsOnProtoTag21AndDefaultsForLegacyPayloads() {
        val thumbUrl = "https://cdn.example.com/ch1.webp"
        val chapter =
            ChapterImpl().apply {
                url = "/ch/1"
                name = "Chapter 1"
                chapter_number = 1f
                thumbnail_url = thumbUrl
            }
        val original = BackupChapter.copyFrom(chapter)
        val encoded = ProtoBuf.encodeToByteArray(original)
        val decoded = ProtoBuf.decodeFromByteArray<BackupChapter>(encoded)

        assertEquals(thumbUrl, decoded.thumbnailUrl)
        assertEquals(thumbUrl, decoded.toChapterImpl().thumbnail_url)
        assertEquals(thumbUrl, ProtoBuf.decodeFromByteArray<ThumbnailTagProbe>(encoded).thumbnailUrl)

        val legacyBytes = ProtoBuf.encodeToByteArray(LegacyChapterProbe(url = "/ch/0", name = "Prologue"))
        val decodedLegacy = ProtoBuf.decodeFromByteArray<BackupChapter>(legacyBytes)
        assertNull(decodedLegacy.thumbnailUrl)
        assertNull(decodedLegacy.toChapterImpl().thumbnail_url)

        val legacySourceChapter =
            object : SChapter {
                override var url: String = "/legacy"
                override var name: String = "Legacy"
                override var date_upload: Long = 0L
                override var chapter_number: Float = 2f
                override var scanlator: String? = null
                override var memo: JsonObject = JsonObject(emptyMap())
            }
        assertNull(legacySourceChapter.thumbnail_url)
        val copied = ChapterImpl().apply { copyFrom(legacySourceChapter) }
        assertNull(copied.thumbnail_url)
        assertNull(legacySourceChapter.toChapter().thumbnail_url)

        val roundtripped = ChapterImpl().apply { copyFrom(chapter) }
        assertEquals(thumbUrl, roundtripped.thumbnail_url)
        assertEquals(thumbUrl, chapter.toChapter().thumbnail_url)
    }

    @Test
    fun backupChapterRichMetadataTag803RoundtripsAndMergesOnRestore() {
        val richChapter =
            ChapterImpl().apply {
                url = "/ch/ex"
                name = "Special"
                read = true
                bookmark = true
                last_page_read = 14
                pages_left = 0
                thumbnail = SChapter.Thumbnail("https://cdn.example.com/ex.webp", 1.5)
                volume = "3"
                number = "EX"
                language = "en"
                note = "Restored note"
                stats = SChapter.Stats(views = 1_200L, likes = 88L)
                hasMusic = true
                contentAccess = SChapter.ContentAccess.Locked
                memo = JsonObject(mapOf("src" to JsonPrimitive("backup")))
            }

        val encoded = ProtoBuf.encodeToByteArray(BackupChapter.copyFrom(richChapter))
        val decoded = ProtoBuf.decodeFromByteArray<BackupChapter>(encoded)
        assertEquals(decoded.richMetadata, ProtoBuf.decodeFromByteArray<RichMetadataTagProbe>(encoded).richMetadata)

        val restoredFromBackup = decoded.toChapterImpl()
        assertEquals(SChapter.Thumbnail("https://cdn.example.com/ex.webp", 1.5), restoredFromBackup.thumbnail)
        assertEquals("3", restoredFromBackup.volume)
        assertEquals("EX", restoredFromBackup.number)
        assertEquals(-1f, restoredFromBackup.chapter_number, 0.0001f)
        assertEquals("en", restoredFromBackup.language)
        assertEquals("Restored note", restoredFromBackup.note)
        assertEquals(SChapter.Stats(views = 1_200L, likes = 88L), restoredFromBackup.stats)
        assertTrue(restoredFromBackup.hasMusic)
        assertEquals(SChapter.ContentAccess.Locked, restoredFromBackup.contentAccess)
        assertEquals(JsonObject(mapOf("src" to JsonPrimitive("backup"))), restoredFromBackup.memo)

        val legacyBytes = ProtoBuf.encodeToByteArray(LegacyChapterProbe(url = "/ch/legacy", name = "Legacy"))
        assertEquals("{}", ProtoBuf.decodeFromByteArray<BackupChapter>(legacyBytes).richMetadata)

        val existingDbChapter =
            ChapterImpl().apply {
                id = 55L
                manga_id = 9L
                url = "/ch/ex"
                name = "Special"
                chapter_number = -1f
                read = false
                bookmark = false
                last_page_read = 3
                pages_left = 11
            }

        BackupRestorer.mergeBackupChapterWithDb(restoredFromBackup, existingDbChapter)
        assertEquals(55L, restoredFromBackup.id)
        assertTrue(restoredFromBackup.read)
        assertTrue(restoredFromBackup.bookmark)
        assertEquals(14, restoredFromBackup.last_page_read)
        assertEquals(SChapter.Thumbnail("https://cdn.example.com/ex.webp", 1.5), restoredFromBackup.thumbnail)
        assertEquals("3", restoredFromBackup.volume)
        assertEquals("EX", restoredFromBackup.number)
        assertEquals("en", restoredFromBackup.language)
        assertEquals("Restored note", restoredFromBackup.note)
        assertEquals(SChapter.Stats(views = 1_200L, likes = 88L), restoredFromBackup.stats)
        assertTrue(restoredFromBackup.hasMusic)
        assertEquals(SChapter.ContentAccess.Locked, restoredFromBackup.contentAccess)
        assertEquals(JsonObject(mapOf("src" to JsonPrimitive("backup"))), restoredFromBackup.memo)
    }

    @Test
    fun backupExtensionStoreTag106AndBackupSourceLanguageTag3RoundtripAndMerge() {
        val meta =
            RepoMetadata(
                name = "Store One",
                website = "https://one.example.com",
                discordUrl = "https://discord.gg/one",
                iconUrl = "https://one.example.com/icon.png",
                badgeLabel = "Main",
                signingKey = "deadbeef",
            )
        val store = BackupExtensionStore.fromRepo("https://one.example.com/repo.json", meta)
        assertEquals(meta, store.toRepoMetadata())

        val source = BackupSource(name = "Sample Source", sourceId = 777L, language = "en")
        val backup =
            Backup(
                backupManga = emptyList(),
                backupSources = listOf(source),
                backupExtensionStores = listOf(store),
            )
        assertTrue(BackupFileValidator.hasRestorableContent(Backup(emptyList(), backupExtensionStores = listOf(store))))

        val encoded = ProtoBuf.encodeToByteArray(backup)
        val decoded = ProtoBuf.decodeFromByteArray<Backup>(encoded)
        assertEquals(listOf(store), decoded.backupExtensionStores)
        assertEquals(listOf(source), decoded.backupSources)

        val probed = ProtoBuf.decodeFromByteArray<ExtensionStoreAndSourceTagProbe>(encoded)
        assertEquals("https://one.example.com/repo.json", probed.backupExtensionStores.single().indexUrl)
        assertEquals("deadbeef", probed.backupExtensionStores.single().signingKey)
        assertEquals("https://one.example.com", probed.backupExtensionStores.single().contactWebsite)
        assertEquals("en", probed.backupSources.single().language)

        val legacySourceBytes = ProtoBuf.encodeToByteArray(LegacySourceProbe(name = "Legacy", sourceId = 5L))
        assertEquals("", ProtoBuf.decodeFromByteArray<BackupSource>(legacySourceBytes).language)

        val existingMeta = RepoMetadata(name = "Keep Local", website = "https://local.example.com")
        val (mergedRepos, mergedMeta) =
            BackupRestorer.mergeExtensionStores(
                existingRepos = setOf("https://local.example.com/repo.json", "https://nometa.example.com/repo.json"),
                existingMetadata = mapOf("https://local.example.com/repo.json" to existingMeta),
                stores =
                    listOf(
                        store,
                        BackupExtensionStore.fromRepo(
                            "https://local.example.com/repo.json",
                            RepoMetadata(name = "Should Not Override", website = "https://override.example.com"),
                        ),
                        BackupExtensionStore.fromRepo(
                            "https://nometa.example.com/repo.json",
                            RepoMetadata(name = "Filled", website = "https://nometa.example.com"),
                        ),
                        BackupExtensionStore(indexUrl = "   "),
                    ),
            )
        assertEquals(
            setOf(
                "https://local.example.com/repo.json",
                "https://nometa.example.com/repo.json",
                "https://one.example.com/repo.json",
            ),
            mergedRepos,
        )
        assertEquals(existingMeta, mergedMeta["https://local.example.com/repo.json"])
        assertEquals("Filled", mergedMeta["https://nometa.example.com/repo.json"]?.name)
        assertEquals(meta, mergedMeta["https://one.example.com/repo.json"])
    }

    @Test
    fun backupHistoryDeduplicationPruningAndCustomStatusRoundtripWork() {
        val mergedHistory =
            BackupRestorer.mergeBackupHistory(
                brokenHistory =
                    listOf(
                        BrokenBackupHistory(url = "/ch/1", lastRead = 500L, readDuration = 120L),
                        BrokenBackupHistory(url = "/ch/2", lastRead = 200L, readDuration = 30L),
                    ),
                history =
                    listOf(
                        BackupHistory(url = "/ch/1", lastRead = 900L, readDuration = 80L),
                        BackupHistory(url = "/ch/3", lastRead = 300L, readDuration = 40L),
                    ),
            )
        assertEquals(
            listOf(
                BackupHistory(url = "/ch/1", lastRead = 900L, readDuration = 120L),
                BackupHistory(url = "/ch/2", lastRead = 200L, readDuration = 30L),
                BackupHistory(url = "/ch/3", lastRead = 300L, readDuration = 40L),
            ),
            mergedHistory,
        )

        val names = listOf("a_2025-01-01.akabk", "a_2025-01-02.akabk", "a_2025-01-03.akabk", "a_2025-01-04.akabk")
        assertEquals(
            listOf("a_2025-01-03.akabk", "a_2025-01-02.akabk", "a_2025-01-01.akabk"),
            selectBackupsToPrune(names, newBackupName = "a_2025-01-04.akabk", numberOfBackups = 0),
        )
        assertEquals(
            listOf("a_2025-01-03.akabk", "a_2025-01-02.akabk", "a_2025-01-01.akabk"),
            selectBackupsToPrune(names, newBackupName = "a_2025-01-04.akabk", numberOfBackups = 1),
        )
        assertEquals(
            listOf("a_2025-01-02.akabk", "a_2025-01-01.akabk"),
            selectBackupsToPrune(names, newBackupName = "a_2025-01-04.akabk", numberOfBackups = 2),
        )

        val noCustom = BackupManga(source = 1L, url = "/m")
        assertEquals(-1, noCustom.customStatus)
        assertNull(noCustom.getCustomMangaInfo())

        val unknownStatusManga = BackupManga(source = 1L, url = "/m", customStatus = SManga.UNKNOWN)
        val decodedUnknown = ProtoBuf.decodeFromByteArray<BackupManga>(ProtoBuf.encodeToByteArray(unknownStatusManga))
        assertEquals(SManga.UNKNOWN, decodedUnknown.customStatus)
        assertEquals(SManga.UNKNOWN, decodedUnknown.getCustomMangaInfo()?.status)
        assertNull(decodedUnknown.getCustomMangaInfo()?.title)

        val blankTitleAuthorOnly = BackupManga(source = 1L, url = "/m", customTitle = "   ", customAuthor = "A", customStatus = -1)
        val decodedAuthorOnly = ProtoBuf.decodeFromByteArray<BackupManga>(ProtoBuf.encodeToByteArray(blankTitleAuthorOnly))
        val customInfo = decodedAuthorOnly.getCustomMangaInfo()
        assertNull(customInfo?.title)
        assertEquals("A", customInfo?.author)
        assertNull(customInfo?.status)
    }

    @Serializable
    private data class ThumbnailTagProbe(
        @ProtoNumber(1) val url: String,
        @ProtoNumber(2) val name: String,
        @ProtoNumber(21) val thumbnailUrl: String? = null,
    )

    @Serializable
    private data class RichMetadataTagProbe(
        @ProtoNumber(1) val url: String,
        @ProtoNumber(2) val name: String,
        @ProtoNumber(803) val richMetadata: String = "{}",
    )

    @Serializable
    private data class LegacyChapterProbe(
        @ProtoNumber(1) val url: String,
        @ProtoNumber(2) val name: String,
    )

    @Serializable
    private data class ExtensionStoreProbe(
        @ProtoNumber(1) val indexUrl: String,
        @ProtoNumber(4) val contactWebsite: String = "",
        @ProtoNumber(5) val signingKey: String = "",
    )

    @Serializable
    private data class SourceLanguageProbe(
        @ProtoNumber(1) val name: String = "",
        @ProtoNumber(2) val sourceId: Long,
        @ProtoNumber(3) val language: String = "",
    )

    @Serializable
    private data class ExtensionStoreAndSourceTagProbe(
        @ProtoNumber(101) val backupSources: List<SourceLanguageProbe> = emptyList(),
        @ProtoNumber(106) val backupExtensionStores: List<ExtensionStoreProbe> = emptyList(),
    )

    @Serializable
    private data class LegacySourceProbe(
        @ProtoNumber(1) val name: String = "",
        @ProtoNumber(2) val sourceId: Long,
    )
}
