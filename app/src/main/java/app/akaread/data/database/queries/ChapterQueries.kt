package app.akaread.data.database.queries

import app.akaread.data.database.DbDeleteResult
import app.akaread.data.database.DbOperation
import app.akaread.data.database.DbProvider
import app.akaread.data.database.DbPutResult
import app.akaread.data.database.DbPutResults
import app.akaread.data.database.SQLITE_BATCH_SIZE
import app.akaread.data.database.encodeChapterRichMetadata
import app.akaread.data.database.inTransactionReturn
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaChapter
import app.akaread.data.database.queryRaw
import app.akaread.data.database.toAppModel
import app.akaread.data.database.toDbPutResult
import app.akaread.data.database.toMangaChapter
import app.akaread.data.database.toRoomEntity
import app.akaread.util.lang.sqLite

interface ChapterQueries : DbProvider {
    fun getChapters(manga: Manga): DbOperation<List<Chapter>> = getChapters(manga.id)

    fun getChapters(mangaId: Long?): DbOperation<List<Chapter>> =
        DbOperation {
            if (mangaId == null) return@DbOperation emptyList()
            roomDb.chapterDao().getByMangaIdBlocking(mangaId).map { it.toAppModel() }
        }

    /** Batched variant of [getChapters] for callers that would otherwise query per-manga in a loop. */
    fun getChapters(mangaIds: List<Long>): DbOperation<List<Chapter>> =
        DbOperation {
            if (mangaIds.isEmpty()) return@DbOperation emptyList()
            val dao = roomDb.chapterDao()
            mangaIds.chunked(SQLITE_BATCH_SIZE).flatMap { chunk ->
                dao.getByMangaIdsBlocking(chunk).map { it.toAppModel() }
            }
        }

    fun getRecentChapters(
        search: String = "",
        offset: Int,
        isResuming: Boolean,
    ): DbOperation<List<MangaChapter>> =
        DbOperation {
            roomDb.queryRaw(getRecentsQuery(search.sqLite, offset, isResuming)) { it.toMangaChapter() }
        }

    fun getChapter(id: Long): DbOperation<Chapter?> =
        DbOperation {
            roomDb.chapterDao().getByIdBlocking(id)?.toAppModel()
        }

    fun getChapter(url: String): DbOperation<Chapter?> =
        DbOperation {
            roomDb.chapterDao().getByUrlBlocking(url)?.toAppModel()
        }

    fun getChapters(url: String): DbOperation<List<Chapter>> =
        DbOperation {
            roomDb.chapterDao().getAllByUrlBlocking(url).map { it.toAppModel() }
        }

    fun getChapter(
        url: String,
        mangaId: Long,
    ): DbOperation<Chapter?> =
        DbOperation {
            roomDb.chapterDao().getByUrlAndMangaIdBlocking(url, mangaId)?.toAppModel()
        }

    fun insertChapter(chapter: Chapter): DbOperation<DbPutResult> =
        DbOperation {
            roomDb.chapterDao().upsertBlocking(chapter.toRoomEntity()).toDbPutResult()
        }

    fun insertChapters(chapters: List<Chapter>): DbOperation<DbPutResults<Chapter>> =
        DbOperation {
            if (chapters.isEmpty()) return@DbOperation DbPutResults(emptyMap())
            roomDb.inTransactionReturn {
                val dao = roomDb.chapterDao()
                val ids = dao.upsertAllBlocking(chapters.map { it.toRoomEntity() })
                val results = LinkedHashMap<Chapter, DbPutResult>(chapters.size)
                chapters.forEachIndexed { index, chapter ->
                    results[chapter] = ids[index].toDbPutResult()
                }
                DbPutResults(results)
            }
        }

    fun deleteChapter(chapter: Chapter): DbOperation<DbDeleteResult> =
        DbOperation {
            val id = chapter.id ?: return@DbOperation DbDeleteResult(0)
            DbDeleteResult(roomDb.chapterDao().deleteByIdBlocking(id))
        }

