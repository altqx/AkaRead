package app.akaread.core.database.repository

import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.model.ReadingSession
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ReadingSessionRepository
    @Inject
    constructor(
        private val database: AkaReadDatabase,
    ) {
        private val dao = database.readingSessionDao()

        fun observeAll(): Flow<List<ReadingSession>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

        suspend fun getAll(): List<ReadingSession> = dao.getAll().map { it.toDomain() }

        fun getAllBlocking(): List<ReadingSession> = dao.getAllBlocking().map { it.toDomain() }

        suspend fun getBySeriesId(seriesId: Long): List<ReadingSession> = dao.getBySeriesId(seriesId).map { it.toDomain() }

        suspend fun getByChapterId(chapterId: Long): List<ReadingSession> = dao.getByChapterId(chapterId).map { it.toDomain() }

        suspend fun getInRange(
            startMs: Long,
            endMs: Long,
        ): List<ReadingSession> = dao.getInRange(startMs, endMs).map { it.toDomain() }

        suspend fun getTotalDurationMs(): Long = dao.getTotalDurationMs() ?: 0L

        suspend fun getTotalPagesTurned(): Long = dao.getTotalPagesTurned() ?: 0L

        suspend fun insert(session: ReadingSession): Long = dao.insert(session.toEntity())

        fun insertBlocking(session: ReadingSession): Long = dao.insertBlocking(session.toEntity())

        suspend fun insertAll(sessions: List<ReadingSession>): List<Long> = dao.insertAll(sessions.map { it.toEntity() })

        suspend fun deleteBySeriesId(seriesId: Long) = dao.deleteBySeriesId(seriesId)

        suspend fun deleteAll() = dao.deleteAll()
    }
