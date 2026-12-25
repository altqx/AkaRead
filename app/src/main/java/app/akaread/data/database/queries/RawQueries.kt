package app.akaread.data.database.queries

import app.akaread.data.database.COL_MANGA_COUNT
import app.akaread.data.track.TrackManager
import app.akaread.ui.recents.RecentsPresenter
import app.akaread.data.database.tables.CategoryTable as Category
import app.akaread.data.database.tables.ChapterTable as Chapter
import app.akaread.data.database.tables.HistoryTable as History
import app.akaread.data.database.tables.MangaCategoryTable as MangaCategory
import app.akaread.data.database.tables.MangaTable as Manga
import app.akaread.data.database.tables.TrackTable as Track

/**
 * Query to get the manga from the library, with their categories and unread count.
 */
val libraryQuery =
    """
    SELECT M.*, COALESCE(MC.${MangaCategory.COL_CATEGORY_ID}, 0) AS ${Manga.COL_CATEGORY}
    FROM (
        SELECT ${Manga.TABLE}.*,
            COALESCE(CS.unread_count, 0) AS ${Manga.COL_UNREAD_COUNT}, C.unread AS ${Manga.COL_UNREAD},
            COALESCE(CS.read_count, 0) AS ${Manga.COL_READ_COUNT}, R.hasread AS ${Manga.COL_HAS_READ},
            COALESCE(CS.bookmark_count, 0) AS ${Manga.COL_BOOKMARK_COUNT},
            COALESCE(S.score, 0) AS ${Manga.COL_SCORE},
            COALESCE(CS.latest_upload, 0) AS ${Manga.COL_LATEST_UPLOAD}
        FROM ${Manga.TABLE}
        LEFT JOIN (
            SELECT ${Chapter.COL_MANGA_ID},
                SUM(CASE WHEN ${Chapter.COL_READ} = 0 THEN 1 ELSE 0 END) AS unread_count,
                SUM(CASE WHEN ${Chapter.COL_READ} = 1 THEN 1 ELSE 0 END) AS read_count,
                SUM(CASE WHEN ${Chapter.COL_BOOKMARK} = 1 THEN 1 ELSE 0 END) AS bookmark_count,
                MAX(${Chapter.COL_DATE_UPLOAD}) AS latest_upload
            FROM ${Chapter.TABLE}
            WHERE ${Chapter.COL_MANGA_ID} IN (
                SELECT ${Manga.COL_ID} FROM ${Manga.TABLE} WHERE ${Manga.COL_FAVORITE} = 1
            )
            GROUP BY ${Chapter.COL_MANGA_ID}
        ) AS CS
        ON ${Manga.TABLE}.${Manga.COL_ID} = CS.${Chapter.COL_MANGA_ID}
        LEFT JOIN (
            SELECT ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}, GROUP_CONCAT(IFNULL(${Chapter.TABLE}.${Chapter.COL_SCANLATOR}, ''), ' [.] ') AS unread
            FROM ${Chapter.TABLE}
            JOIN ${Manga.TABLE} FS ON FS.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
            WHERE ${Chapter.COL_READ} = 0 AND FS.${Manga.COL_FAVORITE} = 1 AND FS.${Manga.COL_FILTERED_SCANLATORS} IS NOT NULL
            GROUP BY ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
        ) AS C
        ON ${Manga.TABLE}.${Manga.COL_ID} = C.${Chapter.COL_MANGA_ID}
        LEFT JOIN (
            SELECT ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}, GROUP_CONCAT(IFNULL(${Chapter.TABLE}.${Chapter.COL_SCANLATOR}, ''), ' [.] ') AS hasread
            FROM ${Chapter.TABLE}
            JOIN ${Manga.TABLE} FS ON FS.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
            WHERE ${Chapter.COL_READ} = 1 AND FS.${Manga.COL_FAVORITE} = 1 AND FS.${Manga.COL_FILTERED_SCANLATORS} IS NOT NULL
            GROUP BY ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
        ) AS R
        ON ${Manga.TABLE}.${Manga.COL_ID} = R.${Chapter.COL_MANGA_ID}
        LEFT JOIN (
            SELECT ${Track.COL_MANGA_ID},
                AVG(
                    CASE ${Track.COL_SYNC_ID}
                        -- AniList and MangaBaka always persist raw scores on a 0-100 scale.
                        WHEN ${TrackManager.ANILIST} THEN ${Track.COL_SCORE} / 10
                        WHEN ${TrackManager.MANGABAKA} THEN ${Track.COL_SCORE} / 10
                        -- every other tracker already stores its raw score on a 0-10 scale.
                        ELSE ${Track.COL_SCORE}
                    END
                ) AS score
            FROM ${Track.TABLE}
            WHERE ${Track.COL_SCORE} > 0
                AND ${Track.COL_MANGA_ID} IN (
                    SELECT ${Manga.COL_ID} FROM ${Manga.TABLE} WHERE ${Manga.COL_FAVORITE} = 1
                )
            GROUP BY ${Track.COL_MANGA_ID}
        ) AS S
        ON ${Manga.TABLE}.${Manga.COL_ID} = S.${Track.COL_MANGA_ID}
        WHERE ${Manga.COL_FAVORITE} = 1
        ORDER BY ${Manga.COL_TITLE}
    ) AS M
    LEFT JOIN ${MangaCategory.TABLE} AS MC
        ON MC.${MangaCategory.COL_MANGA_ID} = M.${Manga.COL_ID}
"""

