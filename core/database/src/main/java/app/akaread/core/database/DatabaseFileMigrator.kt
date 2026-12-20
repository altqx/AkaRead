package app.akaread.core.database

import android.content.Context
import timber.log.Timber
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object DatabaseFileMigrator {
    const val DEFAULT_LEGACY_NAME = "tachiyomi.db"
    const val DEFAULT_TARGET_NAME = "akaread.db"

    private const val TEMP_SUFFIX = ".migrating"
    private val SIDECAR_SUFFIXES = listOf("-wal", "-shm", "-journal")

    fun migrateIfNeeded(context: Context): Boolean {
        val dbDir = context.getDatabasePath(DEFAULT_TARGET_NAME).parentFile ?: return false
        return migrateDatabaseFiles(dbDir)
    }

    fun migrateDatabaseFiles(
        dbDir: File,
        legacyName: String = DEFAULT_LEGACY_NAME,
        targetName: String = DEFAULT_TARGET_NAME,
    ): Boolean {
        val targetMain = File(dbDir, targetName)
        if (targetMain.exists()) {
            return false
        }
        val legacyMain = File(dbDir, legacyName)
        if (!legacyMain.exists()) {
            return false
        }

        val suffixesToCopy =
            buildList {
                SIDECAR_SUFFIXES.forEach { suffix ->
                    if (File(dbDir, "$legacyName$suffix").exists()) {
                        add(suffix)
                    }
                }
                add("")
            }

        val staged = mutableListOf<Triple<File, File, File>>()
        try {
            for (suffix in suffixesToCopy) {
                val src = File(dbDir, "$legacyName$suffix")
                val tmp = File(dbDir, "$targetName$suffix$TEMP_SUFFIX")
                val dst = File(dbDir, "$targetName$suffix")
                copyFileSynced(src, tmp)
                if (tmp.length() != src.length()) {
                    throw IllegalStateException("Incomplete copy for ${src.name}: ${tmp.length()} != ${src.length()}")
                }
                staged.add(Triple(src, tmp, dst))
            }

            val renamedTargets = mutableListOf<File>()
            try {
                for ((_, tmp, dst) in staged) {
                    if (!tmp.renameTo(dst)) {
                        throw IllegalStateException("Failed to rename ${tmp.name} to ${dst.name}")
                    }
                    renamedTargets.add(dst)
                }
            } catch (e: Exception) {
                renamedTargets.forEach { it.delete() }
                throw e
            }
        } catch (e: Exception) {
            staged.forEach { (_, tmp, _) -> if (tmp.exists()) tmp.delete() }
            Timber.e(e, "Failed to migrate database files from %s to %s", legacyName, targetName)
            return false
        }

        if (targetMain.exists() && targetMain.length() > 0L) {
            for ((src, _, _) in staged) {
                if (src.exists() && !src.delete()) {
                    Timber.w("Could not delete legacy database file %s", src.name)
                }
            }
        }

        return true
    }

    private fun copyFileSynced(
        source: File,
        destination: File,
    ) {
        if (destination.exists()) {
            destination.delete()
        }
        FileInputStream(source).use { input ->
            FileOutputStream(destination).use { output ->
                input.copyTo(output)
                output.flush()
                output.fd.sync()
            }
        }
    }
}
