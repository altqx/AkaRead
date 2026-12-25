package app.akaread.ui.migration.manga.process

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.vectordrawable.graphics.drawable.VectorDrawableCompat
import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.fromAppGraph
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.smartsearch.SmartSearchEngine
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.model.SChapter
import app.akaread.ui.base.SmallToolbarInterface
import app.akaread.ui.base.controller.BaseController
import app.akaread.ui.base.controller.FadeChangeHandler
import app.akaread.ui.main.BottomNavBarInterface
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.migration.SearchController
import app.akaread.ui.base.controller.compose.ComposeViewBinding
import app.akaread.ui.base.controller.compose.createComposeViewBinding
import app.akaread.ui.base.controller.compose.setOwnersFrom
import app.akaread.ui.migration.manga.design.PreMigrationController
import app.akaread.ui.migration.manga.process.compose.BatchMigrationUiState
import app.akaread.ui.migration.manga.process.compose.MigrationListScreen
import app.akaread.ui.migration.manga.process.compose.MigrationProcessAction
import app.akaread.ui.migration.manga.process.compose.MigrationProcessCardUi
import app.akaread.ui.migration.manga.process.compose.MigrationProcessRowUi
import app.akaread.ui.migration.manga.process.compose.MigrationProcessUiState
import app.akaread.util.chapter.syncChaptersWithSource
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.lang.toNormalized
import app.akaread.util.system.executeOnIO
import app.akaread.util.system.getResourceColor
import app.akaread.util.system.launchUI
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.system.toast
import app.akaread.util.view.activityBinding
import app.akaread.util.view.isControllerVisible
import app.akaread.util.view.previousController
import app.akaread.util.view.setTextColorAlpha
import app.akaread.util.view.withFadeTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import timber.log.Timber
import java.text.DecimalFormat
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext

