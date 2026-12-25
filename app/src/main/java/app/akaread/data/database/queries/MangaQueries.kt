package app.akaread.data.database.queries

import app.akaread.data.database.DbDeleteResult
import app.akaread.data.database.DbOperation
import app.akaread.data.database.DbProvider
import app.akaread.data.database.DbPutResult
import app.akaread.data.database.DbPutResults
import app.akaread.data.database.SQLITE_BATCH_SIZE
import app.akaread.data.database.inTransactionReturn
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaImpl
import app.akaread.data.database.models.SourceIdMangaCount
import app.akaread.data.database.queryRaw
import app.akaread.data.database.toAppModel
import app.akaread.data.database.toDbPutResult
import app.akaread.data.database.toLibraryManga
import app.akaread.data.database.toRoomEntity
import eu.kanade.tachiyomi.source.model.SManga
import java.util.Locale

interface MangaQueries : DbProvider {
    fun getMangas(): DbOperation<List<Manga>> =
        DbOperation {
            roomDb.mangaDao().getAllBlocking().map { it.toAppModel() }
        }

    fun getLibraryMangas(): DbOperation<List<LibraryManga>> =
        DbOperation {
            roomDb.queryRaw(libraryQuery) { it.toLibraryManga() }
        }

    fun getDuplicateLibraryManga(manga: Manga): DbOperation<Manga?> =
        DbOperation {
            roomDb
                .mangaDao()
                .getDuplicateLibraryMangaBlocking(manga.title.lowercase(), manga.source)
                ?.toAppModel()
        }

    fun getDuplicateLibraryMangas(manga: Manga): DbOperation<List<Manga>> =
        DbOperation {
            val normalizedTitle =
                ((manga as? MangaImpl)?.ogTitle ?: manga.title)
                    .trim()
                    .lowercase(Locale.ROOT)
            roomDb
                .mangaDao()
                .getDuplicateLibraryMangasByTitleBlocking(normalizedTitle, manga.id ?: -1L)
                .map { it.toAppModel() }
        }

    fun getDuplicateLibraryMangas(mangas: List<Manga>): DbOperation<List<Manga>> =
        DbOperation {
            val titles = mangas.map { it.title.lowercase() }.distinct()
            if (titles.isEmpty()) return@DbOperation emptyList()
            val dao = roomDb.mangaDao()
            titles.chunked(SQLITE_BATCH_SIZE).flatMap { chunk ->
                dao.getDuplicateLibraryMangasByTitlesBlocking(chunk).map { it.toAppModel() }
            }
        }

    fun getFavoriteMangas(): DbOperation<List<Manga>> =
        DbOperation {
            roomDb.mangaDao().getFavoritesBlocking().map { it.toAppModel() }
        }

    fun getManga(
        url: String,
        sourceId: Long,
    ): DbOperation<Manga?> =
        DbOperation {
            roomDb.mangaDao().getByUrlAndSourceBlocking(url, sourceId)?.toAppModel()
        }

    fun getManga(id: Long): DbOperation<Manga?> =
        DbOperation {
            roomDb.mangaDao().getByIdBlocking(id)?.toAppModel()
        }

    fun getSourceIdsWithNonLibraryManga(): DbOperation<List<SourceIdMangaCount>> =
        DbOperation {
            roomDb
                .mangaDao()
                .getSourceIdsWithNonLibraryMangaBlocking()
                .map { SourceIdMangaCount(it.source, it.mangaCount) }
        }

    fun insertManga(manga: Manga): DbOperation<DbPutResult> =
        DbOperation {
            roomDb.mangaDao().upsertBlocking(manga.toRoomEntity()).toDbPutResult()
        }

    fun insertMangas(mangas: List<Manga>): DbOperation<DbPutResults<Manga>> =
        DbOperation {
            if (mangas.isEmpty()) return@DbOperation DbPutResults(emptyMap())
            roomDb.inTransactionReturn {
                val dao = roomDb.mangaDao()
                val ids = dao.upsertAllBlocking(mangas.map { it.toRoomEntity() })
                val results = LinkedHashMap<Manga, DbPutResult>(mangas.size)
                mangas.forEachIndexed { index, manga ->
                    results[manga] = ids[index].toDbPutResult()
                }
                DbPutResults(results)
            }
        }

