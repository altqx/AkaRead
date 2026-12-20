package app.akaread.core.database.repository

import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.model.Series
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MangaRepository
    @Inject
    constructor(
        private val database: AkaReadDatabase,
    ) {
        private val dao = database.mangaDao()

        fun observeById(id: Long): Flow<Series?> = dao.observeById(id).map { it?.toDomain() }

        fun observeFavorites(): Flow<List<Series>> = dao.observeFavorites().map { list -> list.map { it.toDomain() } }

        suspend fun getById(id: Long): Series? = dao.getById(id)?.toDomain()

        suspend fun getByIds(ids: List<Long>): List<Series> =
            if (ids.isEmpty()) {
                emptyList()
            } else {
                ids.chunked(SQLITE_BATCH_SIZE).flatMap { chunk -> dao.getByIds(chunk).map { it.toDomain() } }
            }

        suspend fun getByUrlAndSource(
            url: String,
            sourceId: Long,
        ): Series? = dao.getByUrlAndSource(url, sourceId)?.toDomain()

        suspend fun getFavorites(): List<Series> = dao.getFavorites().map { it.toDomain() }

        suspend fun getAll(): List<Series> = dao.getAll().map { it.toDomain() }

        suspend fun getBySource(sourceId: Long): List<Series> = dao.getBySource(sourceId).map { it.toDomain() }

        suspend fun upsert(series: Series): Long = dao.upsert(series.toEntity())

        suspend fun upsertAll(series: List<Series>): List<Long> = dao.upsertAll(series.map { it.toEntity() })

        suspend fun updateFavorite(
            id: Long,
            favorite: Boolean,
            dateAdded: Long,
        ) = dao.updateFavorite(id, favorite, dateAdded)

        suspend fun updateTitle(
            id: Long,
            title: String,
        ) = dao.updateTitle(id, title)

        suspend fun updateNotes(
            id: Long,
            notes: String,
        ) = dao.updateNotes(id, notes)

        suspend fun deleteById(id: Long) = dao.deleteById(id)

        suspend fun deleteNotInLibrary() = dao.deleteNotInLibrary()
    }
