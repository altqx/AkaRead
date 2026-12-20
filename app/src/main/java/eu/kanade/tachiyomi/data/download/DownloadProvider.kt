package eu.kanade.tachiyomi.data.download

import android.content.Context
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.DatabaseHelper
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.data.storage.StorageManager
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.util.lang.Hash
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import timber.log.Timber
import uy.kohesive.injekt.injectLazy

/**
 * This class is used to provide the directories where the downloads should be saved.
 * It uses the following path scheme: /<root downloads dir>/<source name>/<manga>/<chapter>
 *
 * @param context the application context.
 */
class DownloadProvider(
    private val context: Context,
) {
    /**
     * Preferences helper.
     */
    private val preferences: PreferencesHelper by injectLazy()

    private val storageManager: StorageManager by injectLazy()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * The root directory for downloads.
     */
    private var downloadsDir: UniFile? =
        storageManager.getDownloadsDirectory().also {
            DiskUtil.createNoMediaFile(it, context)
        }

    init {
        merge(
            storageManager.changes,
            preferences
                .downloadsDirectory()
                .asFlow()
                .drop(1)
                .map { },
        ).onEach {
            downloadsDir =
                storageManager.getDownloadsDirectory().also {
                    DiskUtil.createNoMediaFile(it, context)
                }
        }.launchIn(scope)
    }

    /**
     * Returns the download directory for a manga. For internal use only.
     *
     * @param manga the manga to query.
     * @param source the source of the manga.
     */
    internal fun getMangaDir(
        manga: Manga,
        source: Source,
    ): UniFile {
        try {
            val root =
                downloadsDir ?: storageManager.getDownloadsDirectory()
                    ?: throw NullPointerException("Downloads directory is null")
            val sourceDir = findSourceDir(source) ?: root.createDirectory(getSourceDirName(source))
            return getValidMangaDirNames(manga)
                .asSequence()
                .mapNotNull { sourceDir.findFile(it, true) }
                .firstOrNull()
                ?: sourceDir.createDirectory(getMangaDirName(manga))
        } catch (e: NullPointerException) {
            Timber.e(context.getString(R.string.invalid_download_location))
            Timber.e(e)
            throw Exception(context.getString(R.string.invalid_download_location))
        }
    }

    /**
     * Returns the download directory for a source if it exists.
     *
     * @param source the source to query.
     */
    fun findSourceDir(source: Source): UniFile? {
        val root = downloadsDir ?: storageManager.getDownloadsDirectory() ?: return null
        return getValidSourceDirNames(source)
            .asSequence()
            .mapNotNull { root.findFile(it, true) }
            .firstOrNull()
    }

    /**
     * Returns the download directory for a manga if it exists.
     *
     * @param manga the manga to query.
     * @param source the source of the manga.
     */
    fun findMangaDir(
        manga: Manga,
        source: Source,
    ): UniFile? {
        val sourceDir = findSourceDir(source) ?: return null
        return getValidMangaDirNames(manga)
            .asSequence()
            .mapNotNull { sourceDir.findFile(it, true) }
            .firstOrNull()
    }

    /**
     * Returns the download directory for a chapter if it exists.
     *
     * @param chapter the chapter to query.
     * @param manga the manga of the chapter.
     * @param source the source of the chapter.
     */
    fun findChapterDir(
        chapter: Chapter,
        manga: Manga,
        source: Source,
    ): UniFile? {
        val mangaDir = findMangaDir(manga, source)
        return getValidChapterDirNames(chapter)
            .asSequence()
            .mapNotNull { mangaDir?.findFile(it, true) ?: mangaDir?.findFile("$it.cbz", true) }
            .firstOrNull()
    }

    /**
     * Returns a list of downloaded directories for the chapters that exist.
     *
     * @param chapters the chapters to query.
     * @param manga the manga of the chapter.
     * @param source the source of the chapter.
     */
    fun findChapterDirs(
        chapters: List<Chapter>,
        manga: Manga,
        source: Source,
    ): List<UniFile> {
        val mangaDir = findMangaDir(manga, source) ?: return emptyList()
        return chapters.mapNotNull { chapter ->
            getValidChapterDirNames(chapter)
                .map { listOf(it, "$it.cbz") }
                .flatten()
                .asSequence()
                .mapNotNull { mangaDir.findFile(it) }
                .firstOrNull()
        }
    }

    /**
     * Renames the chapter folders with id's and removes it + null scanlators
     *
     * @param chapters the chapters to query.
     * @param manga the manga of the chapter.
     * @param source the source of the chapter.
     */
    fun renameChapters() {
        val db by injectLazy<DatabaseHelper>()
        val sourceManager by injectLazy<SourceManager>()
        val mangas = db.getFavoriteMangas().executeAsBlocking()
        mangas.forEach sfor@{ manga ->
            val sourceId = manga.source
            val source = sourceManager.get(sourceId) ?: return@sfor
            val mangaDir = findMangaDir(manga, source) ?: return@sfor
            mangaDir.listFiles()?.forEach {
                val nameSplit = it.name?.split("_")?.toMutableList() ?: return@sfor
                if (nameSplit.size > 2 && nameSplit.first().first().isDigit()) {
                    nameSplit.removeAt(0)
                    val newName = nameSplit.joinToString("_").removePrefix("null_")
                    it.renameTo(newName)
                }
            }
        }
    }

    fun renameMangaFolder(
        from: String,
        to: String,
        sourceId: Long,
    ) {
        val sourceManager by injectLazy<SourceManager>()
        val source = sourceManager.get(sourceId) ?: return
        val sourceDir = findSourceDir(source)
        val mangaDir = sourceDir?.findFile(DiskUtil.buildValidFilename(from))
        mangaDir?.renameTo(to)
    }

    /**
     * Returns a list of all files in manga directory
     *
     * @param chapters the chapters to query.
     * @param manga the manga of the chapter.
     * @param source the source of the chapter.
     */
    fun findUnmatchedChapterDirs(
        chapters: List<Chapter>,
        manga: Manga,
        source: Source,
    ): List<UniFile> {
        val mangaDir = findMangaDir(manga, source) ?: return emptyList()
        val chapterNameHashSet = chapters.map { it.name }.toHashSet()
        val validNameHashSet =
            chapters
                .flatMapTo(HashSet()) { chapter ->
                    getValidChapterDirNames(chapter).flatMap { listOf(it, "$it.cbz") }
                }

        return mangaDir.listFiles()!!.asList().filter { file ->
            file.name?.let { fileName ->
                if (fileName.endsWith(Downloader.TMP_DIR_SUFFIX)) {
                    return@filter true
                }
                if (validNameHashSet.contains(fileName)) {
                    return@filter false
                }

                val afterScanlatorCheck = fileName.substringAfter("_")
                // check both these dont exist because who knows how a chapter name is and it might not trim scanlator correctly
                return@filter !chapterNameHashSet.contains(fileName) && !chapterNameHashSet.contains(afterScanlatorCheck)
            }
            // everything else is considered true
            return@filter true
        }
    }

    /**
     * Returns a list of downloaded directories for the chapters that exist.
     *
     * @param chapters the chapters to query.
     * @param manga the manga of the chapter.
     * @param source the source of the chapter.
     */
    fun findTempChapterDirs(
        chapters: List<Chapter>,
        manga: Manga,
        source: Source,
    ): List<UniFile> {
        val mangaDir = findMangaDir(manga, source) ?: return emptyList()
        return chapters.mapNotNull { mangaDir.findFile("${getChapterDirName(it)}_tmp") }
    }

    /**
     * Returns the download directory name for a source.
     *
     * @param source the source to query.
     */
    fun getSourceDirName(source: Source): String =
        DiskUtil.buildValidFilename(
            source.toString(),
            disallowNonAscii = preferences.disallowNonAsciiFilenames().get(),
        )

    internal fun getValidSourceDirNames(source: Source): List<String> {
        val rawName = source.toString()
        return listOf(
            getSourceDirName(source),
            DiskUtil.buildValidFilename(rawName, disallowNonAscii = false),
            rawName,
        ).distinct()
    }

    /**
     * Returns the download directory name for a manga.
     *
     * @param manga the manga to query.
     */
    fun getMangaDirName(manga: Manga): String =
        DiskUtil.buildValidFilename(
            manga.originalTitle,
            disallowNonAscii = preferences.disallowNonAsciiFilenames().get(),
        )

    internal fun getValidMangaDirNames(manga: Manga): List<String> =
        listOf(
            getMangaDirName(manga),
            DiskUtil.buildValidFilename(manga.originalTitle, disallowNonAscii = false),
            DiskUtil.buildValidFilename(manga.originalTitle, disallowNonAscii = true),
        ).distinct()

    /**
     * Returns the chapter directory name for a chapter.
     *
     * @param chapter the chapter to query.
     */
    fun getChapterDirName(
        chapter: Chapter,
        includeBlank: Boolean = false,
        disallowNonAsciiFilenames: Boolean = preferences.disallowNonAsciiFilenames().get(),
        enableChapterNameHash: Boolean = preferences.enableChapterNameHash().get(),
    ): String =
        buildChapterDirName(
            chapterName = chapter.name,
            chapterScanlator = chapter.scanlator,
            chapterUrl = chapter.url,
            disallowNonAscii = disallowNonAsciiFilenames,
            enableHash = enableChapterNameHash,
            includeBlankScanlator = includeBlank,
        )

    /**
     * Returns valid downloaded chapter directory names.
     *
     * @param chapter the chapter to query.
     */
    fun getValidChapterDirNames(chapter: Chapter): List<String> =
        buildValidChapterDirNames(
            chapterName = chapter.name,
            chapterScanlator = chapter.scanlator,
            chapterUrl = chapter.url,
            disallowNonAscii = preferences.disallowNonAsciiFilenames().get(),
            enableHash = preferences.enableChapterNameHash().get(),
        )
}