/**
 * Query to get the recent chapters of manga from the library up to a date.
 */
fun getRecentsQuery(
    search: String,
    offset: Int,
    isResuming: Boolean,
): String {
    val selectClause =
        """
        SELECT
            ${Manga.TABLE}.${Manga.COL_ID} AS mangaId,
            ${Manga.TABLE}.${Manga.COL_URL} AS mangaUrl,
            ${Manga.TABLE}.${Manga.COL_MEMO} AS mangaMemo,
            ${Manga.TABLE}.${Manga.COL_RICH_METADATA} AS mangaRichMetadata,
            ${Chapter.TABLE}.${Chapter.COL_ID} AS chapterId,
            ${Chapter.TABLE}.${Chapter.COL_URL} AS chapterUrl,
            ${Chapter.TABLE}.${Chapter.COL_MEMO} AS chapterMemo,
            ${Chapter.TABLE}.${Chapter.COL_RICH_METADATA} AS chapterRichMetadata,
            ${Manga.TABLE}.*,
            ${Chapter.TABLE}.*
        """.trimIndent()
    // SQLite CROSS JOIN fixes loop order so blank searches scan chapters_date_fetch_desc_manga_id_index without a temp B-tree.
    if (search.isBlank()) {
        return """
        $selectClause
        FROM ${Chapter.TABLE}
        CROSS JOIN ${Manga.TABLE}
        ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
        WHERE ${Manga.TABLE}.${Manga.COL_FAVORITE} = 1
        AND ${Chapter.TABLE}.${Chapter.COL_DATE_FETCH} > ${Manga.TABLE}.${Manga.COL_DATE_ADDED}
        ORDER BY ${Chapter.TABLE}.${Chapter.COL_DATE_FETCH} DESC
        ${limitAndOffset(true, isResuming, offset)}
    """
    }
    return """
    $selectClause
    FROM ${Manga.TABLE}
    JOIN ${Chapter.TABLE}
    ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
    WHERE ${Manga.COL_FAVORITE} = 1
    AND ${Chapter.COL_DATE_FETCH} > ${Manga.COL_DATE_ADDED}
    AND lower(${Manga.COL_TITLE}) LIKE '%$search%'
    ORDER BY ${Chapter.COL_DATE_FETCH} DESC
    ${limitAndOffset(true, isResuming, offset)}
"""
}

fun limitAndOffset(
    endless: Boolean,
    isResuming: Boolean,
    offset: Int,
    customLimit: Int = 0,
): String =
    when {
        customLimit > 0 -> "LIMIT $customLimit\nOFFSET $offset"
        isResuming && endless && offset > 0 -> "LIMIT $offset"
        endless -> "LIMIT ${RecentsPresenter.ENDLESS_LIMIT}\nOFFSET $offset"
        else -> "LIMIT ${RecentsPresenter.SHORT_LIMIT}"
    }

