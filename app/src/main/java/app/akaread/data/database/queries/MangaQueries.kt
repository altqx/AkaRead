package app.akaread.data.database.queries

import com.pushtorefresh.storio.Queries
import com.pushtorefresh.storio.sqlite.queries.DeleteQuery
import com.pushtorefresh.storio.sqlite.queries.Query
import com.pushtorefresh.storio.sqlite.queries.RawQuery
import app.akaread.data.database.DbProvider
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.SourceIdMangaCount
import app.akaread.data.database.resolvers.LibraryMangaGetResolver
import app.akaread.data.database.resolvers.MangaDateAddedPutResolver
import app.akaread.data.database.resolvers.MangaFavoritePutResolver
import app.akaread.data.database.resolvers.MangaFetchIntervalPutResolver
import app.akaread.data.database.resolvers.MangaFilteredScanlatorsPutResolver
import app.akaread.data.database.resolvers.MangaFlagsPutResolver
import app.akaread.data.database.resolvers.MangaInfoPutResolver
import app.akaread.data.database.resolvers.MangaLastUpdatedPutResolver
import app.akaread.data.database.resolvers.MangaNotesPutResolver
import app.akaread.data.database.resolvers.MangaThumbnailPutResolver
import app.akaread.data.database.resolvers.MangaTitlePutResolver
import app.akaread.data.database.resolvers.SourceIdMangaCountGetResolver
import app.akaread.data.database.tables.CategoryTable
import app.akaread.data.database.tables.ChapterTable
import app.akaread.data.database.tables.MangaCategoryTable
import app.akaread.data.database.tables.MangaTable
import app.akaread.data.database.tables.TrackTable
import java.util.Locale

interface MangaQueries : DbProvider {
    fun getMangas() =
        db
            .get()
            .listOfObjects(Manga::class.java)
            .withQuery(
                Query
                    .builder()
                    .table(MangaTable.TABLE)
                    .build(),
            ).prepare()

    fun getLibraryMangas() =
        db
            .get()
            .listOfObjects(LibraryManga::class.java)
            .withQuery(
                RawQuery
                    .builder()
                    .query(libraryQuery)
                    .observesTables(MangaTable.TABLE, ChapterTable.TABLE, MangaCategoryTable.TABLE, CategoryTable.TABLE, TrackTable.TABLE)
                    .build(),
            ).withGetResolver(LibraryMangaGetResolver.INSTANCE)
            .prepare()

    fun getDuplicateLibraryManga(manga: Manga) =
        db
            .get()
            .`object`(Manga::class.java)
            .withQuery(
                Query
                    .builder()
                    .table(MangaTable.TABLE)
                    .where("${MangaTable.COL_FAVORITE} = 1 AND LOWER(${MangaTable.COL_TITLE}) = ? AND ${MangaTable.COL_SOURCE} != ?")
                    .whereArgs(
                        manga.title.lowercase(),
                        manga.source,
                    ).limit(1)
                    .build(),
            ).prepare()

    fun getDuplicateLibraryMangas(manga: Manga) =
        db
            .get()
            .listOfObjects(Manga::class.java)
            .withQuery(
                Query
                    .builder()
                    .table(MangaTable.TABLE)
                    .where(
                        "${MangaTable.COL_FAVORITE} = 1 AND " +
                            "LOWER(TRIM(${MangaTable.COL_TITLE})) = ? AND " +
                            "${MangaTable.COL_ID} != ?",
                    ).whereArgs(
                        ((manga as? app.akaread.data.database.models.MangaImpl)?.ogTitle ?: manga.title)
                            .trim()
                            .lowercase(Locale.ROOT),
                        manga.id ?: -1L,
                    ).build(),
            ).prepare()

