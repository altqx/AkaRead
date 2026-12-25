package app.akaread.ui.reader.loader

import android.content.Context
import app.akaread.R
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadManager
import app.akaread.data.download.DownloadProvider
import app.akaread.di.AppGraph
import app.akaread.source.LocalSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.reader.model.ReaderChapter
import app.akaread.util.storage.archive.archiveReader
import app.akaread.util.system.withIOContext
import timber.log.Timber
import java.io.InputStream

/**
 * Loader used to retrieve the [PageLoader] for a given chapter.
 */
class ChapterLoader(
    private val context: Context,
    private val downloadManager: DownloadManager,
    private val downloadProvider: DownloadProvider,
    private val manga: Manga,
    private val source: Source,
    private val canLoadAhead: () -> Boolean = { true },
    private val isBeingRead: (ReaderChapter) -> Boolean = { true },
    private val sessionPassphrases: () -> List<CharArray> = { emptyList() },
) {
    /**
     * Assigns the chapter's page loader and loads the its pages. Returns immediately if the chapter
     * is already loaded.
     */
    suspend fun loadChapter(chapter: ReaderChapter) {
        if (chapterIsReady(chapter)) {
            return
        }

        chapter.state = ReaderChapter.State.Loading
        withIOContext {
            Timber.d("Loading pages for ${chapter.chapter.name}")
            var loader: PageLoader? = null
            try {
                val previousLoader = chapter.pageLoader
                loader = getPageLoader(chapter)
                chapter.pageLoader = loader
                previousLoader?.recycle()

                val pages =
                    loader
                        .getPages()
                        .onEach { it.chapter = chapter }

                if (pages.isEmpty()) {
                    throw Exception(context.getString(R.string.no_pages_found))
                }

                // If the chapter is partially read, set the starting page to the last the user read
                // otherwise use the requested page.
                if (!chapter.chapter.read) {
                    chapter.requestedPage = chapter.chapter.last_page_read
                    chapter.requestedPageScrollFraction = chapter.chapter.last_page_scroll_fraction.coerceIn(0f, 1f)
                } else {
                    chapter.requestedPageScrollFraction = 0f
                }

                chapter.state = ReaderChapter.State.Loaded(pages)
            } catch (e: Throwable) {
                if (chapter.pageLoader === loader) {
                    chapter.pageLoader = null
                }
                loader?.recycle()
                chapter.state = ReaderChapter.State.Error(e)
                throw e
            }
        }
    }

    /**
     * Checks [chapter] to be loaded based on present pages and loader in addition to state.
     */
    private fun chapterIsReady(chapter: ReaderChapter): Boolean = chapter.state is ReaderChapter.State.Loaded && chapter.pageLoader != null

    /**
     * Returns the page loader to use for this [chapter].
     */
    private fun getPageLoader(chapter: ReaderChapter): PageLoader {
        val dbChapter = chapter.chapter
        val chapterDir =
            when {
                source is LocalSource -> null
                downloadManager.isChapterDownloaded(dbChapter, manga, skipCache = false) ->
                    downloadProvider.findChapterDir(dbChapter, manga, source)
                !downloadManager.isCacheInitialized ->
                    downloadProvider.findChapterDir(dbChapter, manga, source)
                else -> null
            }
        return when {
            chapterDir != null ->
                DownloadPageLoader(
                    chapter = chapter,
                    manga = manga,
                    source = source,
                    downloadManager = downloadManager,
                    downloadProvider = downloadProvider,
                    preResolvedChapterDir = chapterDir,
                )
            source is HttpSource ->
                HttpPageLoader(
                    chapter = chapter,
                    source = source,
                    canLoadAhead = canLoadAhead,
                    isBeingRead = { isBeingRead(chapter) },
                    tempChapterDirProvider = { downloadProvider.findTempChapterDir(dbChapter, manga, source) },
                    hasActiveDownload = { downloadManager.getChapterDownloadOrNull(dbChapter) != null },
                    finalizedPageStreamFallback = { pageIndex -> openFinalizedDownloadPage(dbChapter, pageIndex) },
                )
            source is LocalSource ->
                source.getFormat(chapter.chapter).let { format ->
                    when (format) {
                        is LocalSource.Format.Directory -> DirectoryPageLoader(format.file)
                        is LocalSource.Format.Archive -> {
                            val vaultCandidates =
                                runCatching {
                                    AppGraph.get().archivePasswordVault.candidatesFor(
                                        archiveId = format.file.canonicalPath,
                                        seriesId = manga.url,
                                    )
                                }.getOrDefault(emptyList())
                            val combined = sessionPassphrases() + vaultCandidates
                            val reader =
                                try {
                                    format.file.archiveReader(passphrases = combined)
                                } finally {
                                    combined.forEach { it.fill('\u0000') }
                                }
                            ArchivePageLoader(
                                reader = reader,
                                audioCacheParentDir = context.cacheDir,
                                entryFolderPrefix = format.entryFolderPrefix,
                            )
                        }
                        is LocalSource.Format.Epub -> EpubPageLoader(format.file)
                        is LocalSource.Format.Pdf -> PdfPageLoader(format.file, cacheParentDir = context.cacheDir)
                    }
                }
            else -> error(context.getString(R.string.source_not_installed))
        }
    }

    private fun openFinalizedDownloadPage(
        dbChapter: app.akaread.data.database.models.Chapter,
        pageIndex: Int,
    ): InputStream? {
        val finalized = downloadProvider.findChapterDir(dbChapter, manga, source) ?: return null
        return if (finalized.isFile) {
            val reader = finalized.archiveReader(context)
            try {
                val entryName =
                    reader.useEntries { entries ->
                        entries
                            .filter { it.isFile && !app.akaread.util.storage.archive.ArchiveFormat.isHiddenEntry(it.name) }
                            .filter { app.akaread.util.storage.archive.ArchiveFormat.extensionOf(it.name) in LocalSource.SUPPORTED_IMAGE_EXTENSIONS }
                            .sortedWith { a, b ->
                                a.name.compareTo(b.name, ignoreCase = true)
                            }.elementAtOrNull(pageIndex)
                            ?.name
                    }
                val stream = entryName?.let { reader.getInputStream(it) }
                if (stream == null) {
                    reader.close()
                    null
                } else {
                    object : java.io.FilterInputStream(stream) {
                        override fun close() {
                            try {
                                super.close()
                            } finally {
                                reader.close()
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
                reader.close()
                null
            }
        } else {
            val pages = runCatching { downloadManager.buildPageList(source, manga, dbChapter) }.getOrNull() ?: return null
            val uri = pages.getOrNull(pageIndex)?.uri ?: return null
            context.contentResolver.openInputStream(uri)
        }
    }
}