/**
 * Query to get the recently read chapters of manga from the library up to a date.
 * The max_last_read table contains the most recent chapters grouped by manga
 * The select statement returns all information of chapters that have the same id as the chapter in max_last_read
 * and are read after the given time period
 */
fun getRecentHistoryUngrouped(
    search: String = "",
    offset: Int = 0,
    isResuming: Boolean,
): String {
    val searchClause = if (search.isBlank()) "" else "AND lower(${Manga.TABLE}.${Manga.COL_TITLE}) LIKE '%$search%'"
    return """
    SELECT
        ${Manga.TABLE}.${Manga.COL_ID} AS mangaId,
        ${Manga.TABLE}.${Manga.COL_URL} AS mangaUrl,
        ${Manga.TABLE}.${Manga.COL_MEMO} AS mangaMemo,
        ${Manga.TABLE}.${Manga.COL_RICH_METADATA} AS mangaRichMetadata,
        ${Chapter.TABLE}.${Chapter.COL_ID} AS chapterId,
        ${Chapter.TABLE}.${Chapter.COL_URL} AS chapterUrl,
        ${Chapter.TABLE}.${Chapter.COL_MEMO} AS chapterMemo,
        ${Chapter.TABLE}.${Chapter.COL_RICH_METADATA} AS chapterRichMetadata,
        ${Manga.TABLE}.*,
        ${Chapter.TABLE}.*,
        ${History.TABLE}.*
    FROM ${Manga.TABLE}
    JOIN ${Chapter.TABLE}
    ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
    JOIN ${History.TABLE}
    ON ${Chapter.TABLE}.${Chapter.COL_ID} = ${History.TABLE}.${History.COL_CHAPTER_ID}
    AND ${History.TABLE}.${History.COL_LAST_READ} > 0
    $searchClause
    ORDER BY ${History.TABLE}.${History.COL_LAST_READ} DESC
    ${limitAndOffset(true, isResuming, offset)}
"""
}

fun getRecentMangasStreamingQuery(): String =
    """
    SELECT
        ${Manga.TABLE}.${Manga.COL_ID} AS mangaId,
        ${Manga.TABLE}.${Manga.COL_URL} AS mangaUrl,
        ${Manga.TABLE}.${Manga.COL_MEMO} AS mangaMemo,
        ${Manga.TABLE}.${Manga.COL_RICH_METADATA} AS mangaRichMetadata,
        ${Chapter.TABLE}.${Chapter.COL_ID} AS chapterId,
        ${Chapter.TABLE}.${Chapter.COL_URL} AS chapterUrl,
        ${Chapter.TABLE}.${Chapter.COL_MEMO} AS chapterMemo,
        ${Chapter.TABLE}.${Chapter.COL_RICH_METADATA} AS chapterRichMetadata,
        ${Manga.TABLE}.*,
        ${Chapter.TABLE}.*,
        ${History.TABLE}.*
    FROM ${History.TABLE}
    CROSS JOIN ${Chapter.TABLE}
    ON ${Chapter.TABLE}.${Chapter.COL_ID} = ${History.TABLE}.${History.COL_CHAPTER_ID}
    CROSS JOIN ${Manga.TABLE}
    ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
    WHERE ${History.TABLE}.${History.COL_LAST_READ} > 0
    ORDER BY ${History.TABLE}.${History.COL_LAST_READ} DESC
"""

/**
 * Query to get the recently read chapters of manga from the library up to a date.
 * The max_last_read table contains the most recent chapters grouped by manga
 * The select statement returns all information of chapters that have the same id as the chapter in max_last_read
 * and are read after the given time period
 */