    fun getDuplicateLibraryMangas(mangas: List<Manga>) =
        mangas
            .map { it.title.lowercase() }
            .distinct()
            .let { titles ->
                db
                    .get()
                    .listOfObjects(Manga::class.java)
                    .withQuery(
                        Query
                            .builder()
                            .table(MangaTable.TABLE)
                            .where(
                                "${MangaTable.COL_FAVORITE} = 1 AND " +
                                    "LOWER(${MangaTable.COL_TITLE}) IN (${Queries.placeholders(titles.size)})",
                            ).whereArgs(*titles.toTypedArray())
                            .build(),
                    ).prepare()
            }

    fun getFavoriteMangas() =
        db
            .get()
            .listOfObjects(Manga::class.java)
            .withQuery(
                Query
                    .builder()
                    .table(MangaTable.TABLE)
                    .where("${MangaTable.COL_FAVORITE} = ?")
                    .whereArgs(1)
                    .orderBy(MangaTable.COL_TITLE)
                    .build(),
            ).prepare()

    fun getManga(
        url: String,
        sourceId: Long,
    ) = db
        .get()
        .`object`(Manga::class.java)
        .withQuery(
            Query
                .builder()
                .table(MangaTable.TABLE)
                .where("${MangaTable.COL_URL} = ? AND ${MangaTable.COL_SOURCE} = ?")
                .whereArgs(url, sourceId)
                .build(),
        ).prepare()

    fun getManga(id: Long) =
        db
            .get()
            .`object`(Manga::class.java)
            .withQuery(
                Query
                    .builder()
                    .table(MangaTable.TABLE)
                    .where("${MangaTable.COL_ID} = ?")
                    .whereArgs(id)
                    .build(),
            ).prepare()

    fun getSourceIdsWithNonLibraryManga() =
        db
            .get()
            .listOfObjects(SourceIdMangaCount::class.java)
            .withQuery(
                RawQuery
                    .builder()
                    .query(getSourceIdsWithNonLibraryMangaQuery())
                    .observesTables(MangaTable.TABLE)
                    .build(),
            ).withGetResolver(SourceIdMangaCountGetResolver.INSTANCE)
            .prepare()

    fun insertManga(manga: Manga) = db.put().`object`(manga).prepare()

    fun insertMangas(mangas: List<Manga>) = db.put().objects(mangas).prepare()

    fun updateChapterFlags(manga: Manga) =
        db
            .put()
            .`object`(manga)
            .withPutResolver(MangaFlagsPutResolver(MangaTable.COL_CHAPTER_FLAGS, Manga::chapter_flags))
            .prepare()

    fun updateChapterFlags(manga: List<Manga>) =
        db
            .put()
            .objects(manga)
            .withPutResolver(MangaFlagsPutResolver(MangaTable.COL_CHAPTER_FLAGS, Manga::chapter_flags, true))
            .prepare()

    fun updateViewerFlags(manga: Manga) =
        db
            .put()
            .`object`(manga)
            .withPutResolver(MangaFlagsPutResolver(MangaTable.COL_VIEWER, Manga::viewer_flags))
            .prepare()

    fun updateViewerFlags(manga: List<Manga>) =
        db
            .put()
            .objects(manga)
            .withPutResolver(MangaFlagsPutResolver(MangaTable.COL_VIEWER, Manga::viewer_flags, true))
            .prepare()

    fun resetViewerFlags() =
        db
            .put()
            .`object`(Manga.create(0L).apply { viewer_flags = 0 })
            .withPutResolver(MangaFlagsPutResolver(MangaTable.COL_VIEWER, Manga::viewer_flags, updateAll = true))
            .prepare()

    fun updateLastUpdated(manga: Manga) =
        db
            .put()
            .`object`(manga)
            .withPutResolver(MangaLastUpdatedPutResolver())
            .prepare()

    fun updateMangaFetchInterval(manga: Manga) =
        db
            .put()
            .`object`(manga)
            .withPutResolver(MangaFetchIntervalPutResolver())
            .prepare()

    fun updateMangaFavorite(manga: Manga) =
        db
            .put()
            .`object`(manga)
            .withPutResolver(MangaFavoritePutResolver())
            .prepare()