    fun networkToLocalMangas(
        mangas: List<SManga>,
        sourceId: Long,
        updateBlankTitle: Boolean = false,
    ): DbOperation<List<Manga>> =
        DbOperation {
            if (mangas.isEmpty()) return@DbOperation emptyList()
            roomDb.inTransactionReturn {
                val dao = roomDb.mangaDao()
                val existingByUrl = HashMap<String, Manga>(mangas.size)
                for (sManga in mangas) {
                    val url = sManga.url
                    if (!existingByUrl.containsKey(url)) {
                        dao.getByUrlAndSourceBlocking(url, sourceId)?.toAppModel()?.let {
                            existingByUrl[url] = it
                        }
                    }
                }

                val newMangas = ArrayList<Manga>()
                val newUrls = HashSet<String>()
                val titleBackfill = LinkedHashMap<Long, Manga>()
                val thumbnailUpdates = LinkedHashMap<Long, String>()
                val result = ArrayList<Manga>(mangas.size)

                for (sManga in mangas) {
                    val localManga = existingByUrl[sManga.url]
                    if (localManga == null) {
                        val newManga = Manga.create(sManga.url, sManga.title, sourceId)
                        newManga.copyFrom(sManga)
                        existingByUrl[sManga.url] = newManga
                        newUrls.add(sManga.url)
                        newMangas.add(newManga)
                        result.add(newManga)
                    } else if (sManga.url in newUrls) {
                        if (!localManga.favorite) {
                            localManga.title = sManga.title
                            val thumbnailUrl = sManga.thumbnail_url
                            if (!thumbnailUrl.isNullOrBlank() && thumbnailUrl != localManga.thumbnail_url) {
                                localManga.thumbnail_url = thumbnailUrl
                            }
                        }
                        result.add(localManga)
                    } else if (updateBlankTitle && localManga.originalTitle.isBlank()) {
                        localManga.title = sManga.title
                        localManga.id?.let { titleBackfill[it] = localManga }
                        result.add(localManga)
                    } else if (!localManga.favorite) {
                        localManga.title = sManga.title
                        val thumbnailUrl = sManga.thumbnail_url
                        if (!thumbnailUrl.isNullOrBlank() && thumbnailUrl != localManga.thumbnail_url) {
                            localManga.thumbnail_url = thumbnailUrl
                            localManga.id?.let { thumbnailUpdates[it] = thumbnailUrl }
                        }
                        result.add(localManga)
                    } else {
                        result.add(localManga)
                    }
                }

                if (newMangas.isNotEmpty()) {
                    val ids = dao.upsertAllBlocking(newMangas.map { it.toRoomEntity() })
                    newMangas.forEachIndexed { index, manga ->
                        val insertedId = ids[index]
                        if (insertedId != -1L) {
                            manga.id = insertedId
                        }
                    }
                }

                if (titleBackfill.isNotEmpty()) {
                    dao.upsertAllBlocking(titleBackfill.values.map { it.toRoomEntity() })
                }

                if (thumbnailUpdates.isNotEmpty()) {
                    for ((id, thumbnailUrl) in thumbnailUpdates) {
                        dao.updateThumbnailBlocking(id, thumbnailUrl)
                    }
                }

                result
            }
        }

    fun updateChapterFlags(manga: Manga): DbOperation<DbPutResult> =
        DbOperation {
            val id = manga.id ?: return@DbOperation DbPutResult(numberOfRowsUpdated = 0)
            DbPutResult(numberOfRowsUpdated = roomDb.mangaDao().updateChapterFlagsBlocking(id, manga.chapter_flags))
        }

    fun updateChapterFlags(manga: List<Manga>): DbOperation<DbPutResults<Manga>> =
        DbOperation {
            roomDb.inTransactionReturn {
                val dao = roomDb.mangaDao()
                val results = LinkedHashMap<Manga, DbPutResult>(manga.size)
                manga.forEach { item ->
                    val id = item.id
                    val updated = if (id != null) dao.updateChapterFlagsBlocking(id, item.chapter_flags) else 0
                    results[item] = DbPutResult(numberOfRowsUpdated = updated)
                }
                DbPutResults(results)
            }
        }

