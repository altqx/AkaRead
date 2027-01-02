package app.akaread.core.database.repository

import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.model.ReadingSession
import dev.zacsweers.metro.Inject

class ReadingSessionRepository
    @Inject
    constructor(
        private val database: AkaReadDatabase,
    ) {
        private val dao = database.readingSessionDao()

        suspend fun insert(session: ReadingSession): Long = dao.insert(session.toEntity())

        fun insertBlocking(session: ReadingSession): Long = dao.insertBlocking(session.toEntity())
    }
