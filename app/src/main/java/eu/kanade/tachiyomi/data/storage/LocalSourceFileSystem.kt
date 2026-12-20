package eu.kanade.tachiyomi.data.storage

import android.content.Context
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.LocalSource

class LocalSourceFileSystem internal constructor(
    private val getUnifiedBaseDirectory: () -> UniFile?,
    private val getLegacyBaseDirectories: () -> List<UniFile>,
    private val findDirectory: (UniFile, String) -> UniFile? = { parent, name ->
        parent.findFile(name)?.takeIf(UniFile::isDirectory)
    },
) {
    constructor(
        context: Context,
        storageManager: StorageManager,
    ) : this(
        getUnifiedBaseDirectory = { storageManager.getLocalSourceDirectory() },
        getLegacyBaseDirectories = { LocalSource.getLegacyBaseDirectories(context).mapNotNull { UniFile.fromFile(it) } },
    )

    fun getBaseDirectory(): UniFile? = getUnifiedBaseDirectory() ?: getLegacyBaseDirectories().firstOrNull()

    fun getAllBaseDirectories(): List<UniFile> =
        buildList {
            getUnifiedBaseDirectory()?.let(::add)
            addAll(getLegacyBaseDirectories())
        }

    fun getFilesInBaseDirectory(): List<UniFile> = getBaseDirectory()?.listFiles().orEmpty().toList()

    fun getMangaDirectory(name: String): UniFile? =
        getAllBaseDirectories()
            .asSequence()
            .mapNotNull { findDirectory(it, name) }
            .firstOrNull()

    fun getFilesInMangaDirectory(name: String): List<UniFile> = getMangaDirectory(name)?.listFiles().orEmpty().toList()
}