    fun updateViewerFlags(manga: Manga): DbOperation<DbPutResult> =
        DbOperation {
            val id = manga.id ?: return@DbOperation DbPutResult(numberOfRowsUpdated = 0)
            DbPutResult(numberOfRowsUpdated = roomDb.mangaDao().updateViewerFlagsBlocking(id, manga.viewer_flags))
        }

    fun updateViewerFlags(manga: List<Manga>): DbOperation<DbPutResults<Manga>> =
        DbOperation {
            roomDb.inTransactionReturn {
                val dao = roomDb.mangaDao()
                val results = LinkedHashMap<Manga, DbPutResult>(manga.size)
                manga.forEach { item ->
                    val id = item.id
                    val updated = if (id != null) dao.updateViewerFlagsBlocking(id, item.viewer_flags) else 0
                    results[item] = DbPutResult(numberOfRowsUpdated = updated)
                }
                DbPutResults(results)
            }
        }

    fun resetViewerFlags(): DbOperation<DbPutResult> =
        DbOperation {
            DbPutResult(numberOfRowsUpdated = roomDb.mangaDao().resetViewerFlagsBlocking())
        }

    fun updateLastUpdated(manga: Manga): DbOperation<DbPutResult> =
        DbOperation {
            val id = manga.id ?: return@DbOperation DbPutResult(numberOfRowsUpdated = 0)
            DbPutResult(numberOfRowsUpdated = roomDb.mangaDao().updateLastUpdatedBlocking(id, manga.last_update))
        }

    fun updateMangaFetchInterval(manga: Manga): DbOperation<DbPutResult> =
        DbOperation {
            val id = manga.id ?: return@DbOperation DbPutResult(numberOfRowsUpdated = 0)
            DbPutResult(
                numberOfRowsUpdated =
                    roomDb.mangaDao().updateFetchIntervalBlocking(id, manga.fetch_interval, manga.next_update),
            )
        }

    fun updateMangaFavorite(manga: Manga): DbOperation<DbPutResult> =
        DbOperation {
            val id = manga.id ?: return@DbOperation DbPutResult(numberOfRowsUpdated = 0)
            DbPutResult(numberOfRowsUpdated = roomDb.mangaDao().updateFavoriteBlocking(id, manga.favorite))
        }

    fun updateMangaAdded(manga: Manga): DbOperation<DbPutResult> =
        DbOperation {
            val id = manga.id ?: return@DbOperation DbPutResult(numberOfRowsUpdated = 0)
            DbPutResult(numberOfRowsUpdated = roomDb.mangaDao().updateDateAddedBlocking(id, manga.date_added))
        }

    fun updateMangaTitle(manga: Manga): DbOperation<DbPutResult> =
        DbOperation {
            val id = manga.id ?: return@DbOperation DbPutResult(numberOfRowsUpdated = 0)
            DbPutResult(numberOfRowsUpdated = roomDb.mangaDao().updateTitleBlocking(id, manga.originalTitle))
        }

    fun updateMangaInfo(manga: Manga): DbOperation<DbPutResult> =
        DbOperation {
            val id = manga.id ?: return@DbOperation DbPutResult(numberOfRowsUpdated = 0)
            DbPutResult(
                numberOfRowsUpdated =
                    roomDb.mangaDao().updateInfoBlocking(
                        id = id,
                        title = manga.originalTitle,
                        genre = manga.originalGenre,
                        author = manga.originalAuthor,
                        artist = manga.originalArtist,
                        description = manga.originalDescription,
                        status = manga.originalStatus,
                    ),
            )
        }

    fun updateMangaThumbnail(manga: Manga): DbOperation<DbPutResult> =
        DbOperation {
            val id = manga.id ?: return@DbOperation DbPutResult(numberOfRowsUpdated = 0)
            DbPutResult(numberOfRowsUpdated = roomDb.mangaDao().updateThumbnailBlocking(id, manga.thumbnail_url))
        }

    fun deleteManga(manga: Manga): DbOperation<DbDeleteResult> =
        DbOperation {
            val id = manga.id ?: return@DbOperation DbDeleteResult(0)
            DbDeleteResult(roomDb.mangaDao().deleteByIdBlocking(id))
        }