fun getRecentMangasLimitQuery(
    search: String = "",
    offset: Int = 0,
    isResuming: Boolean,
): String {
    val searchClause = if (search.isBlank()) "" else "AND lower(${Manga.TABLE}.${Manga.COL_TITLE}) LIKE '%$search%'"
    return """
    SELECT
        ${Manga.TABLE}.${Manga.COL_ID} AS mangaId,
        ${Manga.TABLE}.${Manga.COL_URL} AS mangaUrl,
        ${Manga.TABLE}.${Manga.COL_MEMO} AS mangaMemo,
        ${Manga.TABLE}.${Manga.COL_RICH_METADATA} AS mangaRichMetadata,
        ${Chapter.TABLE}.${Chapter.COL_ID} AS chapterId,
        ${Chapter.TABLE}.${Chapter.COL_URL} AS chapterUrl,
        ${Chapter.TABLE}.${Chapter.COL_MEMO} AS chapterMemo,
        ${Chapter.TABLE}.${Chapter.COL_RICH_METADATA} AS chapterRichMetadata,
        ${Manga.TABLE}.*,
        ${Chapter.TABLE}.*,
        ${History.TABLE}.*
    FROM ${Manga.TABLE}
    JOIN ${Chapter.TABLE}
    ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
    JOIN ${History.TABLE}
    ON ${Chapter.TABLE}.${Chapter.COL_ID} = ${History.TABLE}.${History.COL_CHAPTER_ID}
    JOIN (
    SELECT ${Chapter.TABLE}.${Chapter.COL_MANGA_ID},${Chapter.TABLE}.${Chapter.COL_ID} as ${History.COL_CHAPTER_ID}, MAX(${History.TABLE}.${History.COL_LAST_READ}) as ${History.COL_LAST_READ}
    FROM ${Chapter.TABLE} JOIN ${History.TABLE}
    ON ${Chapter.TABLE}.${Chapter.COL_ID} = ${History.TABLE}.${History.COL_CHAPTER_ID}
    GROUP BY ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}) AS max_last_read
    ON ${Chapter.TABLE}.${Chapter.COL_MANGA_ID} = max_last_read.${Chapter.COL_MANGA_ID}
    AND max_last_read.${History.COL_CHAPTER_ID} = ${History.TABLE}.${History.COL_CHAPTER_ID}
    AND max_last_read.${History.COL_LAST_READ} > 0
    $searchClause
    ORDER BY max_last_read.${History.COL_LAST_READ} DESC
    ${limitAndOffset(true, isResuming, offset)}
"""
}

/**
 * Query to get the read chapters of manga from the library during the period.
 * The max_last_read table contains the most recent chapters grouped by manga
 * The select statement returns all information of chapters that have the same id as the chapter in max_last_read
 * and are read after the given time period
 */
fun getHistoryPerPeriodQuery(
    startDate: Long,
    endDate: Long,
) = """
    SELECT
        ${Manga.TABLE}.${Manga.COL_ID} AS mangaId,
        ${Manga.TABLE}.${Manga.COL_URL} AS mangaUrl,
        ${Manga.TABLE}.${Manga.COL_MEMO} AS mangaMemo,
        ${Manga.TABLE}.${Manga.COL_RICH_METADATA} AS mangaRichMetadata,
        ${Chapter.TABLE}.${Chapter.COL_ID} AS chapterId,
        ${Chapter.TABLE}.${Chapter.COL_URL} AS chapterUrl,
        ${Chapter.TABLE}.${Chapter.COL_MEMO} AS chapterMemo,
        ${Chapter.TABLE}.${Chapter.COL_RICH_METADATA} AS chapterRichMetadata,
        ${Manga.TABLE}.*,
        ${Chapter.TABLE}.*,
        ${History.TABLE}.*
    FROM ${Manga.TABLE}
    JOIN ${Chapter.TABLE}
    ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
    JOIN ${History.TABLE}
    ON ${Chapter.TABLE}.${Chapter.COL_ID} = ${History.TABLE}.${History.COL_CHAPTER_ID}
    AND ${History.TABLE}.${History.COL_LAST_READ} >= $startDate
    AND ${History.TABLE}.${History.COL_LAST_READ} <= $endDate
    ORDER BY ${History.TABLE}.${History.COL_LAST_READ} DESC
"""

/**
 * Query to get the recently read manga that has more chapters to read
 * The first from checks that there's an unread chapter
 * The max_last_read table contains the most recent chapters grouped by manga
 * The select statement returns all information of chapters that have the same id as the chapter in max_last_read
 * and are read after the given time period
 * The Second Union/Select gets recents chapters
 * Final Union gets newly added manga
 */
