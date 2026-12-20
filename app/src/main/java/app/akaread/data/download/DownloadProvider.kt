package app.akaread.data.download

import android.content.Context
import com.hippo.unifile.UniFile
import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.storage.StorageManager
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.SourceManager
import app.akaread.util.lang.Hash
import app.akaread.util.storage.DiskUtil
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import timber.log.Timber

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
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }

    private val storageManager: StorageManager by fromAppGraph { it.storageManager }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var downloadsDirInitialized = false

    @Volatile
    private var downloadsDir: UniFile? = null

    private fun getOrInitDownloadsDir(): UniFile? {
        if (!downloadsDirInitialized) {
            synchronized(this) {
                if (!downloadsDirInitialized) {
                    downloadsDir =
                        storageManager.getDownloadsDirectory().also {
                            DiskUtil.createNoMediaFile(it, context)
                        }
                    downloadsDirInitialized = true
                }
            }
        }
        return downloadsDir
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
            downloadsDirInitialized = true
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
                getOrInitDownloadsDir() ?: storageManager.getDownloadsDirectory()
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
        val root = getOrInitDownloadsDir() ?: storageManager.getDownloadsDirectory() ?: return null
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
        if (chapters.isEmpty()) return emptyList()
        val mangaDir = findMangaDir(manga, source) ?: return emptyList()
        val filesByName =
            mangaDir
                .listFiles()
                .orEmpty()
                .mapNotNull { file -> file.name?.let { it to file } }
                .toMap()
        if (filesByName.isEmpty()) return emptyList()
        val disallowNonAscii = preferences.disallowNonAsciiFilenames().get()
        val enableHash = preferences.enableChapterNameHash().get()
        return chapters.mapNotNull { chapter ->
            val validNames =
                buildValidChapterDirNames(
                    chapterName = chapter.name,
                    chapterScanlator = chapter.scanlator,
                    chapterUrl = chapter.url,
                    disallowNonAscii = disallowNonAscii,
                    enableHash = enableHash,
                )
            for (name in validNames) {
                filesByName[name]?.let { return@mapNotNull it }
                filesByName["$name.cbz"]?.let { return@mapNotNull it }
            }
            null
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
        val db by fromAppGraph { it.databaseHelper }
        val sourceManager by fromAppGraph { it.sourceManager }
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
        val sourceManager by fromAppGraph { it.sourceManager }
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
        if (chapters.isEmpty()) return emptyList()
        val mangaDir = findMangaDir(manga, source) ?: return emptyList()
        val filesByName =
            mangaDir
                .listFiles()
                .orEmpty()
                .mapNotNull { file -> file.name?.let { it to file } }
                .toMap()
        if (filesByName.isEmpty()) return emptyList()
        val disallowNonAscii = preferences.disallowNonAsciiFilenames().get()
        val enableHash = preferences.enableChapterNameHash().get()
        return chapters.mapNotNull {
            filesByName[
                "${getChapterDirName(it, disallowNonAsciiFilenames = disallowNonAscii, enableChapterNameHash = enableHash)}_tmp",
            ]
        }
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

    internal fun getValidSourceDirNames(
        source: Source,
        disallowNonAscii: Boolean = preferences.disallowNonAsciiFilenames().get(),
    ): List<String> {
        val rawName = source.toString()
        val unicodeName = DiskUtil.buildValidFilename(rawName, disallowNonAscii = false)
        val primaryName =
            if (disallowNonAscii) {
                DiskUtil.buildValidFilename(rawName, disallowNonAscii = true)
            } else {
                unicodeName
            }
        return listOf(primaryName, unicodeName, rawName).distinct()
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

    internal fun getValidMangaDirNames(
        manga: Manga,
        disallowNonAscii: Boolean = preferences.disallowNonAsciiFilenames().get(),
    ): List<String> {
        val unicodeName = DiskUtil.buildValidFilename(manga.originalTitle, disallowNonAscii = false)
        val asciiName = DiskUtil.buildValidFilename(manga.originalTitle, disallowNonAscii = true)
        return if (disallowNonAscii) {
            listOf(asciiName, unicodeName).distinct()
        } else {
            listOf(unicodeName, asciiName).distinct()
        }
    }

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
    precomputedHash: String? = null,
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
    return if (enableHash) "${base}_${precomputedHash ?: chapterNameHash(chapterUrl)}" else base
}

internal fun buildValidChapterDirNames(
    chapterName: String,
    chapterScanlator: String?,
    chapterUrl: String,
    disallowNonAscii: Boolean = false,
    enableHash: Boolean = false,
): List<String> {
    val hasScanlator = !chapterScanlator.isNullOrBlank()
    val rawName = if (hasScanlator) "${chapterScanlator}_$chapterName" else chapterName
    val rawNameWithBlank = if (hasScanlator) rawName else "_$chapterName"
    val maxBytes = DiskUtil.MAX_FILE_NAME_BYTES - CHAPTER_HASH_RESERVED_BYTES
    val unicodeBase = DiskUtil.buildValidFilename(rawName, maxBytes = maxBytes, disallowNonAscii = false)
    val asciiBase = DiskUtil.buildValidFilename(rawName, maxBytes = maxBytes, disallowNonAscii = true)
    val activeBase = if (disallowNonAscii) asciiBase else unicodeBase
    val hash = chapterNameHash(chapterUrl)
    val activeName = if (enableHash) "${activeBase}_$hash" else activeBase
    return buildList(10) {
        add(activeName)
        if (!hasScanlator) {
            val blankBase = DiskUtil.buildValidFilename(rawNameWithBlank, maxBytes = maxBytes, disallowNonAscii = disallowNonAscii)
            add(if (enableHash) "${blankBase}_$hash" else blankBase)
        }
        add(unicodeBase)
        add("${unicodeBase}_$hash")
        add(asciiBase)
        add("${asciiBase}_$hash")
        add(DiskUtil.buildValidFilename(rawName))
        if (!hasScanlator) {
            add(DiskUtil.buildValidFilename(rawNameWithBlank))
        }
        add(DiskUtil.buildValidFilename(chapterName))
    }.distinct()
}
