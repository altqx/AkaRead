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
import app.akaread.util.lang.Hash
import app.akaread.util.storage.DiskUtil
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.CancellationException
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
                        runCatching {
                            storageManager.getDownloadsDirectory().also {
                                DiskUtil.createNoMediaFile(it, context)
                            }
                        }.onFailure { Timber.e(it, "Failed to initialize downloads directory") }
                            .getOrNull()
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
            try {
                downloadsDir =
                    storageManager.getDownloadsDirectory().also {
                        DiskUtil.createNoMediaFile(it, context)
                    }
                downloadsDirInitialized = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Failed to refresh downloads directory")
                downloadsDir = null
                downloadsDirInitialized = true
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
        val mangaDir = findMangaDir(manga, source) ?: return null
        return findMatchingChapterDir(
            chapterName = chapter.name,
            chapterScanlator = chapter.scanlator,
            chapterUrl = chapter.url,
            disallowNonAscii = preferences.disallowNonAsciiFilenames().get(),
            enableHash = preferences.enableChapterNameHash().get(),
            allowHashedFallback = true,
        ) { candidate ->
            mangaDir.findFile(candidate, true) ?: mangaDir.findFile("$candidate.cbz", true)
        }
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
        val filesByLowerName = LinkedHashMap<String, UniFile>()
        mangaDir.listFiles().orEmpty().forEach { file ->
            val lower = file.name?.lowercase() ?: return@forEach
            filesByLowerName.putIfAbsent(lower, file)
        }
        if (filesByLowerName.isEmpty()) return emptyList()
        val disallowNonAscii = preferences.disallowNonAsciiFilenames().get()
        val enableHash = preferences.enableChapterNameHash().get()
        val allowHashedFallback = enableHash || filesByLowerName.keys.any(::hasChapterHashSuffix)
        return chapters.mapNotNull { chapter ->
            findMatchingChapterDir(
                chapterName = chapter.name,
                chapterScanlator = chapter.scanlator,
                chapterUrl = chapter.url,
                disallowNonAscii = disallowNonAscii,
                enableHash = enableHash,
                allowHashedFallback = allowHashedFallback,
            ) { candidate ->
                val lower = candidate.lowercase()
                filesByLowerName[lower] ?: filesByLowerName["$lower.cbz"]
            }
        }
    }

    fun filterChaptersWithoutDir(
        chapters: List<Chapter>,
        manga: Manga,
        source: Source,
    ): List<Chapter> {
        if (chapters.isEmpty()) return emptyList()
        val mangaDir = findMangaDir(manga, source) ?: return chapters
        val existingLowerNames =
            mangaDir
                .listFiles()
                .orEmpty()
                .mapNotNullTo(HashSet()) { it.name?.lowercase() }
        if (existingLowerNames.isEmpty()) return chapters
        val disallowNonAscii = preferences.disallowNonAsciiFilenames().get()
        val enableHash = preferences.enableChapterNameHash().get()
        val allowHashedFallback = enableHash || existingLowerNames.any(::hasChapterHashSuffix)
        return chapters.filter { chapter ->
            !hasMatchingChapterDirName(
                existingLowerNames = existingLowerNames,
                chapterName = chapter.name,
                chapterScanlator = chapter.scanlator,
                chapterUrl = chapter.url,
                disallowNonAscii = disallowNonAscii,
                enableHash = enableHash,
                allowHashedFallback = allowHashedFallback,
            )
        }
    }

    internal fun hasMatchingChapterDir(
        chapter: Chapter,
        existingLowerNames: Set<String>,
    ): Boolean {
        if (existingLowerNames.isEmpty()) return false
        return hasMatchingChapterDirName(
            existingLowerNames = existingLowerNames,
            chapterName = chapter.name,
            chapterScanlator = chapter.scanlator,
            chapterUrl = chapter.url,
            disallowNonAscii = preferences.disallowNonAsciiFilenames().get(),
            enableHash = preferences.enableChapterNameHash().get(),
            allowHashedFallback = true,
        )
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
                val nameSplit = it.name?.split("_")?.toMutableList() ?: return@forEach
                if (nameSplit.size > 2 && nameSplit.first().firstOrNull()?.isDigit() == true) {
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
        val sourceDir = findSourceDir(source) ?: return
        val disallowNonAscii = preferences.disallowNonAsciiFilenames().get()
        val unicodeFrom = DiskUtil.buildValidFilename(from, disallowNonAscii = false)
        val asciiFrom = DiskUtil.buildValidFilename(from, disallowNonAscii = true)
        val candidates =
            if (disallowNonAscii) {
                listOf(asciiFrom, unicodeFrom).distinct()
            } else {
                listOf(unicodeFrom, asciiFrom).distinct()
            }
        val mangaDir =
            candidates
                .asSequence()
                .mapNotNull { sourceDir.findFile(it, true) }
                .firstOrNull()
                ?: return
        val sanitizedTo = DiskUtil.buildValidFilename(to, disallowNonAscii = disallowNonAscii)
        if (mangaDir.name == sanitizedTo) return
        val oldDirName = mangaDir.name ?: return
        if (mangaDir.renameTo(sanitizedTo)) {
            runCatching { AppGraph.get().downloadManager.onMangaFolderRenamed(sourceId, oldDirName, sanitizedTo) }
        }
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

        return mangaDir.listFiles().orEmpty().asList().filter { file ->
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
    fun findSeriesDirByNames(
        sourceDirName: String,
        mangaDirName: String,
    ): UniFile? {
        if (!isSafeSingleSegment(sourceDirName) || !isSafeSingleSegment(mangaDirName)) return null
        val root = getOrInitDownloadsDir() ?: storageManager.getDownloadsDirectory() ?: return null
        val sourceDir = root.findFile(sourceDirName, true)?.takeIf { it.isDirectory } ?: return null
        return sourceDir.findFile(mangaDirName, true)?.takeIf { it.isDirectory }
    }

    private fun isSafeSingleSegment(name: String): Boolean =
        name.isNotBlank() &&
            name != "." &&
            name != ".." &&
            '/' !in name &&
            '\\' !in name &&
            '\u0000' !in name

    fun findTempChapterDir(
        chapter: Chapter,
        manga: Manga,
        source: Source,
    ): UniFile? {
        val mangaDir = findMangaDir(manga, source) ?: return null
        val disallowNonAscii = preferences.disallowNonAsciiFilenames().get()
        val enableHash = preferences.enableChapterNameHash().get()
        val validNames =
            buildValidChapterDirNames(
                chapterName = chapter.name,
                chapterScanlator = chapter.scanlator,
                chapterUrl = chapter.url,
                disallowNonAscii = disallowNonAscii,
                enableHash = enableHash,
            )
        return validNames
            .asSequence()
            .mapNotNull { name -> mangaDir.findFile("$name${Downloader.TMP_DIR_SUFFIX}", true) }
            .firstOrNull { it.isDirectory }
    }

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
        return chapters.flatMap {
            val name = getChapterDirName(it, disallowNonAsciiFilenames = disallowNonAscii, enableChapterNameHash = enableHash)
            listOfNotNull(
                filesByName["$name${Downloader.TMP_DIR_SUFFIX}"],
                filesByName["$name.cbz${Downloader.TMP_DIR_SUFFIX}"],
            )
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
        val asciiName = DiskUtil.buildValidFilename(rawName, disallowNonAscii = true)
        return if (disallowNonAscii) {
            listOf(asciiName, unicodeName).distinct()
        } else {
            listOf(unicodeName, asciiName).distinct()
        }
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
internal const val CHAPTER_HASH_RESERVED_BYTES = 15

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

internal fun hasChapterHashSuffix(lowerName: String): Boolean {
    val stem = lowerName.removeSuffix(".cbz")
    val underscoreIndex = stem.length - CHAPTER_HASH_LENGTH - 1
    if (underscoreIndex < 0 || stem[underscoreIndex] != '_') return false
    for (i in (underscoreIndex + 1) until stem.length) {
        val c = stem[i]
        if (c !in '0'..'9' && c !in 'a'..'f') return false
    }
    return true
}

internal inline fun <R> findMatchingChapterDir(
    chapterName: String,
    chapterScanlator: String?,
    chapterUrl: String,
    disallowNonAscii: Boolean = false,
    enableHash: Boolean = false,
    allowHashedFallback: Boolean = true,
    lookup: (String) -> R?,
): R? {
    val hasScanlator = !chapterScanlator.isNullOrBlank()
    val rawName = if (hasScanlator) "${chapterScanlator}_$chapterName" else chapterName
    val maxBytes = DiskUtil.MAX_FILE_NAME_BYTES - CHAPTER_HASH_RESERVED_BYTES
    val activeBase = DiskUtil.buildValidFilename(rawName, maxBytes = maxBytes, disallowNonAscii = disallowNonAscii)
    var cachedHash: String? = null

    val activeName =
        if (enableHash) {
            val h = chapterNameHash(chapterUrl).also { cachedHash = it }
            "${activeBase}_$h"
        } else {
            activeBase
        }
    lookup(activeName)?.let { return it }

    val checked = HashSet<String>(12)
    checked.add(activeName)

    val rawNameWithBlank = if (hasScanlator) rawName else "_$chapterName"
    if (!hasScanlator) {
        val blankBase = DiskUtil.buildValidFilename(rawNameWithBlank, maxBytes = maxBytes, disallowNonAscii = disallowNonAscii)
        val blankName =
            if (enableHash) {
                val h = cachedHash ?: chapterNameHash(chapterUrl).also { cachedHash = it }
                "${blankBase}_$h"
            } else {
                blankBase
            }
        if (checked.add(blankName)) lookup(blankName)?.let { return it }
    }

    val otherBase = DiskUtil.buildValidFilename(rawName, maxBytes = maxBytes, disallowNonAscii = !disallowNonAscii)
    val unicodeBase = if (disallowNonAscii) otherBase else activeBase
    val asciiBase = if (disallowNonAscii) activeBase else otherBase

    if (checked.add(unicodeBase)) lookup(unicodeBase)?.let { return it }
    if (allowHashedFallback) {
        val h = cachedHash ?: chapterNameHash(chapterUrl).also { cachedHash = it }
        val unicodeHashed = "${unicodeBase}_$h"
        if (checked.add(unicodeHashed)) lookup(unicodeHashed)?.let { return it }
    }
    if (checked.add(asciiBase)) lookup(asciiBase)?.let { return it }
    if (allowHashedFallback) {
        val h = cachedHash ?: chapterNameHash(chapterUrl).also { cachedHash = it }
        val asciiHashed = "${asciiBase}_$h"
        if (checked.add(asciiHashed)) lookup(asciiHashed)?.let { return it }
    }
    val rawCandidate = DiskUtil.buildValidFilename(rawName)
    if (checked.add(rawCandidate)) lookup(rawCandidate)?.let { return it }
    if (!hasScanlator) {
        val blankRawCandidate = DiskUtil.buildValidFilename(rawNameWithBlank)
        if (checked.add(blankRawCandidate)) lookup(blankRawCandidate)?.let { return it }
    }
    val nameCandidate = DiskUtil.buildValidFilename(chapterName)
    if (checked.add(nameCandidate)) lookup(nameCandidate)?.let { return it }
    return null
}

internal fun hasMatchingChapterDirName(
    existingLowerNames: Set<String>,
    chapterName: String,
    chapterScanlator: String?,
    chapterUrl: String,
    disallowNonAscii: Boolean = false,
    enableHash: Boolean = false,
    allowHashedFallback: Boolean = true,
): Boolean =
    findMatchingChapterDir(
        chapterName = chapterName,
        chapterScanlator = chapterScanlator,
        chapterUrl = chapterUrl,
        disallowNonAscii = disallowNonAscii,
        enableHash = enableHash,
        allowHashedFallback = allowHashedFallback,
    ) { candidate ->
        val lower = candidate.lowercase()
        if (lower in existingLowerNames || "$lower.cbz" in existingLowerNames) Unit else null
    } != null