    fun deleteMangas(mangas: List<Manga>): DbOperation<DbDeleteResult> =
        DbOperation {
            val ids = mangas.mapNotNull { it.id }
            if (ids.isEmpty()) return@DbOperation DbDeleteResult(0)
            roomDb.inTransactionReturn {
                val dao = roomDb.mangaDao()
                val deleted = ids.chunked(SQLITE_BATCH_SIZE).sumOf { dao.deleteByIdsBlocking(it) }
                DbDeleteResult(deleted)
            }
        }

    fun deleteMangasNotInLibraryBySourceIds(sourceIds: List<Long>): DbOperation<DbDeleteResult> =
        DbOperation {
            if (sourceIds.isEmpty()) return@DbOperation DbDeleteResult(0)
            roomDb.inTransactionReturn {
                val dao = roomDb.mangaDao()
                val deleted = sourceIds.chunked(SQLITE_BATCH_SIZE).sumOf { dao.deleteNotInLibraryBySourceIdsBlocking(it) }
                DbDeleteResult(deleted)
            }
        }

    fun deleteMangasNotInLibraryAndNotReadBySourceIds(sourceIds: List<Long>): DbOperation<DbDeleteResult> =
        DbOperation {
            if (sourceIds.isEmpty()) return@DbOperation DbDeleteResult(0)
            roomDb.inTransactionReturn {
                val dao = roomDb.mangaDao()
                val deleted =
                    sourceIds.chunked(SQLITE_BATCH_SIZE).sumOf {
                        dao.deleteNotInLibraryAndNotReadBySourceIdsBlocking(it)
                    }
                DbDeleteResult(deleted)
            }
        }

    fun deleteMangas(): DbOperation<DbDeleteResult> =
        DbOperation {
            DbDeleteResult(roomDb.mangaDao().deleteAllBlocking())
        }

    fun getReadNotInLibraryMangas(): DbOperation<List<Manga>> =
        DbOperation {
            roomDb.mangaDao().getReadNotInLibraryBlocking().map { it.toAppModel() }
        }

    fun getLastReadManga(): DbOperation<List<Manga>> =
        DbOperation {
            roomDb.mangaDao().getLastReadMangaBlocking().map { it.toAppModel() }
        }

    fun getLastFetchedManga(): DbOperation<List<Manga>> =
        DbOperation {
            roomDb.mangaDao().getLastFetchedMangaBlocking().map { it.toAppModel() }
        }

    fun getTotalChapterManga(): DbOperation<List<Manga>> =
        DbOperation {
            roomDb.mangaDao().getTotalChapterMangaBlocking().map { it.toAppModel() }
        }

    fun updateMangaFilteredScanlators(manga: Manga): DbOperation<DbPutResult> =
        DbOperation {
            val id = manga.id ?: return@DbOperation DbPutResult(numberOfRowsUpdated = 0)
            DbPutResult(
                numberOfRowsUpdated = roomDb.mangaDao().updateFilteredScanlatorsBlocking(id, manga.filtered_scanlators),
            )
        }

    fun updateMangaNotes(manga: Manga): DbOperation<DbPutResult> =
        DbOperation {
            val id = manga.id ?: return@DbOperation DbPutResult(numberOfRowsUpdated = 0)
            DbPutResult(numberOfRowsUpdated = roomDb.mangaDao().updateNotesBlocking(id, manga.notes))
        }

    fun getMangasBySources(sourceIds: List<Long>): DbOperation<List<Manga>> =
        DbOperation {
            if (sourceIds.isEmpty()) return@DbOperation emptyList()
            val dao = roomDb.mangaDao()
            sourceIds.chunked(SQLITE_BATCH_SIZE).flatMap { chunk ->
                dao.getBySourcesBlocking(chunk).map { it.toAppModel() }
            }
        }

    fun updateSourceMigratorVersion(
        mangaId: Long,
        version: Int,
    ): DbOperation<DbPutResult> =
        DbOperation {
            DbPutResult(
                numberOfRowsUpdated = roomDb.mangaDao().updateSourceMigratorVersionBlocking(mangaId, version),
            )
        }

    fun updateMangaSourceAndUrl(
        mangaId: Long,
        source: Long,
        url: String,
        version: Int,
    ): DbOperation<DbPutResult> =
        DbOperation {
            DbPutResult(
                numberOfRowsUpdated = roomDb.mangaDao().updateSourceAndUrlBlocking(mangaId, source, url, version),
            )
        }
}
