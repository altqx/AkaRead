package app.akaread.core.database.repository

import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.model.Track
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class TrackRepository
    @Inject
    constructor(
        private val database: AkaReadDatabase,
    ) {
        private val dao = database.trackDao()

        fun observeBySeriesId(seriesId: Long): Flow<List<Track>> =
            dao.observeByMangaId(seriesId).map { list -> list.map { it.toDomain() } }

        suspend fun getById(id: Long): Track? = dao.getById(id)?.toDomain()

        suspend fun getBySeriesId(seriesId: Long): List<Track> = dao.getByMangaId(seriesId).map { it.toDomain() }

        suspend fun getBySeriesIds(seriesIds: List<Long>): Map<Long, List<Track>> =
            if (seriesIds.isEmpty()) {
                emptyMap()
            } else {
                seriesIds
                    .chunked(SQLITE_BATCH_SIZE)
                    .flatMap { chunk -> dao.getByMangaIds(chunk).map { it.toDomain() } }
                    .groupBy { it.seriesId }
            }

        suspend fun getAll(): List<Track> = dao.getAll().map { it.toDomain() }

        suspend fun upsert(track: Track): Long = dao.upsert(track.toEntity())

        suspend fun upsertAll(tracks: List<Track>): List<Long> = dao.upsertAll(tracks.map { it.toEntity() })

        suspend fun deleteBySeriesIdAndSyncId(
            seriesId: Long,
            syncId: Int,
        ) = dao.deleteByMangaIdAndSyncId(seriesId, syncId)

        suspend fun deleteById(id: Long) = dao.deleteById(id)
    }
