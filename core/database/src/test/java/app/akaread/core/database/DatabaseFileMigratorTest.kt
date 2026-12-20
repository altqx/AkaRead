package app.akaread.core.database

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DatabaseFileMigratorTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun migratesLegacyDatabaseAndSidecarsThenDeletesLegacyFiles() {
        val dbDir = tempFolder.newFolder("databases")
        val mainBytes = byteArrayOf(1, 2, 3, 4, 5)
        val walBytes = byteArrayOf(10, 20, 30)
        val shmBytes = byteArrayOf(7, 8)
        val journalBytes = byteArrayOf(9, 9, 9)

        File(dbDir, "tachiyomi.db").writeBytes(mainBytes)
        File(dbDir, "tachiyomi.db-wal").writeBytes(walBytes)
        File(dbDir, "tachiyomi.db-shm").writeBytes(shmBytes)
        File(dbDir, "tachiyomi.db-journal").writeBytes(journalBytes)

        val migrated = DatabaseFileMigrator.migrateDatabaseFiles(dbDir)

        assertTrue(migrated)
        assertArrayEquals(mainBytes, File(dbDir, "akaread.db").readBytes())
        assertArrayEquals(walBytes, File(dbDir, "akaread.db-wal").readBytes())
        assertArrayEquals(shmBytes, File(dbDir, "akaread.db-shm").readBytes())
        assertArrayEquals(journalBytes, File(dbDir, "akaread.db-journal").readBytes())
        assertFalse(File(dbDir, "tachiyomi.db").exists())
        assertFalse(File(dbDir, "tachiyomi.db-wal").exists())
        assertFalse(File(dbDir, "tachiyomi.db-shm").exists())
        assertFalse(File(dbDir, "tachiyomi.db-journal").exists())
        assertTrue(dbDir.listFiles().orEmpty().none { it.name.endsWith(".migrating") })
    }

    @Test
    fun returnsFalseAndPreservesBothFilesWhenTargetAlreadyExists() {
        val dbDir = tempFolder.newFolder("databases")
        val legacyBytes = byteArrayOf(1, 2, 3)
        val targetBytes = byteArrayOf(9, 8, 7, 6)

        File(dbDir, "tachiyomi.db").writeBytes(legacyBytes)
        File(dbDir, "akaread.db").writeBytes(targetBytes)

        val migrated = DatabaseFileMigrator.migrateDatabaseFiles(dbDir)

        assertFalse(migrated)
        assertArrayEquals(legacyBytes, File(dbDir, "tachiyomi.db").readBytes())
        assertArrayEquals(targetBytes, File(dbDir, "akaread.db").readBytes())
    }

    @Test
    fun returnsFalseOnFreshInstallAndRecoversFromStaleTempFile() {
        val dbDir = tempFolder.newFolder("databases")
        assertFalse(DatabaseFileMigrator.migrateDatabaseFiles(dbDir))

        val legacyBytes = byteArrayOf(4, 5, 6, 7)
        File(dbDir, "tachiyomi.db").writeBytes(legacyBytes)
        File(dbDir, "akaread.db.migrating").writeBytes(byteArrayOf(0))

        assertTrue(DatabaseFileMigrator.migrateDatabaseFiles(dbDir))
        assertArrayEquals(legacyBytes, File(dbDir, "akaread.db").readBytes())
        assertFalse(File(dbDir, "tachiyomi.db").exists())
        assertFalse(File(dbDir, "akaread.db.migrating").exists())
    }
}