    fun deleteChapters(chapters: List<Chapter>): DbOperation<DbDeleteResult> =
        DbOperation {
            val ids = chapters.mapNotNull { it.id }
            if (ids.isEmpty()) return@DbOperation DbDeleteResult(0)
            roomDb.inTransactionReturn {
                val dao = roomDb.chapterDao()
                val deleted = ids.chunked(SQLITE_BATCH_SIZE).sumOf { dao.deleteByIdsBlocking(it) }
                DbDeleteResult(deleted)
            }
        }

    fun updateChaptersBackup(chapters: List<Chapter>): DbOperation<DbPutResults<Chapter>> =
        DbOperation {
            roomDb.inTransactionReturn {
                val dao = roomDb.chapterDao()
                val results = LinkedHashMap<Chapter, DbPutResult>(chapters.size)
                chapters.forEach { chapter ->
                    val mangaId = chapter.manga_id
                    val updated =
                        if (mangaId != null) {
                            dao.updateBackupByUrlBlocking(
                                url = chapter.url,
                                mangaId = mangaId,
                                read = chapter.read,
                                bookmark = chapter.bookmark,
                                lastPageRead = chapter.last_page_read,
                            )
                        } else {
                            0
                        }
                    results[chapter] = DbPutResult(numberOfRowsUpdated = updated)
                }
                DbPutResults(results)
            }
        }

    fun updateKnownChaptersBackup(chapters: List<Chapter>): DbOperation<DbPutResults<Chapter>> =
        DbOperation {
            roomDb.inTransactionReturn {
                val dao = roomDb.chapterDao()
                val results = LinkedHashMap<Chapter, DbPutResult>(chapters.size)
                chapters.forEach { chapter ->
                    val id = chapter.id
                    val updated =
                        if (id != null) {
                            dao.updateKnownBackupByIdBlocking(
                                id = id,
                                read = chapter.read,
                                bookmark = chapter.bookmark,
                                lastPageRead = chapter.last_page_read,
                            )
                        } else {
                            0
                        }
                    results[chapter] = DbPutResult(numberOfRowsUpdated = updated)
                }
                DbPutResults(results)
            }
        }

    fun updateChapterProgress(chapter: Chapter): DbOperation<DbPutResult> =
        DbOperation {
            val id = chapter.id ?: return@DbOperation DbPutResult(numberOfRowsUpdated = 0)
            val updated =
                roomDb.chapterDao().updateProgressByIdBlocking(
                    id = id,
                    read = chapter.read,
                    bookmark = chapter.bookmark,
                    lastPageRead = chapter.last_page_read,
                    pagesLeft = chapter.pages_left,
                    richMetadata = encodeChapterRichMetadata(chapter),
                )
            DbPutResult(numberOfRowsUpdated = updated)
        }

    fun updateChaptersProgress(chapters: List<Chapter>): DbOperation<DbPutResults<Chapter>> =
        DbOperation {
            roomDb.inTransactionReturn {
                val dao = roomDb.chapterDao()
                val results = LinkedHashMap<Chapter, DbPutResult>(chapters.size)
                chapters.forEach { chapter ->
                    val id = chapter.id
                    val updated =
                        if (id != null) {
                            dao.updateProgressByIdBlocking(
                                id = id,
                                read = chapter.read,
                                bookmark = chapter.bookmark,
                                lastPageRead = chapter.last_page_read,
                                pagesLeft = chapter.pages_left,
                                richMetadata = encodeChapterRichMetadata(chapter),
                            )
                        } else {
                            0
                        }
                    results[chapter] = DbPutResult(numberOfRowsUpdated = updated)
                }
                DbPutResults(results)
            }
        }

    fun fixChaptersSourceOrder(chapters: List<Chapter>): DbOperation<DbPutResults<Chapter>> =
        DbOperation {
            roomDb.inTransactionReturn {
                val dao = roomDb.chapterDao()
                val results = LinkedHashMap<Chapter, DbPutResult>(chapters.size)
                chapters.forEach { chapter ->
                    val mangaId = chapter.manga_id
                    val updated =
                        if (mangaId != null) {
                            dao.updateSourceOrderBlocking(chapter.url, mangaId, chapter.source_order)
                        } else {
                            0
                        }
                    results[chapter] = DbPutResult(numberOfRowsUpdated = updated)
                }
                DbPutResults(results)
            }
        }
}
