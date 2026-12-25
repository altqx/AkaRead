package app.akaread.core.database.repository

import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.database.dao.SeriesStorageBreakdownRow
import app.akaread.core.database.dao.SourceStorageBreakdownRow
import app.akaread.core.database.entity.DownloadIndexEntity
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow

class DownloadIndexRepository
    @Inject
    constructor(
        private val database: AkaReadDatabase,
    ) {
        private val dao = database.downloadIndexDao()

        suspend fun getAll(): List<DownloadIndexEntity> = dao.getAll()

        fun getAllBlocking(): List<DownloadIndexEntity> = dao.getAllBlocking()

        suspend fun getByMangaId(mangaId: Long): List<DownloadIndexEntity> = dao.getByMangaId(mangaId)

        suspend fun countAll(): Int = dao.countAll()

        fun observeTotalBytes(): Flow<Long> = dao.observeTotalBytes()

        fun observeTotalChapterCount(): Flow<Int> = dao.observeTotalChapterCount()

        fun observeSeriesBreakdown(): Flow<List<SeriesStorageBreakdownRow>> = dao.observeSeriesBreakdown()

        suspend fun getSeriesBreakdown(): List<SeriesStorageBreakdownRow> = dao.getSeriesBreakdown()

        fun observeSourceBreakdown(): Flow<List<SourceStorageBreakdownRow>> = dao.observeSourceBreakdown()

        suspend fun upsert(entry: DownloadIndexEntity) = dao.upsert(entry)

        suspend fun upsertAll(entries: List<DownloadIndexEntity>) {
            if (entries.isEmpty()) return
            dao.upsertAll(entries)
        }

        suspend fun deleteByMangaIdAndChapterDirs(
            mangaId: Long,
            chapterDirs: Collection<String>,
        ) {
            if (chapterDirs.isEmpty()) return
            chapterDirs.chunked(SQLITE_BIND_CHUNK).forEach { chunk ->
                dao.deleteByMangaIdAndChapterDirs(mangaId, chunk)
            }
        }

        suspend fun deleteByDirAndChapterDirs(
            sourceId: Long,
            mangaDir: String,
            chapterDirs: Collection<String>,
        ) {
            if (chapterDirs.isEmpty()) return
            chapterDirs.chunked(SQLITE_BIND_CHUNK).forEach { chunk ->
                dao.deleteByDirAndChapterDirs(sourceId, mangaDir, chunk)
            }
        }

        suspend fun deleteByMangaId(mangaId: Long) = dao.deleteByMangaId(mangaId)

        suspend fun deleteBySourceAndMangaDir(
            sourceId: Long,
            mangaDir: String,
        ) = dao.deleteBySourceAndMangaDir(sourceId, mangaDir)

        suspend fun renameMangaDir(
            sourceId: Long,
            oldMangaDir: String,
            newMangaDir: String,
        ) = dao.renameMangaDir(sourceId, oldMangaDir, newMangaDir)

        suspend fun replaceAll(entries: List<DownloadIndexEntity>) = dao.replaceAll(entries)

        suspend fun deleteAll() = dao.deleteAll()

        private companion object {
            const val SQLITE_BIND_CHUNK = 500
        }
    }
