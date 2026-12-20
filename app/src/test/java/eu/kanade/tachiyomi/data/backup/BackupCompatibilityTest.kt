package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import eu.kanade.tachiyomi.data.backup.models.BackupChapter
import eu.kanade.tachiyomi.data.backup.models.BackupExtensionStore
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.models.BackupPreference
import eu.kanade.tachiyomi.data.backup.models.BackupSource
import eu.kanade.tachiyomi.data.backup.models.BackupSourcePreferences
import eu.kanade.tachiyomi.data.backup.models.BackupTracking
import eu.kanade.tachiyomi.data.backup.models.BooleanPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.StringSetPreferenceValue
import eu.kanade.tachiyomi.data.database.models.CategoryImpl
import eu.kanade.tachiyomi.data.database.models.ChapterImpl
import eu.kanade.tachiyomi.data.database.models.TrackImpl
import eu.kanade.tachiyomi.data.preference.Preference
import eu.kanade.tachiyomi.data.preference.PreferenceKeys
import eu.kanade.tachiyomi.data.track.TrackPreferences
import eu.kanade.tachiyomi.extension.model.RepoMetadata
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.toChapter
import eu.kanade.tachiyomi.util.BackupUtil
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.json.JsonObject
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
        assertFalse(BackupConst.isAppPreference("__APP_STATE_custom_key"))
        assertTrue(BackupConst.isAppState(PreferenceKeys.lastAutoBackupTimestamp))
        assertTrue(BackupConst.isAppState(PreferenceKeys.skipUpdateVersion))
        assertTrue(BackupConst.isAppState("__APP_STATE_custom_key"))
        assertTrue(BackupConst.isAppPreference(PreferenceKeys.dohProvider))
        assertFalse(BackupConst.isAppState(PreferenceKeys.dohProvider))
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

    @Serializable
    private data class ThumbnailTagProbe(
        @ProtoNumber(1) val url: String,
        @ProtoNumber(2) val name: String,
        @ProtoNumber(21) val thumbnailUrl: String? = null,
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