    fun updateMangaAdded(manga: Manga) =
        db
            .put()
            .`object`(manga)
            .withPutResolver(MangaDateAddedPutResolver())
            .prepare()

    fun updateMangaTitle(manga: Manga) =
        db
            .put()
            .`object`(manga)
            .withPutResolver(MangaTitlePutResolver())
            .prepare()

    fun updateMangaInfo(manga: Manga) =
        db
            .put()
            .`object`(manga)
            .withPutResolver(MangaInfoPutResolver())
            .prepare()

    fun updateMangaThumbnail(manga: Manga) =
        db
            .put()
            .`object`(manga)
            .withPutResolver(MangaThumbnailPutResolver())
            .prepare()

    fun deleteManga(manga: Manga) = db.delete().`object`(manga).prepare()

    fun deleteMangas(mangas: List<Manga>) = db.delete().objects(mangas).prepare()

    fun deleteMangasNotInLibraryBySourceIds(sourceIds: List<Long>) =
        db
            .delete()
            .byQuery(
                DeleteQuery
                    .builder()
                    .table(MangaTable.TABLE)
                    .where("${MangaTable.COL_FAVORITE} = ? AND ${MangaTable.COL_SOURCE} IN (${Queries.placeholders(sourceIds.size)})")
                    .whereArgs(0, *sourceIds.toTypedArray())
                    .build(),
            ).prepare()

    fun deleteMangasNotInLibraryAndNotReadBySourceIds(sourceIds: List<Long>) =
        db
            .delete()
            .byQuery(
                DeleteQuery
                    .builder()
                    .table(MangaTable.TABLE)
                    .where(
                        """
                        ${MangaTable.COL_FAVORITE} = ? AND ${MangaTable.COL_SOURCE} IN (${Queries.placeholders(
                            sourceIds.size,
                        )}) AND ${MangaTable.COL_ID} NOT IN (
                            SELECT ${ChapterTable.COL_MANGA_ID} FROM ${ChapterTable.TABLE} WHERE ${ChapterTable.COL_READ} = 1 OR ${ChapterTable.COL_LAST_PAGE_READ} != 0
                        )
                        """.trimIndent(),
                    ).whereArgs(0, *sourceIds.toTypedArray())
                    .build(),
            ).prepare()

    fun deleteMangas() =
        db
            .delete()
            .byQuery(
                DeleteQuery
                    .builder()
                    .table(MangaTable.TABLE)
                    .build(),
            ).prepare()

    fun getReadNotInLibraryMangas() =
        db
            .get()
            .listOfObjects(Manga::class.java)
            .withQuery(
                RawQuery
                    .builder()
                    .query(getReadMangaNotInLibraryQuery())
                    .build(),
            ).prepare()

    fun getLastReadManga() =
        db
            .get()
            .listOfObjects(Manga::class.java)
            .withQuery(
                RawQuery
                    .builder()
                    .query(getLastReadMangaQuery())
                    .observesTables(MangaTable.TABLE)
                    .build(),
            ).prepare()

    fun getLastFetchedManga() =
        db
            .get()
            .listOfObjects(Manga::class.java)
            .withQuery(
                RawQuery
                    .builder()
                    .query(getLastFetchedMangaQuery())
                    .observesTables(MangaTable.TABLE)
                    .build(),
            ).prepare()

    fun getTotalChapterManga() =
        db
            .get()
            .listOfObjects(Manga::class.java)
            .withQuery(
                RawQuery
                    .builder()
                    .query(getTotalChapterMangaQuery())
                    .observesTables(MangaTable.TABLE)
                    .build(),
            ).prepare()

    fun updateMangaFilteredScanlators(manga: Manga) =
        db
            .put()
            .`object`(manga)
            .withPutResolver(MangaFilteredScanlatorsPutResolver())
            .prepare()

    fun updateMangaNotes(manga: Manga) =
        db
            .put()
            .`object`(manga)
            .withPutResolver(MangaNotesPutResolver())
            .prepare()
}
