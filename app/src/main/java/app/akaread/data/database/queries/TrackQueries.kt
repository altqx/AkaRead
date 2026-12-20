package app.akaread.data.database.queries

import com.pushtorefresh.storio.sqlite.queries.DeleteQuery
import com.pushtorefresh.storio.sqlite.queries.Query
import app.akaread.data.database.DbProvider
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.Track
import app.akaread.data.database.tables.TrackTable
import app.akaread.data.track.TrackService

interface TrackQueries : DbProvider {
    fun getTracks() =
        db
            .get()
            .listOfObjects(Track::class.java)
            .withQuery(
                Query
                    .builder()
                    .table(TrackTable.TABLE)
                    .build(),
            ).prepare()

    fun getTracks(manga: Manga) = getTracks(manga.id)

    fun getTracks(mangaId: Long?) =
        db
            .get()
            .listOfObjects(Track::class.java)
            .withQuery(
                Query
                    .builder()
                    .table(TrackTable.TABLE)
                    .where("${TrackTable.COL_MANGA_ID} = ?")
                    .whereArgs(mangaId)
                    .build(),
            ).prepare()

    fun insertTrack(track: Track) = db.put().`object`(track).prepare()

    fun insertTracks(tracks: List<Track>) = db.put().objects(tracks).prepare()

    fun deleteTrackForManga(
        manga: Manga,
        sync: TrackService,
    ) = db
        .delete()
        .byQuery(
            DeleteQuery
                .builder()
                .table(TrackTable.TABLE)
                .where("${TrackTable.COL_MANGA_ID} = ? AND ${TrackTable.COL_SYNC_ID} = ?")
                .whereArgs(manga.id, sync.id)
                .build(),
        ).prepare()
}
