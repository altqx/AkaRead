package app.akaread.core.database.repository

import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.model.StubSource
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class StubSourceRepository
    @Inject
    constructor(
        private val database: AkaReadDatabase,
    ) {
        private val dao = database.stubSourceDao()

        fun observeAll(): Flow<List<StubSource>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

        suspend fun getAll(): List<StubSource> = dao.getAll().map { it.toDomain() }

        suspend fun getById(id: Long): StubSource? = dao.getById(id)?.toDomain()

        suspend fun upsert(source: StubSource) = dao.upsert(source.toEntity())

        suspend fun upsertAll(sources: List<StubSource>) = dao.upsertAll(sources.map { it.toEntity() })

        suspend fun deleteById(id: Long) = dao.deleteById(id)
    }
