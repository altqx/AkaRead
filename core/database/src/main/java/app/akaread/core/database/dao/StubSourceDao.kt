package app.akaread.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import app.akaread.core.database.entity.StubSourceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StubSourceDao {
    @Query("SELECT * FROM stub_sources ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<StubSourceEntity>>

    @Query("SELECT * FROM stub_sources ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<StubSourceEntity>

    @Query("SELECT * FROM stub_sources")
    fun getAllBlocking(): List<StubSourceEntity>

    @Query("SELECT * FROM stub_sources WHERE id = :id")
    suspend fun getById(id: Long): StubSourceEntity?

    @Query("SELECT * FROM stub_sources WHERE id = :id")
    fun getByIdBlocking(id: Long): StubSourceEntity?

    @Upsert
    suspend fun upsert(source: StubSourceEntity)

    @Upsert
    fun upsertBlocking(source: StubSourceEntity)

    @Upsert
    suspend fun upsertAll(sources: List<StubSourceEntity>)

    @Upsert
    fun upsertAllBlocking(sources: List<StubSourceEntity>)

    @Query("DELETE FROM stub_sources WHERE id = :id")
    suspend fun deleteById(id: Long)
}