fun getAllRecentsType(
    search: String = "",
    includeRead: Boolean,
    endless: Boolean,
    offset: Int = 0,
    isResuming: Boolean,
    customLimit: Int,
): String {
    val unreadClause =
        if (includeRead) {
            ""
        } else {
            "AND EXISTS (SELECT 1 FROM ${Chapter.TABLE} uc WHERE uc.${Chapter.COL_MANGA_ID} = ${Manga.TABLE}.${Manga.COL_ID} AND uc.${Chapter.COL_READ} = 0)"
        }
    if (search.isBlank()) {
        val branchLimit =
            when {
                customLimit > 0 -> offset + customLimit
                isResuming && endless && offset > 0 -> offset
                endless -> offset + RecentsPresenter.ENDLESS_LIMIT
                else -> RecentsPresenter.SHORT_LIMIT
            }.coerceAtLeast(0)
        // Each branch has a disjoint (history_id, chapterId) nullability signature, so UNION ALL needs no dedup B-tree.
        return """
	SELECT * FROM
	(SELECT
        ${Manga.TABLE}.${Manga.COL_ID} AS mangaId,
        ${Manga.TABLE}.${Manga.COL_URL} AS mangaUrl,
        ${Manga.TABLE}.${Manga.COL_MEMO} AS mangaMemo,
        ${Manga.TABLE}.${Manga.COL_RICH_METADATA} AS mangaRichMetadata,
        ${Chapter.TABLE}.${Chapter.COL_ID} AS chapterId,
        ${Chapter.TABLE}.${Chapter.COL_URL} AS chapterUrl,
        ${Chapter.TABLE}.${Chapter.COL_MEMO} AS chapterMemo,
        ${Chapter.TABLE}.${Chapter.COL_RICH_METADATA} AS chapterRichMetadata,
        ${Manga.TABLE}.*,
        ${Chapter.TABLE}.*,
        ${History.TABLE}.*
    FROM ${History.TABLE}
    CROSS JOIN ${Chapter.TABLE}
    ON ${Chapter.TABLE}.${Chapter.COL_ID} = ${History.TABLE}.${History.COL_CHAPTER_ID}
    CROSS JOIN ${Manga.TABLE}
    ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
    WHERE ${History.TABLE}.${History.COL_LAST_READ} > 0
    $unreadClause
    AND NOT EXISTS (
        SELECT 1
        FROM ${Chapter.TABLE} c2
        JOIN ${History.TABLE} h2
        ON h2.${History.COL_CHAPTER_ID} = c2.${Chapter.COL_ID}
        WHERE c2.${Chapter.COL_MANGA_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
        AND (
            h2.${History.COL_LAST_READ} > ${History.TABLE}.${History.COL_LAST_READ}
            OR (h2.${History.COL_LAST_READ} = ${History.TABLE}.${History.COL_LAST_READ} AND h2.${History.COL_CHAPTER_ID} < ${History.TABLE}.${History.COL_CHAPTER_ID})
        )
    )
    ORDER BY ${History.TABLE}.${History.COL_LAST_READ} DESC
    LIMIT $branchLimit)
	UNION ALL
	SELECT * FROM
	(SELECT
        ${Manga.TABLE}.${Manga.COL_ID} AS mangaId,
        ${Manga.TABLE}.${Manga.COL_URL} AS mangaUrl,
        ${Manga.TABLE}.${Manga.COL_MEMO} AS mangaMemo,
        ${Manga.TABLE}.${Manga.COL_RICH_METADATA} AS mangaRichMetadata,
        ${Chapter.TABLE}.${Chapter.COL_ID} AS chapterId,
        ${Chapter.TABLE}.${Chapter.COL_URL} AS chapterUrl,
        ${Chapter.TABLE}.${Chapter.COL_MEMO} AS chapterMemo,
        ${Chapter.TABLE}.${Chapter.COL_RICH_METADATA} AS chapterRichMetadata,
        ${Manga.TABLE}.*,
        ${Chapter.TABLE}.*,
        Null as history_id,
        Null as history_chapter_id,
        ${Chapter.TABLE}.${Chapter.COL_DATE_FETCH} as history_last_read,
        Null as history_time_read
    FROM ${Chapter.TABLE}
    CROSS JOIN ${Manga.TABLE}
    ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
    WHERE ${Manga.TABLE}.${Manga.COL_FAVORITE} = 1
    AND ${Chapter.TABLE}.${Chapter.COL_READ} = 0
    AND ${Chapter.TABLE}.${Chapter.COL_DATE_FETCH} > ${Manga.TABLE}.${Manga.COL_DATE_ADDED}
    AND NOT EXISTS (
        SELECT 1
        FROM ${Chapter.TABLE} c2
        WHERE c2.${Chapter.COL_MANGA_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
        AND c2.${Chapter.COL_READ} = 0
        AND (
            c2.${Chapter.COL_DATE_UPLOAD} > ${Chapter.TABLE}.${Chapter.COL_DATE_UPLOAD}
            OR (c2.${Chapter.COL_DATE_UPLOAD} = ${Chapter.TABLE}.${Chapter.COL_DATE_UPLOAD} AND c2.${Chapter.COL_ID} < ${Chapter.TABLE}.${Chapter.COL_ID})
        )
    )
    ORDER BY ${Chapter.TABLE}.${Chapter.COL_DATE_FETCH} DESC
    LIMIT $branchLimit)
    UNION ALL
    SELECT * FROM
    (SELECT
        ${Manga.TABLE}.${Manga.COL_ID} AS mangaId,
        ${Manga.TABLE}.${Manga.COL_URL} AS mangaUrl,
        ${Manga.TABLE}.${Manga.COL_MEMO} AS mangaMemo,
        ${Manga.TABLE}.${Manga.COL_RICH_METADATA} AS mangaRichMetadata,
        Null as chapterId,
        Null as chapterUrl,
        Null as chapterMemo,
        Null as chapterRichMetadata,
        ${Manga.TABLE}.*,
		Null as _id,
		Null as manga_id,
		Null as url,
		Null as name,
		Null as scanlator,
		Null as read,
		Null as bookmark,
		Null as last_page_read,
		Null as pages_left,
		Null as chapter_number,
		Null as source_order,
		Null as date_fetch,
		Null as date_upload,
		Null as memo,
		Null as chapter_thumbnail_url,
		0 as has_music,
		'open' as content_access,
		'{}' as rich_metadata,
		Null as history_id,
        Null as history_chapter_id,
        ${Manga.TABLE}.${Manga.COL_DATE_ADDED} as history_last_read,
        Null as history_time_read
		FROM ${Manga.TABLE}
    WHERE ${Manga.COL_FAVORITE} = 1
    ORDER BY ${Manga.TABLE}.${Manga.COL_DATE_ADDED} DESC
    LIMIT $branchLimit)
    ORDER BY history_last_read DESC
    ${limitAndOffset(endless, isResuming, offset, customLimit)}
"""
    }
    val searchClause = "AND lower(${Manga.TABLE}.${Manga.COL_TITLE}) LIKE '%$search%'"
    return """
	SELECT * FROM
	(SELECT
        ${Manga.TABLE}.${Manga.COL_ID} AS mangaId,
        ${Manga.TABLE}.${Manga.COL_URL} AS mangaUrl,
        ${Manga.TABLE}.${Manga.COL_MEMO} AS mangaMemo,
        ${Manga.TABLE}.${Manga.COL_RICH_METADATA} AS mangaRichMetadata,
        ${Chapter.TABLE}.${Chapter.COL_ID} AS chapterId,
        ${Chapter.TABLE}.${Chapter.COL_URL} AS chapterUrl,
        ${Chapter.TABLE}.${Chapter.COL_MEMO} AS chapterMemo,
        ${Chapter.TABLE}.${Chapter.COL_RICH_METADATA} AS chapterRichMetadata,
        ${Manga.TABLE}.*,
        ${Chapter.TABLE}.*,
        ${History.TABLE}.*
    FROM mangas
    JOIN chapters
    ON mangas._id = chapters.manga_id
    JOIN history
    ON chapters._id = history.history_chapter_id
     JOIN (
        SELECT ${Chapter.TABLE}.${Chapter.COL_MANGA_ID},${Chapter.TABLE}.${Chapter.COL_ID} as ${History.COL_CHAPTER_ID}, MAX(${History.TABLE}.${History.COL_LAST_READ}) as ${History.COL_LAST_READ}
        FROM ${Chapter.TABLE} JOIN ${History.TABLE}
        ON ${Chapter.TABLE}.${Chapter.COL_ID} = ${History.TABLE}.${History.COL_CHAPTER_ID}
        GROUP BY ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}) AS max_last_read
    ON ${Chapter.TABLE}.${Chapter.COL_MANGA_ID} = max_last_read.${Chapter.COL_MANGA_ID}
    AND max_last_read.${History.COL_CHAPTER_ID} = ${History.TABLE}.${History.COL_CHAPTER_ID}
    AND max_last_read.${History.COL_LAST_READ} > 0
    $unreadClause
    $searchClause)
	UNION
	SELECT * FROM
	(SELECT
        ${Manga.TABLE}.${Manga.COL_ID} AS mangaId,
        ${Manga.TABLE}.${Manga.COL_URL} AS mangaUrl,
        ${Manga.TABLE}.${Manga.COL_MEMO} AS mangaMemo,
        ${Manga.TABLE}.${Manga.COL_RICH_METADATA} AS mangaRichMetadata,
        ${Chapter.TABLE}.${Chapter.COL_ID} AS chapterId,
        ${Chapter.TABLE}.${Chapter.COL_URL} AS chapterUrl,
        ${Chapter.TABLE}.${Chapter.COL_MEMO} AS chapterMemo,
        ${Chapter.TABLE}.${Chapter.COL_RICH_METADATA} AS chapterRichMetadata,
        ${Manga.TABLE}.*,
        ${Chapter.TABLE}.*,
        Null as history_id, 
        Null as history_chapter_id,
        chapters.date_fetch as history_last_read, 
        Null as history_time_read
    FROM ${Manga.TABLE}
    JOIN ${Chapter.TABLE}
    ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
    JOIN (
        SELECT ${Chapter.TABLE}.${Chapter.COL_MANGA_ID},${Chapter.TABLE}.${Chapter.COL_ID} as ${History.COL_CHAPTER_ID},MAX(${Chapter.TABLE}.${Chapter.COL_DATE_UPLOAD}) 
        FROM ${Chapter.TABLE} JOIN ${Manga.TABLE}
        ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
        WHERE ${Chapter.COL_READ} = 0
        AND ${Manga.TABLE}.${Manga.COL_FAVORITE} = 1
        GROUP BY ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}) AS newest_chapter
    ON ${Chapter.TABLE}.${Chapter.COL_MANGA_ID} = newest_chapter.${Chapter.COL_MANGA_ID}
    WHERE ${Manga.COL_FAVORITE} = 1
    AND newest_chapter.${History.COL_CHAPTER_ID} = ${Chapter.TABLE}.${Chapter.COL_ID}
    AND ${Chapter.COL_DATE_FETCH} > ${Manga.COL_DATE_ADDED}
    $searchClause)
    UNION
    SELECT * FROM
    (SELECT
        ${Manga.TABLE}.${Manga.COL_ID} AS mangaId,
        ${Manga.TABLE}.${Manga.COL_URL} AS mangaUrl,
        ${Manga.TABLE}.${Manga.COL_MEMO} AS mangaMemo,
        ${Manga.TABLE}.${Manga.COL_RICH_METADATA} AS mangaRichMetadata,
        Null as chapterId,
        Null as chapterUrl,
        Null as chapterMemo,
        Null as chapterRichMetadata,
        ${Manga.TABLE}.*,
		Null as _id,
		Null as manga_id,
		Null as url,
		Null as name,
		Null as scanlator,
		Null as read,
		Null as bookmark,
		Null as last_page_read,
		Null as pages_left,
		Null as chapter_number,
		Null as source_order,
		Null as date_fetch,
		Null as date_upload,
		Null as memo,
		Null as chapter_thumbnail_url,
		0 as has_music,
		'open' as content_access,
		'{}' as rich_metadata,
		Null as history_id,
        Null as history_chapter_id, 
        ${Manga.TABLE}.${Manga.COL_DATE_ADDED} as history_last_read, 
        Null as history_time_read
		FROM mangas
    WHERE ${Manga.COL_FAVORITE} = 1
    $searchClause)
    ORDER BY history_last_read DESC
    ${limitAndOffset(endless, isResuming, offset, customLimit)}
"""
}

