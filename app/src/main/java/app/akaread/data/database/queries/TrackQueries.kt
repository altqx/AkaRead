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
import app.akaread.data.database.toDbPutResult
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
            roomDb.trackDao().upsertBlocking(track.toRoomEntity()).toDbPutResult()
        }

    fun insertTracks(tracks: List<Track>): DbOperation<DbPutResults<Track>> =
        DbOperation {
            if (tracks.isEmpty()) return@DbOperation DbPutResults(emptyMap())
            roomDb.inTransactionReturn {
                val dao = roomDb.trackDao()
                val ids = dao.upsertAllBlocking(tracks.map { it.toRoomEntity() })
                val results = LinkedHashMap<Track, DbPutResult>(tracks.size)
                tracks.forEachIndexed { index, track ->
                    results[track] = ids[index].toDbPutResult()
                }
                DbPutResults(results)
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
