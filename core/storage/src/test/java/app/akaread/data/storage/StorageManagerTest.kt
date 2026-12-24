package app.akaread.data.storage

import com.hippo.unifile.UniFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class StorageManagerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun fallsBackToLegacyDirectoriesWhenBaseStorageIsUnsetOrMissing() {
        val legacyDownloads = tempFolder.newFolder("legacy_downloads")
        val legacyBackups = tempFolder.newFolder("legacy_backups")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val emptyUriFlow = MutableStateFlow("")
            val unsetManager = createManager(scope, emptyUriFlow, legacyDownloads, legacyBackups)
            assertNull(unsetManager.getBaseDirectory())
            assertEquals(legacyDownloads.absolutePath, unsetManager.getDownloadsDirectory()?.filePath)
            assertEquals(legacyBackups.absolutePath, unsetManager.getAutomaticBackupsDirectory()?.filePath)
            assertNull(unsetManager.getLocalSourceDirectory())

            val missingPath = File(tempFolder.root, "does_not_exist").absolutePath
            val missingUriFlow = MutableStateFlow(missingPath)
            val missingManager = createManager(scope, missingUriFlow, legacyDownloads, legacyBackups)
            assertNull(missingManager.getBaseDirectory())
            assertEquals(legacyDownloads.absolutePath, missingManager.getDownloadsDirectory()?.filePath)
            assertEquals(legacyBackups.absolutePath, missingManager.getAutomaticBackupsDirectory()?.filePath)
            assertNull(missingManager.getLocalSourceDirectory())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun createsCachesAndRevalidatesChildDirectoriesAndNoMedia() {
        val baseDir = tempFolder.newFolder("unified")
        val legacyDownloads = tempFolder.newFolder("legacy_downloads")
        val legacyBackups = tempFolder.newFolder("legacy_backups")
        val createdCalls = mutableListOf<String>()
        val noMediaPaths = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val uriFlow = MutableStateFlow(baseDir.absolutePath)
            val manager =
                createManager(
                    scope = scope,
                    uriFlow = uriFlow,
                    legacyDownloads = legacyDownloads,
                    legacyBackups = legacyBackups,
                    onCreateChild = { createdCalls += it },
                    onNoMedia = { it?.filePath?.let(noMediaPaths::add) },
                )

            val downloads = manager.getDownloadsDirectory()!!
            val backups = manager.getAutomaticBackupsDirectory()!!
            val local = manager.getLocalSourceDirectory()!!

            assertEquals(File(baseDir, StorageManager.DOWNLOADS_PATH).absolutePath, downloads.filePath)
            assertEquals(File(baseDir, StorageManager.AUTOMATIC_BACKUPS_PATH).absolutePath, backups.filePath)
            assertEquals(File(baseDir, StorageManager.LOCAL_SOURCE_PATH).absolutePath, local.filePath)
            assertEquals(
                listOf(
                    StorageManager.DOWNLOADS_PATH,
                    StorageManager.AUTOMATIC_BACKUPS_PATH,
                    StorageManager.LOCAL_SOURCE_PATH,
                ),
                createdCalls,
            )
            assertEquals(listOf(downloads.filePath, local.filePath), noMediaPaths)

            assertEquals(downloads.filePath, manager.getDownloadsDirectory()?.filePath)
            assertEquals(backups.filePath, manager.getAutomaticBackupsDirectory()?.filePath)
            assertEquals(local.filePath, manager.getLocalSourceDirectory()?.filePath)
            assertEquals(3, createdCalls.size)

            File(downloads.filePath!!).deleteRecursively()
            val recreatedDownloads = manager.getDownloadsDirectory()!!
            assertTrue(recreatedDownloads.exists())
            assertEquals(downloads.filePath, recreatedDownloads.filePath)
            assertEquals(4, createdCalls.size)
            assertEquals(listOf(downloads.filePath, local.filePath, downloads.filePath), noMediaPaths)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun invalidatesCacheAndEmitsChangeWhenBaseDirectoryChanges() {
        val baseA = tempFolder.newFolder("base_a")
        val baseB = tempFolder.newFolder("base_b")
        val legacyDownloads = tempFolder.newFolder("legacy_downloads")
        val legacyBackups = tempFolder.newFolder("legacy_backups")
        val noMediaPaths = mutableListOf<String>()
        val changeCount = AtomicInteger(0)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val uriFlow = MutableStateFlow(baseA.absolutePath)
            val manager =
                createManager(
                    scope = scope,
                    uriFlow = uriFlow,
                    legacyDownloads = legacyDownloads,
                    legacyBackups = legacyBackups,
                    onNoMedia = { it?.filePath?.let(noMediaPaths::add) },
                )
            manager.changes.onEach { changeCount.incrementAndGet() }.launchIn(scope)

            assertEquals(File(baseA, StorageManager.DOWNLOADS_PATH).absolutePath, manager.getDownloadsDirectory()?.filePath)
            assertEquals(0, changeCount.get())

            noMediaPaths.clear()
            uriFlow.value = baseB.absolutePath

            assertEquals(1, changeCount.get())
            assertEquals(baseB.absolutePath, manager.getBaseDirectory()?.filePath)
            assertEquals(File(baseB, StorageManager.DOWNLOADS_PATH).absolutePath, manager.getDownloadsDirectory()?.filePath)
            assertEquals(File(baseB, StorageManager.AUTOMATIC_BACKUPS_PATH).absolutePath, manager.getAutomaticBackupsDirectory()?.filePath)
            assertEquals(File(baseB, StorageManager.LOCAL_SOURCE_PATH).absolutePath, manager.getLocalSourceDirectory()?.filePath)
            assertEquals(
                setOf(
                    File(baseB, StorageManager.LOCAL_SOURCE_PATH).absolutePath,
                    File(baseB, StorageManager.DOWNLOADS_PATH).absolutePath,
                ),
                noMediaPaths.toSet(),
            )

            uriFlow.value = ""
            assertEquals(2, changeCount.get())
            assertNull(manager.getBaseDirectory())
            assertEquals(legacyDownloads.absolutePath, manager.getDownloadsDirectory()?.filePath)
            assertEquals(legacyBackups.absolutePath, manager.getAutomaticBackupsDirectory()?.filePath)
            assertNull(manager.getLocalSourceDirectory())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun survivesRevokedSafPermissionsWithoutKillingDirectoryChangeCollector() {
        val validBase = tempFolder.newFolder("valid_base")
        val legacyDownloads = tempFolder.newFolder("legacy_downloads_saf")
        val legacyBackups = tempFolder.newFolder("legacy_backups_saf")
        val changeCount = AtomicInteger(0)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val uriFlow = MutableStateFlow("revoked://initial")
            val manager =
                StorageManager(
                    scope = scope,
                    baseStorageDirectoryChanges = uriFlow,
                    getBaseStorageDirectoryUri = { uriFlow.value },
                    resolveDir = { uri ->
                        if (uri.startsWith("revoked://")) throw SecurityException("Permission revoked")
                        File(uri).takeIf { it.isDirectory }?.let { UniFile.fromFile(it) }
                    },
                    resolveLegacyDownloadsDir = { UniFile.fromFile(legacyDownloads) },
                    resolveLegacyBackupsDir = { UniFile.fromFile(legacyBackups) },
                    onCreateNoMediaFile = {},
                    createChildDir = { parent, name ->
                        if (name == StorageManager.AUTOMATIC_BACKUPS_PATH) {
                            throw SecurityException("Child permission revoked")
                        }
                        val child = File(parent.filePath!!, name)
                        if (child.isDirectory || child.mkdirs()) UniFile.fromFile(child) else null
                    },
                )
            manager.changes.onEach { changeCount.incrementAndGet() }.launchIn(scope)

            assertNull(manager.getBaseDirectory())
            assertEquals(legacyDownloads.absolutePath, manager.getDownloadsDirectory()?.filePath)

            uriFlow.value = "revoked://second"
            assertEquals(1, changeCount.get())
            assertNull(manager.getBaseDirectory())

            uriFlow.value = validBase.absolutePath
            assertEquals(2, changeCount.get())
            assertEquals(validBase.absolutePath, manager.getBaseDirectory()?.filePath)
            assertNull(manager.getAutomaticBackupsDirectory())
            assertEquals(File(validBase, StorageManager.DOWNLOADS_PATH).absolutePath, manager.getDownloadsDirectory()?.filePath)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun separateBackupsDirectoryOverridesBaseStorageAndFallsBackWhenUnset() {
        val baseDir = tempFolder.newFolder("unified_root")
        val separateBackups = tempFolder.newFolder("syncthing_backups")
        val legacyDownloads = tempFolder.newFolder("legacy_dl")
        val legacyBackups = tempFolder.newFolder("legacy_bk")
        val changeCount = AtomicInteger(0)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val baseFlow = MutableStateFlow(baseDir.absolutePath)
            val backupsFlow = MutableStateFlow(separateBackups.absolutePath)
            val manager =
                StorageManager(
                    scope = scope,
                    baseStorageDirectoryChanges = baseFlow,
                    getBaseStorageDirectoryUri = { baseFlow.value },
                    resolveDir = { path -> File(path).takeIf { it.isDirectory }?.let { UniFile.fromFile(it) } },
                    resolveLegacyDownloadsDir = { UniFile.fromFile(legacyDownloads) },
                    resolveLegacyBackupsDir = { UniFile.fromFile(legacyBackups) },
                    onCreateNoMediaFile = {},
                    createChildDir = { parent, name ->
                        val child = File(parent.filePath!!, name)
                        if (child.isDirectory || child.mkdirs()) UniFile.fromFile(child) else null
                    },
                    backupsDirectoryChanges = backupsFlow,
                    getBackupsDirectoryUri = { backupsFlow.value },
                )
            manager.changes.onEach { changeCount.incrementAndGet() }.launchIn(scope)

            assertEquals(separateBackups.absolutePath, manager.getAutomaticBackupsDirectory()?.filePath)
            assertEquals(File(baseDir, StorageManager.DOWNLOADS_PATH).absolutePath, manager.getDownloadsDirectory()?.filePath)

            backupsFlow.value = ""
            assertEquals(1, changeCount.get())
            assertNull(manager.getSeparateBackupsDirectory())
            assertEquals(
                File(baseDir, StorageManager.AUTOMATIC_BACKUPS_PATH).absolutePath,
                manager.getAutomaticBackupsDirectory()?.filePath,
            )
            assertEquals(File(baseDir, StorageManager.DOWNLOADS_PATH).absolutePath, manager.getDownloadsDirectory()?.filePath)
        } finally {
            scope.cancel()
        }
    }

    private fun createManager(
        scope: CoroutineScope,
        uriFlow: MutableStateFlow<String>,
        legacyDownloads: File,
        legacyBackups: File,
        onCreateChild: (String) -> Unit = {},
        onNoMedia: (UniFile?) -> Unit = {},
    ): StorageManager =
        StorageManager(
            scope = scope,
            baseStorageDirectoryChanges = uriFlow,
            getBaseStorageDirectoryUri = { uriFlow.value },
            resolveDir = { path -> File(path).takeIf { it.isDirectory }?.let { UniFile.fromFile(it) } },
            resolveLegacyDownloadsDir = { UniFile.fromFile(legacyDownloads) },
            resolveLegacyBackupsDir = { UniFile.fromFile(legacyBackups) },
            onCreateNoMediaFile = onNoMedia,
            createChildDir = { parent, name ->
                onCreateChild(name)
                val child = File(parent.filePath!!, name)
                if (child.isDirectory || child.mkdirs()) UniFile.fromFile(child) else null
            },
        )
}