fun getHistoryByMangaId() =
    """
    SELECT ${History.TABLE}.*
    FROM ${History.TABLE}
    JOIN ${Chapter.TABLE}
    ON ${History.TABLE}.${History.COL_CHAPTER_ID} = ${Chapter.TABLE}.${Chapter.COL_ID}
    WHERE ${Chapter.TABLE}.${Chapter.COL_MANGA_ID} = ? AND ${History.TABLE}.${History.COL_CHAPTER_ID} = ${Chapter.TABLE}.${Chapter.COL_ID}
"""

fun getHistoryByChapterUrl() =
    """
    SELECT ${History.TABLE}.*
    FROM ${History.TABLE}
    JOIN ${Chapter.TABLE}
    ON ${History.TABLE}.${History.COL_CHAPTER_ID} = ${Chapter.TABLE}.${Chapter.COL_ID}
    WHERE ${Chapter.TABLE}.${Chapter.COL_URL} = ? AND ${History.TABLE}.${History.COL_CHAPTER_ID} = ${Chapter.TABLE}.${Chapter.COL_ID}
"""

fun getLastReadMangaQuery() =
    """
    SELECT ${Manga.TABLE}.*, MAX(${History.TABLE}.${History.COL_LAST_READ}) AS max
    FROM ${Manga.TABLE}
    JOIN ${Chapter.TABLE}
    ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
    JOIN ${History.TABLE}
    ON ${Chapter.TABLE}.${Chapter.COL_ID} = ${History.TABLE}.${History.COL_CHAPTER_ID}
    WHERE ${Manga.TABLE}.${Manga.COL_FAVORITE} = 1
    GROUP BY ${Manga.TABLE}.${Manga.COL_ID}
    ORDER BY max DESC
"""

