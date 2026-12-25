package app.akaread.data.storage

import android.content.Context
import androidx.core.net.toUri
import app.akaread.util.storage.DiskUtil
import com.hippo.unifile.UniFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn

class StorageManager(
    scope: CoroutineScope,
    baseStorageDirectoryChanges: Flow<String>,
    private val getBaseStorageDirectoryUri: () -> String,
    private val resolveDir: (String) -> UniFile?,
    private val resolveLegacyDownloadsDir: () -> UniFile?,
    private val resolveLegacyBackupsDir: () -> UniFile?,
    private val onCreateNoMediaFile: (UniFile?) -> Unit,
    private val createChildDir: (UniFile, String) -> UniFile? = { parent, name -> parent.createDirectory(name) },
    backupsDirectoryChanges: Flow<String> = emptyFlow(),
    private val getBackupsDirectoryUri: () -> String = { "" },
) {
    constructor(
        context: Context,
        baseStorageDirProvider: () -> String,
        baseStorageDirChanges: Flow<String>,
        legacyDownloadsDirProvider: () -> String,
        legacyBackupsDirProvider: () -> String,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        backupsDirProvider: () -> String = { "" },
        backupsDirChanges: Flow<String> = emptyFlow(),
    ) : this(
        scope = scope,
        baseStorageDirectoryChanges = baseStorageDirChanges,
        getBaseStorageDirectoryUri = baseStorageDirProvider,
        resolveDir = { uri ->
            uri.takeIf { it.isNotBlank() }?.let {
                try {
                    UniFile.fromUri(context, it.toUri())?.takeIf { dir -> dir.exists() }
                } catch (_: SecurityException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        },
        resolveLegacyDownloadsDir = {
            try {
                legacyDownloadsDirProvider()
                    .takeIf { it.isNotBlank() }
                    ?.let { UniFile.fromUri(context, it.toUri()) }
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        },
        resolveLegacyBackupsDir = {
            try {
                legacyBackupsDirProvider()
                    .takeIf { it.isNotBlank() }
                    ?.let { UniFile.fromUri(context, it.toUri()) }
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        },
        onCreateNoMediaFile = { dir -> DiskUtil.createNoMediaFile(dir, context) },
        backupsDirectoryChanges = backupsDirChanges,
        getBackupsDirectoryUri = backupsDirProvider,
    )

    private val lock = Any()
    private var baseDirInitialized = false
    private var baseDir: UniFile? = null
    private var backupsDirInitialized = false
    private var backupsDir: UniFile? = null

    // On SAF, createDirectory lists the whole base directory to find an existing child, so a resolved child
    // is reused while it's under the current base directory and still exists; it can be deleted outside the app.
    private val childDirectories = mutableMapOf<String, Pair<UniFile, UniFile>>()

    private val _changes: Channel<Unit> = Channel(Channel.UNLIMITED)
    val changes: SharedFlow<Unit> =
        _changes
            .receiveAsFlow()
            .shareIn(scope, SharingStarted.Lazily, 1)

    init {
        baseStorageDirectoryChanges
            .drop(1)
            .distinctUntilChanged()
            .onEach { uri ->
                try {
                    val parent = resolveBaseDir(uri)
                    synchronized(lock) {
                        baseDir = parent
                        baseDirInitialized = true
                        childDirectories.clear()
                    }
                    if (parent != null) {
                        getOrCreateChildDirectory(parent, AUTOMATIC_BACKUPS_PATH)
                        getOrCreateChildDirectory(parent, LOCAL_SOURCE_PATH, createNoMedia = true)
                        getOrCreateChildDirectory(parent, DOWNLOADS_PATH, createNoMedia = true)
                    }
                    _changes.send(Unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: SecurityException) {
                    synchronized(lock) {
                        baseDir = null
                        baseDirInitialized = true
                        childDirectories.clear()
                    }
                    _changes.send(Unit)
                } catch (_: IllegalArgumentException) {
                    synchronized(lock) {
                        baseDir = null
                        baseDirInitialized = true
                        childDirectories.clear()
                    }
                    _changes.send(Unit)
                }
            }.launchIn(scope)

        backupsDirectoryChanges
            .drop(1)
            .distinctUntilChanged()
            .onEach { uri ->
                try {
                    val resolved = resolveBaseDir(uri)
                    synchronized(lock) {
                        backupsDir = resolved
                        backupsDirInitialized = true
                    }
                    _changes.send(Unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: SecurityException) {
                    synchronized(lock) {
                        backupsDir = null
                        backupsDirInitialized = true
                    }
                    _changes.send(Unit)
                } catch (_: IllegalArgumentException) {
                    synchronized(lock) {
                        backupsDir = null
                        backupsDirInitialized = true
                    }
                    _changes.send(Unit)
                }
            }.launchIn(scope)
    }

    private fun resolveBaseDir(uri: String): UniFile? =
        uri.takeIf { it.isNotBlank() }?.let {
            try {
                resolveDir(it)
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }

    private fun currentBaseDir(): UniFile? =
        synchronized(lock) {
            if (!baseDirInitialized) {
                baseDir = resolveBaseDir(getBaseStorageDirectoryUri())
                baseDirInitialized = true
            }
            baseDir
        }

    private fun currentBackupsDir(): UniFile? =
        synchronized(lock) {
            val cached = backupsDir
            if (!backupsDirInitialized || (cached != null && !cached.exists())) {
                backupsDir = resolveBaseDir(getBackupsDirectoryUri())
                backupsDirInitialized = true
            }
            backupsDir
        }

    fun getBaseDirectory(): UniFile? = currentBaseDir()

    fun getSeparateBackupsDirectory(): UniFile? = currentBackupsDir()

    fun getAutomaticBackupsDirectory(): UniFile? {
        currentBackupsDir()?.let { return it }
        val parent = currentBaseDir() ?: return resolveLegacyBackupsDir()
        return getOrCreateChildDirectory(parent, AUTOMATIC_BACKUPS_PATH)
    }

    fun getDownloadsDirectory(): UniFile? {
        val parent = currentBaseDir() ?: return resolveLegacyDownloadsDir()
        return getOrCreateChildDirectory(parent, DOWNLOADS_PATH, createNoMedia = true)
    }

    fun getLocalSourceDirectory(): UniFile? {
        val parent = currentBaseDir() ?: return null
        return getOrCreateChildDirectory(parent, LOCAL_SOURCE_PATH, createNoMedia = true)
    }

    fun getExportsDirectory(): UniFile? {
        val parent = currentBaseDir() ?: return null
        return getOrCreateChildDirectory(parent, EXPORTS_PATH, createNoMedia = true)
    }

    private fun getOrCreateChildDirectory(
        parent: UniFile,
        name: String,
        createNoMedia: Boolean = false,
    ): UniFile? {
        return try {
            synchronized(lock) {
                childDirectories[name]
                    ?.takeIf { (cachedParent, directory) -> cachedParent === parent && directory.exists() }
                    ?.let { (_, directory) -> return directory }
            }
            createChildDir(parent, name)?.also { directory ->
                val stored =
                    synchronized(lock) {
                        if (baseDir === parent) {
                            childDirectories[name] = parent to directory
                            true
                        } else {
                            false
                        }
                    }
                if (stored && createNoMedia) {
                    onCreateNoMediaFile(directory)
                }
            }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    companion object {
        const val AUTOMATIC_BACKUPS_PATH = "autobackup"
        const val DOWNLOADS_PATH = "downloads"
        const val LOCAL_SOURCE_PATH = "local"
        const val EXPORTS_PATH = "exports"
    }
}