class MigrationListController(
    bundle: Bundle? = null,
) : BaseController<ComposeViewBinding>(bundle),
    MigrationProcessAdapter.MigrationProcessInterface,
    BottomNavBarInterface,
    SmallToolbarInterface,
    CoroutineScope {
    init {
        setHasOptionsMenu(true)
    }

    private var adapter: MigrationProcessAdapter? = null

    override val coroutineContext: CoroutineContext = Job() + Dispatchers.Default

    val config: MigrationProcedureConfig? = args.getParcelable(CONFIG_EXTRA)

    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
    private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }

    private val smartSearchEngine = SmartSearchEngine(coroutineContext, config?.extraSearchParams)

    var migrationsJob: Job? = null
        private set
    private var batchMigrateJob: Job? = null
    private var migratingManga: MutableList<MigratingManga>? = null
    private var selectedPosition: Int? = null
    private var manaulMigrations = 0

    private var uiState by mutableStateOf(MigrationProcessUiState())
    private var loadedRows by mutableStateOf<Map<Long, MigrationProcessRowUi>>(emptyMap())
    private val loadedRowKeys = mutableMapOf<Long, String>()
    private var processSignature: String? = null
    private var processReloadToken = 0
    private val rowLoadSemaphore = Semaphore(ROW_LOAD_CONCURRENCY)
    private val rowStateScope = CoroutineScope(SupervisorJob(coroutineContext[Job]) + Dispatchers.Main.immediate)
    private val rowStateBatcher =
        MigrationRowStateBatcher<MigrationProcessRowUi>(
            scope = rowStateScope,
            onFlush = { batch ->
                val updatedRows = HashMap<Long, MigrationProcessRowUi>(loadedRows.size + batch.size)
                updatedRows.putAll(loadedRows)
                for ((id, row) in batch) {
                    if (id in loadedRowKeys) {
                        updatedRows[id] = row
                    }
                }
                loadedRows = updatedRows
                uiState = uiState.copy(rows = updatedRows)
            },
        )

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun getTitle(): String {
        val baseTitle = resources?.getString(R.string.migration).orEmpty()
        val currentAdapter = adapter ?: return baseTitle
        val progress = currentAdapter.items.count { it.manga.migrationStatus != MigrationStatus.RUNNUNG }
        return "$baseTitle ($progress/${currentAdapter.itemCount})"
    }

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        binding.setOwnersFrom(activity ?: binding.composeView.context)
        val toolbarTextView = activityBinding?.toolbar?.toolbarTitle
        toolbarTextView?.setTextColorAlpha(255)
        val config = this.config

        val newMigratingManga =
            migratingManga ?: config?.let { cfg ->
                val new =
                    cfg.mangaIds.map {
                        MigratingManga(db, sourceManager, it, coroutineContext)
                    }
                migratingManga = new.toMutableList()
                new
            } ?: emptyList()

        if (adapter == null) {
            adapter = MigrationProcessAdapter(this)
        }
        adapter?.updateDataSet(newMigratingManga.map { it.toModal() })
        processSignature = null
        refreshProcessState(force = true)

        binding.composeView.setContent {
            AppComposeTheme {
                val shellState = mainShellState
                val scrollConnection =
                    rememberShellScrollConnection(
                        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
                        setAppBarProgress = ::recordAppBarScrollProgress,
                        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
                        setBottomBarProgress = ::recordBottomBarHiddenProgress,
                        appBarRangePxProvider = { shellState?.actualAppBarHeightPx?.toFloat() ?: 0f },
                    )
                Box(modifier = Modifier.fillMaxSize().nestedScroll(scrollConnection)) {
                    MigrationListScreen(
                        state = uiState,
                        contentPadding = rememberShellContentPadding(shellState),
                        onFromMangaClick = { manga ->
                            router.pushController(MangaDetailsController(manga, true).withFadeTransaction())
                        },
                        onToMangaClick = { manga ->
                            router.pushController(MangaDetailsController(manga, true).withFadeTransaction())
                        },
                        onAction = { position, action -> onProcessAction(position, action) },
                        onCopyClick = { showCopyMigrateDialog(true, adapter?.itemCount ?: 0, adapter?.mangasSkipped() ?: 0) },
                        onMigrateClick = { showCopyMigrateDialog(false, adapter?.itemCount ?: 0, adapter?.mangasSkipped() ?: 0) },
                        onCancelBatchMigration = { cancelBatchMigration() },
                    )
                }
            }
        }

        if (config != null && migrationsJob == null) {
            migrationsJob =
                launch {
                    runMigrations(newMigratingManga)
                }
        }
    }

    private fun refreshProcessState(force: Boolean = false) {
        val items = adapter?.items?.map { it.manga } ?: migratingManga.orEmpty()
        val signature =
            items.joinToString(",") { "${it.mangaId}:${it.migrationStatus}:${it.searchResult.content}" }
        if (!force && signature == processSignature) return
        processSignature = signature
        processReloadToken++
        val activeIds = items.mapTo(HashSet(items.size)) { it.mangaId }
        loadedRowKeys.keys.retainAll(activeIds)
        rowStateBatcher.retainActiveIds(activeIds)
        val retainedRows = loadedRows.filterKeys { it in activeIds }
        loadedRows = retainedRows
        uiState =
            MigrationProcessUiState(
                items = items,
                rows = retainedRows,
                reloadToken = processReloadToken,
                doneCount = items.count { it.migrationStatus != MigrationStatus.RUNNUNG },
                totalCount = items.size,
                allDone = adapter?.allMangasDone() == true,
                skippedCount = adapter?.mangasSkipped() ?: 0,
                batchMigration = uiState.batchMigration,
            )
        val toLoad = ArrayList<Pair<MigratingManga, String>>()
        items.forEach { migrating ->
            val key = "${migrating.mangaId}:${migrating.migrationStatus}:${migrating.searchResult.content}"
            if (loadedRowKeys[migrating.mangaId] != key) {
                loadedRowKeys[migrating.mangaId] = key
                toLoad.add(migrating to key)
            }
        }
        if (toLoad.isNotEmpty()) {
            rowStateBatcher.onLoadsScheduled(toLoad.size)
            toLoad.forEach { (migrating, key) ->
                launchUI {
                    val loaded = rowLoadSemaphore.withPermit { loadRow(migrating) }
                    rowStateBatcher.onRowLoaded(
                        id = migrating.mangaId,
                        row = loaded,
                        stillCurrent = loadedRowKeys[migrating.mangaId] == key,
                    )
                }
            }
        }
    }

    private suspend fun loadRow(migrating: MigratingManga): MigrationProcessRowUi {
        if (!sourceManager.isLoaded) {
            sourceManager.awaitLoaded()
        }
        val fromManga = migrating.manga()
        val fromSource = migrating.mangaSource()
        val fromCard = fromManga?.let { buildCard(it, fromSource.toString()) }
        var toCard: MigrationProcessCardUi? = null
        var hasResult = false
        if (migrating.migrationStatus == MigrationStatus.MANGA_FOUND) {
            val resultId = migrating.searchResult.get()
            hasResult = migrating.searchResult.content != null
            val toManga = resultId?.let { db.getManga(it).executeOnIO() }
            val toSourceName = toManga?.source?.let { sourceManager.get(it)?.toString() } ?: ""
            toCard = toManga?.let { buildCard(it, toSourceName) }
        }
        return MigrationProcessRowUi(
            mangaId = migrating.mangaId,
            status = migrating.migrationStatus,
            from = fromCard,
            to = toCard,
            hasResult = hasResult,
        )
    }

    private suspend fun buildCard(
        manga: Manga,
        sourceName: String,
    ): MigrationProcessCardUi {
        val chapters = db.getChapters(manga).executeOnIO()
        val latestChapter = chapters.maxOfOrNull { it.chapter_number } ?: -1f
        val res = resources
        val latestText =
            if (res != null) {
                res.getString(
                    R.string.latest_,
                    if (latestChapter > 0f) {
                        DecimalFormat("#.#").format(latestChapter)
                    } else {
                        res.getString(R.string.unknown)
                    },
                )
            } else {
                ""
            }
        return MigrationProcessCardUi(
            manga = manga,
            sourceName = sourceName,
            latestText = latestText,
            chapterCount = chapters.size,
        )
    }

    private suspend fun runMigrations(mangas: List<MigratingManga>) {
        if (!sourceManager.isLoaded) {
            sourceManager.awaitLoaded()
        }
        val useSourceWithMost = preferences.useSourceWithMost().get()
        val deepSearchMode = preferences.migrationDeepSearch().get()
        val hideUnmatched = preferences.migrationHideUnmatched().get()
        val hideWithoutUpdates = preferences.migrationHideWithoutUpdates().get()

        val sources =
            preferences.migrationSources().get().split("/").mapNotNull {
                val value = it.toLongOrNull() ?: return@mapNotNull null
                sourceManager.get(value) as? CatalogueSource
            }
        if (config == null) return
        val coordinator = MigrationRunCoordinator()
        coroutineScope {
            for (manga in mangas) {
                launch {
                    coordinator.mangaSemaphore.withPermit {
                        runSingleMangaMigration(
                            manga = manga,
                            sources = sources,
                            useSourceWithMost = useSourceWithMost,
                            deepSearchMode = deepSearchMode,
                            hideUnmatched = hideUnmatched,
                            hideWithoutUpdates = hideWithoutUpdates,
                            coordinator = coordinator,
                        )
                    }
                }
            }
        }
    }

    private suspend fun runSingleMangaMigration(
        manga: MigratingManga,
        sources: List<CatalogueSource>,
        useSourceWithMost: Boolean,
        deepSearchMode: Boolean,
        hideUnmatched: Boolean,
        hideWithoutUpdates: Boolean,
        coordinator: MigrationRunCoordinator,
    ) {
        val activeConfig = config ?: return
        if (migrationsJob?.isCancelled == true) return
        if (manga.mangaId !in activeConfig.mangaIds) return
        if (manga.searchResult.initialized || !manga.migrationJob.isActive) return

        val currentJob = currentCoroutineContext()[Job]
        val cancelHandle =
            manga.migrationJob[Job]?.invokeOnCompletion { cause ->
                if (cause != null) {
                    currentJob?.cancel(CancellationException("Migration cancelled for manga ${manga.mangaId}", cause))
                }
            }
        try {
            val mangaObj = manga.manga()
            if (mangaObj == null) {
                manga.migrationStatus = MigrationStatus.MANGA_NOT_FOUND
                manga.searchResult.initialize(null)
                if (hideUnmatched) {
                    if (!removeMangaOnMain(manga.mangaId)) {
                        withContext(Dispatchers.Main) { adapter?.sourceFinished() }
                    }
                } else {
                    withContext(Dispatchers.Main) { adapter?.sourceFinished() }
                }
                return
            }

            val mangaSource = manga.mangaSource()
            val validSources =
                if (sources.size == 1) {
                    sources
                } else {
                    sources.filter { it.id != mangaSource.id }
                }

            val result =
                try {
                    if (useSourceWithMost) {
                        val fanoutSemaphore = Semaphore(3)
                        coroutineScope {
                            validSources
                                .map { source ->
                                    async {
                                        fanoutSemaphore.withPermit {
                                            coordinator.withSourcePermitAndTimeout(source.id) {
                                                val searchResult =
                                                    if (deepSearchMode) {
                                                        smartSearchEngine.deepSearch(source, mangaObj.title)
                                                    } else {
                                                        smartSearchEngine.normalSearch(source, mangaObj.title)
                                                    }
                                                if (searchResult != null &&
                                                    !(
                                                        searchResult.url == mangaObj.url &&
                                                            source.id == mangaObj.source
                                                    )
                                                ) {
                                                    val localManga =
                                                        withContext(Dispatchers.IO) {
                                                            smartSearchEngine.networkToLocalManga(
                                                                searchResult,
                                                                source.id,
                                                            )
                                                        }
                                                    val chapters =
                                                        source
                                                            .getMangaUpdate(
                                                                localManga,
                                                                emptyList(),
                                                                fetchDetails = false,
                                                                fetchChapters = true,
                                                            ).getChapters()
                                                    if (chapters.isEmpty()) return@withSourcePermitAndTimeout null
                                                    try {
                                                        withContext(Dispatchers.IO) {
                                                            syncChaptersWithSource(
                                                                db,
                                                                chapters,
                                                                localManga,
                                                                source,
                                                            )
                                                        }
                                                    } catch (_: Exception) {
                                                        return@withSourcePermitAndTimeout null
                                                    }
                                                    localManga to chapters.size
                                                } else {
                                                    null
                                                }
                                            }
                                        }
                                    }
                                }.mapNotNull { it.await() }
                                .maxByOrNull { it.second }
                                ?.first
                        }
                    } else {
                        var found: Manga? = null
                        for (source in validSources) {
                            val searchResult =
                                coordinator.withSourcePermitAndTimeout(source.id) {
                                    val match =
                                        if (deepSearchMode) {
                                            smartSearchEngine.deepSearch(source, mangaObj.title)
                                        } else {
                                            smartSearchEngine.normalSearch(source, mangaObj.title)
                                        }

                                    if (match != null &&
                                        !(match.url == mangaObj.url && source.id == mangaObj.source)
                                    ) {
                                        val localManga =
                                            withContext(Dispatchers.IO) {
                                                smartSearchEngine.networkToLocalManga(
                                                    match,
                                                    source.id,
                                                )
                                            }
                                        val chapters: List<SChapter> =
                                            try {
                                                source
                                                    .getMangaUpdate(
                                                        localManga,
                                                        emptyList(),
                                                        fetchDetails = false,
                                                        fetchChapters = true,
                                                    ).getChapters()
                                            } catch (e: TimeoutCancellationException) {
                                                throw e
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                Timber.e(e)
                                                emptyList()
                                            }
                                        withContext(Dispatchers.IO) {
                                            syncChaptersWithSource(db, chapters, localManga, source)
                                        }
                                        localManga
                                    } else {
                                        null
                                    }
                                }
                            if (searchResult != null) {
                                found = searchResult
                                break
                            }
                        }
                        found
                    }
                } catch (_: CancellationException) {
                    if (migrationsJob?.isCancelled == true) throw CancellationException("Migration cancelled")
                    return
                }

            if (result != null && result.thumbnail_url == null) {
                coordinator.withSourcePermitAndTimeout(result.source) {
                    val newManga =
                        sourceManager
                            .getOrStub(result.source)
                            .getMangaUpdate(result, emptyList(), fetchDetails = true, fetchChapters = false)
                            .getManga()
                    result.copyFrom(newManga)
                    withContext(Dispatchers.IO) {
                        db.insertManga(result).executeAsBlocking()
                    }
                }
            }

            manga.migrationStatus =
                if (result == null) MigrationStatus.MANGA_NOT_FOUND else MigrationStatus.MANGA_FOUND
            manga.searchResult.initialize(result?.id)

            val shouldRemove =
                when {
                    result == null && hideUnmatched -> true
                    result != null && hideWithoutUpdates -> {
                        val sourceLatest = db.getChapters(mangaObj).executeOnIO().maxOfOrNull { it.chapter_number }
                        val targetLatest = db.getChapters(result).executeOnIO().maxOfOrNull { it.chapter_number }
                        MigrationProcessAdapter.shouldHideWithoutUpdates(sourceLatest, targetLatest)
                    }
                    else -> false
                }

            if (shouldRemove) {
                if (!removeMangaOnMain(manga.mangaId)) {
                    withContext(Dispatchers.Main) { adapter?.sourceFinished() }
                }
            } else {
                withContext(Dispatchers.Main) { adapter?.sourceFinished() }
            }
        } finally {
            cancelHandle?.dispose()
        }
    }

    private suspend fun removeMangaOnMain(mangaId: Long): Boolean =
        withContext(Dispatchers.Main) {
            val index = adapter?.items?.indexOfFirst { it.manga.mangaId == mangaId } ?: -1
            if (index >= 0) {
                adapter?.removeManga(index)
                true
            } else {
                false
            }
        }

    override fun updateCount() {
        refreshProcessState()
        viewScope.launchUI {
            if (isControllerVisible) {
                setTitle()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        rowStateBatcher.cancel()
        migrationsJob?.cancel()
        migrationsJob = null
        batchMigrateJob?.cancel()
        batchMigrateJob = null
        coroutineContext[Job]?.cancel()

        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    override fun enableButtons() {
        refreshProcessState()
        activity?.invalidateOptionsMenu()
    }

    override fun removeManga(item: MigrationProcessItem) {
        val ids = config?.mangaIds?.toMutableList() ?: return
        val index = ids.indexOf(item.manga.mangaId)
        if (index > -1) {
            ids.removeAt(index)
            config.mangaIds = ids
            val index2 = migratingManga?.indexOf(item.manga) ?: return
            if (index2 > -1) migratingManga?.removeAt(index2)
        }
        refreshProcessState()
    }

    override fun noMigration() {
        launchUI {
            val res = resources
            if (res != null) {
                activity?.toast(
                    res.getQuantityString(
                        R.plurals.manga_migrated,
                        manaulMigrations,
                        manaulMigrations,
                    ),
                )
            }
            if (isAttached) {
                router.popController(this@MigrationListController)
            }
        }
    }

    override fun onMenuItemClick(
        position: Int,
        item: MenuItem,
    ) {
        val action =
            when (item.itemId) {
                R.id.action_search_manually -> MigrationProcessAction.SEARCH_MANUALLY
                R.id.action_skip -> MigrationProcessAction.SKIP
                R.id.action_migrate_now -> MigrationProcessAction.MIGRATE_NOW
                R.id.action_copy_now -> MigrationProcessAction.COPY_NOW
                else -> return
            }
        onProcessAction(position, action)
    }

    fun onProcessAction(
        position: Int,
        action: MigrationProcessAction,
    ) {
        when (action) {
            MigrationProcessAction.SEARCH_MANUALLY -> {
                launchUI {
                    if (!sourceManager.isLoaded) {
                        sourceManager.awaitLoaded()
                    }
                    val manga = adapter?.getItem(position)?.manga?.manga() ?: return@launchUI
                    selectedPosition = position
                    val sources =
                        preferences.migrationSources().get().split("/").mapNotNull {
                            val value = it.toLongOrNull() ?: return@mapNotNull null
                            sourceManager.get(value) as? CatalogueSource
                        }
                    val validSources =
                        if (sources.size == 1) {
                            sources
                        } else {
                            sources.filter { it.id != manga.source }
                        }
                    manga.title = manga.title.toNormalized()
                    val searchController = SearchController(manga, validSources)
                    searchController.targetController = this@MigrationListController
                    router.pushController(searchController.withFadeTransaction())
                }
            }
            MigrationProcessAction.SKIP -> {
                adapter?.removeManga(position)
                refreshProcessState()
            }
            MigrationProcessAction.MIGRATE_NOW -> {
                adapter?.migrateManga(position, false)
                manaulMigrations++
            }
            MigrationProcessAction.COPY_NOW -> {
                adapter?.migrateManga(position, true)
                manaulMigrations++
            }
        }
    }

    fun useMangaForMigration(
        manga: Manga,
        source: Source,
    ) {
        val firstIndex = selectedPosition ?: return
        val migratingManga = adapter?.getItem(firstIndex) ?: return
        migratingManga.manga.migrationStatus = MigrationStatus.RUNNUNG
        refreshProcessState()
        launchUI {
            val result =
                CoroutineScope(migratingManga.manga.migrationJob)
                    .async {
                        val localManga = smartSearchEngine.networkToLocalManga(manga, source.id)
                        try {
                            val chapters =
                                source
                                    .getMangaUpdate(
                                        localManga,
                                        emptyList(),
                                        fetchDetails = false,
                                        fetchChapters = true,
                                    ).getChapters()
                            syncChaptersWithSource(db, chapters, localManga, source)
                        } catch (e: Exception) {
                            return@async null
                        }
                        localManga
                    }.await()

            if (result != null) {
                try {
                    val newManga =
                        sourceManager
                            .getOrStub(result.source)
                            .getMangaUpdate(result, emptyList(), fetchDetails = true, fetchChapters = false)
                            .getManga()
                    result.copyFrom(newManga)

                    db.insertManga(result).executeAsBlocking()
                } catch (e: CancellationException) {
                    // Ignore cancellations
                    throw e
                } catch (e: Exception) {
                }

                migratingManga.manga.migrationStatus = MigrationStatus.MANGA_FOUND
                migratingManga.manga.searchResult.set(result.id)
                refreshProcessState()
            } else {
                migratingManga.manga.migrationStatus = MigrationStatus.MANGA_NOT_FOUND
                activity?.toast(R.string.no_chapters_found_for_migration, Toast.LENGTH_LONG)
                refreshProcessState()
            }
        }
    }

    fun migrateMangas() {
        startBatchMigration(copy = false)
    }

    fun copyMangas() {
        startBatchMigration(copy = true)
    }

    fun cancelBatchMigration() {
        batchMigrateJob?.cancel()
    }

    private fun startBatchMigration(copy: Boolean) {
        if (batchMigrateJob?.isActive == true) return
        val total =
            adapter?.items?.count {
                it.manga.searchResult.initialized && it.manga.searchResult.content != null
            } ?: 0
        uiState =
            uiState.copy(
                batchMigration =
                    BatchMigrationUiState(
                        completed = 0,
                        total = total,
                        isCopy = copy,
                    ),
            )
        batchMigrateJob =
            launchUI {
                try {
                    val result =
                        adapter?.performMigrations(
                            copy = copy,
                            onProgress = { progress ->
                                withContext(Dispatchers.Main.immediate) {
                                    uiState =
                                        uiState.copy(
                                            batchMigration =
                                                BatchMigrationUiState(
                                                    completed = progress.completed,
                                                    total = progress.total,
                                                    currentTitle = progress.currentTitle,
                                                    isCopy = copy,
                                                    failedCount = progress.failedCount,
                                                ),
                                        )
                                }
                            },
                        )
                    uiState = uiState.copy(batchMigration = null)
                    if (result != null && result.failed > 0) {
                        val message =
                            resources?.getQuantityString(
                                R.plurals.migration_failed_count,
                                result.failed,
                                result.failed,
                            )
                        if (message != null) {
                            activity?.toast(message, Toast.LENGTH_LONG)
                        }
                    }
                    navigateOut()
                } catch (_: CancellationException) {
                    uiState = uiState.copy(batchMigration = null)
                    activity?.toast(R.string.migration_cancelled)
                } finally {
                    batchMigrateJob = null
                    uiState = uiState.copy(batchMigration = null)
                }
            }
    }

    private fun navigateOut() {
        if (migratingManga?.size == 1) {
            launchUI {
                val hasDetails = router.backstack.any { it.controller is MangaDetailsController }
                if (hasDetails) {
                    val manga =
                        migratingManga?.firstOrNull()?.searchResult?.get()?.let {
                            db.getManga(it).executeOnIO()
                        }
                    if (manga != null) {
                        val newStack =
                            router.backstack.filter {
                                it.controller !is MangaDetailsController &&
                                    it.controller !is MigrationListController &&
                                    it.controller !is PreMigrationController
                            } + MangaDetailsController(manga).withFadeTransaction()
                        router.setBackstack(newStack, FadeChangeHandler())
                        return@launchUI
                    }
                }
                if (isAttached) {
                    router.popController(this@MigrationListController)
                }
            }
        } else {
            if (isAttached) {
                router.popController(this@MigrationListController)
            }
        }
    }

    override fun handleBack(): Boolean {
        view?.let { view ->
            if (view.x != 0f || view.alpha != 1f) {
                val animatorSet = AnimatorSet()
                animatorSet.play(ObjectAnimator.ofFloat(view, View.ALPHA, view.alpha, 1f))
                val tA = ObjectAnimator.ofFloat(view, View.TRANSLATION_X, view.translationX, 0f)
                tA.addUpdateListener {
                    activityBinding?.backShadow?.let { backShadow ->
                        backShadow.x = view.x - backShadow.width
                    }
                }
                animatorSet.duration = 150
                animatorSet.doOnEnd {
                    activityBinding?.backShadow?.alpha = 0.25f
                    activityBinding?.backShadow?.isVisible = false
                }
                animatorSet.play(tA)
                animatorSet.start()
            }
        }
        activity
            ?.materialAlertDialog()
            ?.setTitle(R.string.stop_migrating)
            ?.setPositiveButton(R.string.stop) { _, _ ->
                cancelBatchMigration()
                if (isAttached) {
                    router.popController(this@MigrationListController)
                }
                migrationsJob?.cancel()
            }?.setNegativeButton(android.R.string.cancel, null)
            ?.show()
        return true
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.migration_list, menu)
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        // Initialize menu items.

        val allMangasDone = adapter?.allMangasDone() ?: return

        val menuCopy = menu.findItem(R.id.action_copy_manga)
        val menuMigrate = menu.findItem(R.id.action_migrate_manga)

        if (adapter?.itemCount == 1) {
            val res = resources ?: return
            menuMigrate.icon =
                VectorDrawableCompat.create(
                    res,
                    R.drawable.ic_done_24dp,
                    null,
                )
        }

        menuCopy.icon?.mutate()
        menuMigrate.icon?.mutate()
        val tintColor = activity?.getResourceColor(R.attr.actionBarTintColor) ?: Color.WHITE
        val translucentWhite = ColorUtils.setAlphaComponent(tintColor, 127)
        menuCopy.icon?.setTint(if (allMangasDone) tintColor else translucentWhite)
        menuMigrate?.icon?.setTint(if (allMangasDone) tintColor else translucentWhite)
        menuCopy.isEnabled = allMangasDone
        menuMigrate.isEnabled = allMangasDone
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val totalManga = adapter?.itemCount ?: 0
        val mangaSkipped = adapter?.mangasSkipped() ?: 0
        when (item.itemId) {
            R.id.action_copy_manga, R.id.action_migrate_manga -> {
                showCopyMigrateDialog(
                    R.id.action_copy_manga == item.itemId,
                    totalManga,
                    mangaSkipped,
                )
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun showCopyMigrateDialog(
        copy: Boolean,
        totalManga: Int,
        mangaSkipped: Int,
    ) {
        val activity = activity ?: return
        val confirmRes = if (copy) R.plurals.copy_manga else R.plurals.migrate_manga
        val skipping by lazy { activity.getString(R.string.skipping_, mangaSkipped) }
        val additionalString = if (mangaSkipped > 0) " $skipping" else ""
        val confirmString =
            activity.resources.getQuantityString(
                confirmRes,
                totalManga,
                totalManga,
                additionalString,
            )
        activity
            .materialAlertDialog()
            .setMessage(confirmString)
            .setPositiveButton(if (copy) R.string.copy_value else R.string.migrate) { _, _ ->
                if (copy) {
                    copyMangas()
                } else {
                    migrateMangas()
                }
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun canChangeTabs(block: () -> Unit): Boolean {
        if (batchMigrateJob?.isActive == true || migrationsJob?.isCancelled == false || adapter?.allMangasDone() == true) {
            activity
                ?.materialAlertDialog()
                ?.setTitle(R.string.stop_migrating)
                ?.setPositiveButton(R.string.stop) { _, _ ->
                    cancelBatchMigration()
                    block()
                    migrationsJob?.cancel()
                }?.setNegativeButton(android.R.string.cancel, null)
                ?.show()
            return false
        }
        return true
    }

    override fun handleOnBackProgressed(backEvent: BackEventCompat) {
        super.handleOnBackProgressed(backEvent)
        if (router.backstackSize > 1 && isControllerVisible) {
            previousController?.view?.let { view2 ->
                view2.alpha = 0f
                view2.x = 0f
            }
        }
    }

    companion object {
        const val CONFIG_EXTRA = "config_extra"
        const val TAG = "migration_list"
        internal const val SOURCE_FETCH_TIMEOUT_MS = 12_000L
        internal const val MAX_CONSECUTIVE_SOURCE_TIMEOUTS = 2
        internal const val MAX_CONCURRENT_MANGAS = 3
        internal const val MAX_CONCURRENT_PER_SOURCE = 2
        internal const val ROW_LOAD_CONCURRENCY = 8
        internal const val ROW_BATCH_WINDOW_MS = 60L
        internal const val ROW_BATCH_MAX_SIZE = 32

        fun create(config: MigrationProcedureConfig): MigrationListController =
            MigrationListController(
                Bundle().apply {
                    putParcelable(CONFIG_EXTRA, config)
                },
            )
    }
}

internal class MigrationRowStateBatcher<V>(
    private val scope: CoroutineScope,
    private val windowMs: Long = MigrationListController.ROW_BATCH_WINDOW_MS,
    private val maxBatchSize: Int = MigrationListController.ROW_BATCH_MAX_SIZE,
    private val onFlush: (Map<Long, V>) -> Unit,
) {
    private val pending = LinkedHashMap<Long, V>()
    private var flushJob: Job? = null
    private var pendingLoads = 0

    fun onLoadsScheduled(count: Int) {
        pendingLoads += count
    }

    fun retainActiveIds(activeIds: Set<Long>) {
        pending.keys.retainAll(activeIds)
    }

    fun onRowLoaded(
        id: Long,
        row: V,
        stillCurrent: Boolean,
    ) {
        if (pendingLoads > 0) pendingLoads--
        if (stillCurrent) {
            pending[id] = row
        }
        if (pending.isEmpty()) return
        if (pendingLoads == 0 || pending.size >= maxBatchSize) {
            flushNow()
        } else if (flushJob?.isActive != true) {
            flushJob =
                scope.launch {
                    delay(windowMs)
                    flushJob = null
                    flushNow()
                }
        }
    }

    fun flushNow() {
        flushJob?.cancel()
        flushJob = null
        if (pending.isEmpty()) return
        val batch = HashMap(pending)
        pending.clear()
        onFlush(batch)
    }

    fun cancel() {
        flushJob?.cancel()
        flushJob = null
        pending.clear()
        pendingLoads = 0
    }
}

internal class MigrationSourceCircuitBreaker(
    private val maxConsecutiveTimeouts: Int = MigrationListController.MAX_CONSECUTIVE_SOURCE_TIMEOUTS,
) {
    private val consecutiveTimeouts = ConcurrentHashMap<Long, AtomicInteger>()

    fun isOpen(sourceId: Long): Boolean =
        (consecutiveTimeouts[sourceId]?.get() ?: 0) >= maxConsecutiveTimeouts

    fun recordSuccess(sourceId: Long) {
        consecutiveTimeouts[sourceId]?.set(0)
    }

    fun recordTimeout(sourceId: Long): Int =
        consecutiveTimeouts.computeIfAbsent(sourceId) { AtomicInteger(0) }.incrementAndGet()

    fun consecutiveTimeoutCount(sourceId: Long): Int = consecutiveTimeouts[sourceId]?.get() ?: 0
}

internal class MigrationRunCoordinator(
    maxConcurrentMangas: Int = MigrationListController.MAX_CONCURRENT_MANGAS,
    private val maxConcurrentPerSource: Int = MigrationListController.MAX_CONCURRENT_PER_SOURCE,
    val sourceTimeoutMs: Long = MigrationListController.SOURCE_FETCH_TIMEOUT_MS,
    maxConsecutiveTimeouts: Int = MigrationListController.MAX_CONSECUTIVE_SOURCE_TIMEOUTS,
) {
    val mangaSemaphore = Semaphore(maxConcurrentMangas)
    val circuitBreaker = MigrationSourceCircuitBreaker(maxConsecutiveTimeouts)
    private val sourceSemaphores = ConcurrentHashMap<Long, Semaphore>()

    suspend fun <T> withSourcePermitAndTimeout(
        sourceId: Long,
        block: suspend () -> T,
    ): T? {
        if (circuitBreaker.isOpen(sourceId)) return null
        val sourceSemaphore = sourceSemaphores.computeIfAbsent(sourceId) { Semaphore(maxConcurrentPerSource) }
        return sourceSemaphore.withPermit {
            if (circuitBreaker.isOpen(sourceId)) return@withPermit null
            try {
                val result =
                    withTimeout(sourceTimeoutMs) {
                        block()
                    }
                circuitBreaker.recordSuccess(sourceId)
                result
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                circuitBreaker.recordTimeout(sourceId)
                Timber.w("Migration source %d timed out after %dms", sourceId, sourceTimeoutMs)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e)
                null
            }
        }
    }
}
