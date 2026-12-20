package app.akaread.core.database.repository

import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.model.History
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class HistoryRepository
    @Inject
    constructor(
        private val database: AkaReadDatabase,
    ) {
        private val dao = database.historyDao()

        fun observeAll(): Flow<List<History>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

        suspend fun getByChapterId(chapterId: Long): History? = dao.getByChapterId(chapterId)?.toDomain()

        suspend fun getBySeriesId(seriesId: Long): List<History> = dao.getByMangaId(seriesId).map { it.toDomain() }

        suspend fun getBySeriesIds(seriesIds: List<Long>): List<History> =
            if (seriesIds.isEmpty()) {
                emptyList()
            } else {
                seriesIds
                    .chunked(SQLITE_BATCH_SIZE)
                    .flatMap { chunk -> dao.getByMangaIds(chunk).map { it.toDomain() } }
            }

        suspend fun getAll(): List<History> = dao.getAll().map { it.toDomain() }

        suspend fun upsert(history: History): Long = dao.upsert(history.toEntity())

        suspend fun upsertAll(histories: List<History>): List<Long> = dao.upsertAll(histories.map { it.toEntity() })

        suspend fun deleteByChapterId(chapterId: Long) = dao.deleteByChapterId(chapterId)

        suspend fun deleteBySeriesId(seriesId: Long) = dao.deleteByMangaId(seriesId)

        suspend fun deleteAll() = dao.deleteAll()
    }