internal const val CHAPTER_HASH_LENGTH = 6
internal const val CHAPTER_HASH_RESERVED_BYTES = 11

internal fun chapterNameHash(chapterUrl: String): String = Hash.md5(chapterUrl).take(CHAPTER_HASH_LENGTH)

internal fun buildChapterDirName(
    chapterName: String,
    chapterScanlator: String?,
    chapterUrl: String,
    disallowNonAscii: Boolean = false,
    enableHash: Boolean = false,
    includeBlankScanlator: Boolean = false,
): String {
    val rawName =
        if (!chapterScanlator.isNullOrBlank()) {
            "${chapterScanlator}_$chapterName"
        } else {
            (if (includeBlankScanlator) "_" else "") + chapterName
        }
    // Reserve 7 bytes for "_<hash>" and 4 bytes for ".cbz".
    val base =
        DiskUtil.buildValidFilename(
            rawName,
            maxBytes = DiskUtil.MAX_FILE_NAME_BYTES - CHAPTER_HASH_RESERVED_BYTES,
            disallowNonAscii = disallowNonAscii,
        )
    return if (enableHash) "${base}_${chapterNameHash(chapterUrl)}" else base
}

internal fun buildValidChapterDirNames(
    chapterName: String,
    chapterScanlator: String?,
    chapterUrl: String,
    disallowNonAscii: Boolean = false,
    enableHash: Boolean = false,
): List<String> {
    val rawName =
        if (!chapterScanlator.isNullOrBlank()) {
            "${chapterScanlator}_$chapterName"
        } else {
            chapterName
        }
    val rawNameWithBlank =
        if (!chapterScanlator.isNullOrBlank()) {
            "${chapterScanlator}_$chapterName"
        } else {
            "_$chapterName"
        }
    val permutations = listOf(false to false, false to true, true to false, true to true)
    return buildList {
        add(buildChapterDirName(chapterName, chapterScanlator, chapterUrl, disallowNonAscii, enableHash))
        add(
            buildChapterDirName(
                chapterName,
                chapterScanlator,
                chapterUrl,
                disallowNonAscii,
                enableHash,
                includeBlankScanlator = true,
            ),
        )
        permutations.forEach { (nonAscii, hash) ->
            add(buildChapterDirName(chapterName, chapterScanlator, chapterUrl, nonAscii, hash))
        }
        add(DiskUtil.buildValidFilename(rawName))
        add(DiskUtil.buildValidFilename(rawNameWithBlank))
        add(DiskUtil.buildValidFilename(chapterName))
    }.distinct()
}
