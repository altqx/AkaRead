package app.akaread.data.database.queries

import app.akaread.data.database.DbDeleteResult
import app.akaread.data.database.DbOperation
import app.akaread.data.database.DbProvider
import app.akaread.data.database.DbPutResult
import app.akaread.data.database.DbPutResults
import app.akaread.data.database.inTransactionReturn
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.Track
import app.akaread.data.database.toAppModel
import app.akaread.data.database.toRoomEntity
import app.akaread.data.track.TrackService

interface TrackQueries : DbProvider {
    fun getTracks(): DbOperation<List<Track>> =
        DbOperation {
            roomDb.trackDao().getAllBlocking().map { it.toAppModel() }
        }

    fun getTracks(manga: Manga): DbOperation<List<Track>> = getTracks(manga.id)

    fun getTracks(mangaId: Long?): DbOperation<List<Track>> =
        DbOperation {
            if (mangaId == null) return@DbOperation emptyList()
            roomDb.trackDao().getByMangaIdBlocking(mangaId).map { it.toAppModel() }
        }

    fun insertTrack(track: Track): DbOperation<DbPutResult> =
        DbOperation {
            roomDb.inTransactionReturn {
                upsertTrackInternal(track)
            }
        }

    fun insertTracks(tracks: List<Track>): DbOperation<DbPutResults<Track>> =
        DbOperation {
            if (tracks.isEmpty()) return@DbOperation DbPutResults(emptyMap())
            roomDb.inTransactionReturn {
                val results = LinkedHashMap<Track, DbPutResult>(tracks.size)
                tracks.forEach { track ->
                    results[track] = upsertTrackInternal(track)
                }
                DbPutResults(results)
            }
        }

    private fun upsertTrackInternal(track: Track): DbPutResult {
        val dao = roomDb.trackDao()
        val entity = track.toRoomEntity()
        val existingId = dao.getIdByMangaIdAndSyncIdBlocking(entity.mangaId, entity.syncId)
        return when {
            existingId != null -> {
                val updated = dao.updateRawBlocking(entity.copy(id = existingId))
                DbPutResult(numberOfRowsUpdated = updated)
            }
            entity.id != 0L -> {
                val updated = dao.updateRawBlocking(entity)
                if (updated > 0) {
                    DbPutResult(numberOfRowsUpdated = updated)
                } else {
                    DbPutResult(insertedId = dao.insertRawBlocking(entity))
                }
            }
            else -> DbPutResult(insertedId = dao.insertRawBlocking(entity))
        }
    }

    fun deleteTrackForManga(
        manga: Manga,
        sync: TrackService,
    ): DbOperation<DbDeleteResult> =
        DbOperation {
            val mangaId = manga.id ?: return@DbOperation DbDeleteResult(0)
            DbDeleteResult(roomDb.trackDao().deleteByMangaIdAndSyncIdBlocking(mangaId, sync.id))
        }
}
