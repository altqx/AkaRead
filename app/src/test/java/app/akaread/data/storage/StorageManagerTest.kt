package app.akaread.data.storage

import app.akaread.data.backup.BackupConst
import app.akaread.data.preference.PreferenceKeys
import com.hippo.unifile.UniFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageManagerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun localSourceFileSystemUsesUnifiedDirectoryWithLegacyFallback() {
        val unifiedLocal = tempFolder.newFolder("unified_local")
        val legacyLocal = tempFolder.newFolder("legacy_local")
        val unifiedManga = File(unifiedLocal, "UnifiedManga").apply { mkdirs() }
        File(unifiedManga, "ch1.cbz").writeText("cbz")
        File(unifiedLocal, "not_a_dir.txt").writeText("file")
        val legacyManga = File(legacyLocal, "LegacyManga").apply { mkdirs() }
        File(legacyManga, "ch2.cbz").writeText("cbz")

        val unifiedFs =
            LocalSourceFileSystem(
                getUnifiedBaseDirectory = { UniFile.fromFile(unifiedLocal) },
                getLegacyBaseDirectories = { listOfNotNull(UniFile.fromFile(legacyLocal)) },
                findDirectory = { parent, name ->
                    File(parent.filePath!!, name)
                        .takeIf { it.isDirectory }
                        ?.let { UniFile.fromFile(it) }
                },
            )

        assertEquals(unifiedLocal.absolutePath, unifiedFs.getBaseDirectory()?.filePath)
        assertEquals(
            listOf(unifiedLocal.absolutePath, legacyLocal.absolutePath),
            unifiedFs.getAllBaseDirectories().map { it.filePath },
        )
        assertEquals(
            setOf("UnifiedManga", "not_a_dir.txt"),
            unifiedFs.getFilesInBaseDirectory().mapNotNull { it.name }.toSet(),
        )
        assertEquals(unifiedManga.absolutePath, unifiedFs.getMangaDirectory("UnifiedManga")?.filePath)
        assertEquals(listOf("ch1.cbz"), unifiedFs.getFilesInMangaDirectory("UnifiedManga").mapNotNull { it.name })
        assertEquals(legacyManga.absolutePath, unifiedFs.getMangaDirectory("LegacyManga")?.filePath)
        assertEquals(listOf("ch2.cbz"), unifiedFs.getFilesInMangaDirectory("LegacyManga").mapNotNull { it.name })
        assertNull(unifiedFs.getMangaDirectory("not_a_dir.txt"))

        val legacyOnlyFs =
            LocalSourceFileSystem(
                getUnifiedBaseDirectory = { null },
                getLegacyBaseDirectories = { listOfNotNull(UniFile.fromFile(legacyLocal)) },
                findDirectory = { parent, name ->
                    File(parent.filePath!!, name)
                        .takeIf { it.isDirectory }
                        ?.let { UniFile.fromFile(it) }
                },
            )
        assertEquals(legacyLocal.absolutePath, legacyOnlyFs.getBaseDirectory()?.filePath)
        assertEquals(legacyManga.absolutePath, legacyOnlyFs.getMangaDirectory("LegacyManga")?.filePath)
    }

    @Test
    fun baseStorageDirectoryIsExcludedFromBackupPreferences() {
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.baseStorageDirectory))
    }
}