fun getLastFetchedMangaQuery() =
    """
    SELECT ${Manga.TABLE}.*, MAX(${Chapter.TABLE}.${Chapter.COL_DATE_FETCH}) AS max
    FROM ${Manga.TABLE}
    JOIN ${Chapter.TABLE}
    ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
    WHERE ${Manga.TABLE}.${Manga.COL_FAVORITE} = 1
    GROUP BY ${Manga.TABLE}.${Manga.COL_ID}
    ORDER BY max DESC
"""

fun getTotalChapterMangaQuery() =
    """
    SELECT ${Manga.TABLE}.*
    FROM ${Manga.TABLE}
    JOIN ${Chapter.TABLE}
    ON ${Manga.TABLE}.${Manga.COL_ID} = ${Chapter.TABLE}.${Chapter.COL_MANGA_ID}
    GROUP BY ${Manga.TABLE}.${Manga.COL_ID}
    ORDER by COUNT(*)
"""

/**
 * Query to get the categories for a manga.
 */
fun getCategoriesForMangaQuery() =
    """
    SELECT ${Category.TABLE}.* FROM ${Category.TABLE}
    JOIN ${MangaCategory.TABLE} ON ${Category.TABLE}.${Category.COL_ID} =
    ${MangaCategory.TABLE}.${MangaCategory.COL_CATEGORY_ID}
    WHERE ${MangaCategory.COL_MANGA_ID} = ?
"""

/** Query to get the list of sources in the database that have
 * non-library manga, and how many
 */
fun getSourceIdsWithNonLibraryMangaQuery() =
    """
    SELECT ${Manga.COL_SOURCE}, COUNT(*) as $COL_MANGA_COUNT
    FROM ${Manga.TABLE}
    WHERE ${Manga.COL_FAVORITE} = 0
    GROUP BY ${Manga.COL_SOURCE}
    """

/**
 * Query to get manga that are not in library, but have read chapters
 */
fun getReadMangaNotInLibraryQuery() =
    """
    SELECT ${Manga.TABLE}.* 
    FROM ${Manga.TABLE} 
    WHERE ${Manga.COL_FAVORITE} = 0 AND ${Manga.COL_ID} IN(
        SELECT ${Chapter.TABLE}.${Chapter.COL_MANGA_ID} FROM ${Chapter.TABLE} WHERE ${Chapter.COL_READ} = 1 OR ${Chapter.COL_LAST_PAGE_READ} != 0
    )
"""
