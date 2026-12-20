package eu.kanade.tachiyomi.data.storage

import android.content.Context
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import java.util.concurrent.ConcurrentHashMap

class StorageManager internal constructor(
    scope: CoroutineScope,
    baseStorageDirectoryChanges: Flow<String>,
    private val getBaseStorageDirectoryUri: () -> String,
    private val resolveDir: (String) -> UniFile?,
    private val resolveLegacyDownloadsDir: () -> UniFile?,
    private val resolveLegacyBackupsDir: () -> UniFile?,
    private val onCreateNoMediaFile: (UniFile?) -> Unit,
    private val createChildDir: (UniFile, String) -> UniFile? = { parent, name -> parent.createDirectory(name) },
) {
    constructor(
        context: Context,
        preferences: PreferencesHelper,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    ) : this(
        scope = scope,
        baseStorageDirectoryChanges = preferences.baseStorageDirectory().asFlow(),
        getBaseStorageDirectoryUri = { preferences.baseStorageDirectory().get() },
        resolveDir = { uri ->
            uri.takeIf { it.isNotBlank() }?.let {
                UniFile.fromUri(context, it.toUri())?.takeIf { dir -> dir.exists() }
            }
        },
        resolveLegacyDownloadsDir = {
            UniFile.fromUri(context, preferences.downloadsDirectory().get().toUri())
        },
        resolveLegacyBackupsDir = {
            UniFile.fromUri(context, preferences.backupsDirectory().get().toUri())
        },
        onCreateNoMediaFile = { dir -> DiskUtil.createNoMediaFile(dir, context) },
    )

    @Volatile
    private var baseDirLazy: Lazy<UniFile?> = lazy { resolveBaseDir(getBaseStorageDirectoryUri()) }
    private val baseDir: UniFile?
        get() = baseDirLazy.value

    // On SAF, createDirectory lists the whole base directory to find an existing child, so a resolved child
    // is reused while it's under the current base directory and still exists; it can be deleted outside the app.
    private val childDirectories = ConcurrentHashMap<String, Pair<UniFile, UniFile>>()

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
                childDirectories.clear()
                val parent = resolveBaseDir(uri)
                baseDirLazy = lazyOf(parent)
                if (parent != null) {
                    getOrCreateChildDirectory(parent, AUTOMATIC_BACKUPS_PATH)
                    getOrCreateChildDirectory(parent, LOCAL_SOURCE_PATH, createNoMedia = true)
                    getOrCreateChildDirectory(parent, DOWNLOADS_PATH, createNoMedia = true)
                }
                _changes.send(Unit)
            }.launchIn(scope)
    }

    private fun resolveBaseDir(uri: String): UniFile? = uri.takeIf { it.isNotBlank() }?.let(resolveDir)

    fun getBaseDirectory(): UniFile? = baseDir

    fun getAutomaticBackupsDirectory(): UniFile? {
        val parent = baseDir ?: return resolveLegacyBackupsDir()
        return getOrCreateChildDirectory(parent, AUTOMATIC_BACKUPS_PATH)
    }

    fun getDownloadsDirectory(): UniFile? {
        val parent = baseDir ?: return resolveLegacyDownloadsDir()
        return getOrCreateChildDirectory(parent, DOWNLOADS_PATH, createNoMedia = true)
    }

    fun getLocalSourceDirectory(): UniFile? {
        val parent = baseDir ?: return null
        return getOrCreateChildDirectory(parent, LOCAL_SOURCE_PATH, createNoMedia = true)
    }

    private fun getOrCreateChildDirectory(
        parent: UniFile,
        name: String,
        createNoMedia: Boolean = false,
    ): UniFile? {
        childDirectories[name]
            ?.takeIf { (cachedParent, directory) -> cachedParent === parent && directory.exists() }
            ?.let { (_, directory) -> return directory }
        return createChildDir(parent, name)?.also {
            childDirectories[name] = parent to it
            if (createNoMedia) {
                onCreateNoMediaFile(it)
            }
        }
    }

    companion object {
        const val AUTOMATIC_BACKUPS_PATH = "autobackup"
        const val DOWNLOADS_PATH = "downloads"
        const val LOCAL_SOURCE_PATH = "local"
    }
}
