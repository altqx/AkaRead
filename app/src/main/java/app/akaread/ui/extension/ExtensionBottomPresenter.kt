package app.akaread.ui.extension

import android.content.pm.PackageInstaller
import app.akaread.R
import app.akaread.data.download.DownloadManager
import app.akaread.data.download.model.Download
import app.akaread.data.download.model.DownloadQueue
import app.akaread.di.AppGraph
import app.akaread.extension.ExtensionInstallerJob
import app.akaread.extension.ExtensionManager
import app.akaread.extension.model.ContentRating
import app.akaread.extension.model.ContentWarning
import app.akaread.extension.model.Extension
import app.akaread.extension.model.InstallStep
import app.akaread.extension.model.InstalledExtensionsOrder
import app.akaread.extension.model.isExtensionAllowed
import app.akaread.extension.util.ExtensionLoader
import app.akaread.ui.migration.BaseMigrationPresenter
import app.akaread.util.system.LocaleHelper
import app.akaread.util.system.isOnline
import app.akaread.util.system.launchUI
import app.akaread.util.system.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

typealias ExtensionIntallInfo = Pair<InstallStep, PackageInstaller.SessionInfo?>

private data class ExtensionSnapshot(
    val installed: List<Extension.Installed>,
    val untrusted: List<Extension.Untrusted>,
    val notLoaded: List<Extension.NotLoaded>,
    val available: List<Extension.Available>,
)

private data class ExtensionItemsResult(
    val items: List<ExtensionItem>,
    val updateDates: Map<String, Long>,
    val installDates: Map<String, Long>,
)

/**
 * Presenter of [ExtensionBottomSheet].
 */
class ExtensionBottomPresenter :
    BaseMigrationPresenter<ExtensionBottomSheet>(),
    DownloadQueue.DownloadListener {
    private var extensions = emptyList<ExtensionItem>()
    val downloadManager: DownloadManager = AppGraph.get().downloadManager

    private val currentDownloads = ConcurrentHashMap<String, ExtensionIntallInfo>()

    private var firstLoad = true

    override fun onCreate() {
        super.onCreate()
        downloadManager.addListener(this)
        presenterScope.launch {
            extensionManager.isFetchingAvailableExtensions.collect { fetching ->
                withContext(Dispatchers.Main) {
                    view?.setExtensionsLoading(fetching)
                }
            }
        }
        presenterScope.launch {
            val extensionJob =
                async {
                    val initial = toItems(currentSnapshot())
                    if (initial.items.isNotEmpty()) {
                        extensions = initial.items
                        withContext(Dispatchers.Main) {
                            view?.setExtensions(initial.items, false, initial.updateDates, initial.installDates)
                        }
                    }
                    extensionManager.findAvailableExtensions()
                    val result = toItems(currentSnapshot())
                    extensions = result.items
                    withContext(Dispatchers.Main) {
                        if (extensionManager.availableExtensionsErrorFlow.value == null) {
                            view?.markOnlineExtensionsFetched(extensionManager.lastFetchedExtensionRepos)
                        }
                        view?.setExtensions(result.items, false, result.updateDates, result.installDates)
                    }
                }
            val migrationJob = async { firstTimeMigration() }
            listOf(migrationJob, extensionJob).awaitAll()
        }
        presenterScope.launch {
            merge(
                extensionManager.installedExtensionsFlow.drop(1).map {},
                extensionManager.availableExtensionsFlow.drop(1).map {},
                preferences
                    .enabledLanguages()
                    .asFlow()
                    .distinctUntilChanged()
                    .drop(1)
                    .map {},
                preferences
                    .maxContentRating()
                    .asFlow()
                    .distinctUntilChanged()
                    .drop(1)
                    .map {},
                preferences
                    .enabledContentWarnings()
                    .asFlow()
                    .distinctUntilChanged()
                    .drop(1)
                    .map {},
                preferences
                    .applyContentWarningsToInstalled()
                    .asFlow()
                    .distinctUntilChanged()
                    .drop(1)
                    .map {},
            ).collect {
                refreshExtensions()
            }
        }
        presenterScope.launch {
            extensionManager.downloadSharedFlow
                .collect {
                    if (it.first.startsWith("Finished") || it.first.startsWith("Uninstalled")) {
                        when {
                            it.first == "Finished" -> {
                                firstLoad = true
                                currentDownloads.clear()
                            }
                            it.first.startsWith("Finished/Available/") -> {
                                firstLoad = true
                                if (it.second.first == InstallStep.Done) {
                                    withContext(NonCancellable + Dispatchers.Main) {
                                        view?.markOnlineExtensionsFetched(extensionManager.lastFetchedExtensionRepos)
                                    }
                                }
                            }
                            it.first.startsWith("Finished/") -> {
                                currentDownloads.remove(it.first.removePrefix("Finished/"))
                            }
                            it.first.startsWith("Uninstalled/") -> {
                                currentDownloads.remove(it.first.removePrefix("Uninstalled/"))
                            }
                        }
                        val result = toItems(currentSnapshot())
                        extensions = result.items
                        withContext(NonCancellable + Dispatchers.Main) {
                            view?.setExtensions(result.items, updateDates = result.updateDates, installDates = result.installDates)
                        }
                        return@collect
                    }
                    val extension =
                        extensions.find { item ->
                            it.first == item.extension.pkgName
                        } ?: return@collect
                    when (it.second.first) {
                        InstallStep.Installed, InstallStep.Error -> {
                            currentDownloads.remove(extension.extension.pkgName)
                        }
                        else -> {
                            currentDownloads[extension.extension.pkgName] = it.second
                        }
                    }
                    val item = updateInstallStep(extension.extension, it.second.first, it.second.second)
                    if (item != null) {
                        withContext(NonCancellable + Dispatchers.Main) { view?.downloadUpdate(item) }
                    }
                }
        }
    }

    fun refreshExtensions() {
        presenterScope.launch {
            val result = toItems(currentSnapshot())
            extensions = result.items
            withContext(Dispatchers.Main) {
                view?.setExtensions(result.items, false, result.updateDates, result.installDates)
            }
        }
    }

    private fun currentSnapshot() =
        ExtensionSnapshot(
            installed = extensionManager.installedExtensionsFlow.value,
            untrusted = extensionManager.untrustedExtensionsFlow.value,
            notLoaded = extensionManager.notLoadedExtensionsFlow.value,
            available = extensionManager.availableExtensionsFlow.value,
        )

    @Synchronized
    private fun toItems(snapshot: ExtensionSnapshot): ExtensionItemsResult {
        val context = view?.context ?: return ExtensionItemsResult(emptyList(), emptyMap(), emptyMap())
        val activeLangs = preferences.enabledLanguages().get()
        preferences.migrateContentRatingPreferences()
        val maxContentRating = preferences.maxContentRating().get()
        val enabledContentWarnings = preferences.getEnabledContentWarnings()
        val applyToInstalled = preferences.applyContentWarningsToInstalled().get()

        val (installed, untrusted, notLoaded, available) = snapshot

        val items = mutableListOf<ExtensionItem>()

        if (firstLoad) {
            val listOfExtensions = installed + untrusted + notLoaded + available
            listOfExtensions.forEach {
                val installInfo = extensionManager.getInstallInfo(it.pkgName) ?: return@forEach
                currentDownloads[it.pkgName] = installInfo
            }
            if (available.isNotEmpty()) {
                firstLoad = false
            }
        }

        val updatesSorted =
            installed
                .filter {
                    it.hasUpdate &&
                        (!applyToInstalled || isExtensionAllowed(it, maxContentRating, enabledContentWarnings))
                }.sortedBy { it.name }
        val sortOrder = InstalledExtensionsOrder.fromPreference(preferences)
        val installedFiltered =
            installed.filter {
                !it.hasUpdate &&
                    (!applyToInstalled || isExtensionAllowed(it, maxContentRating, enabledContentWarnings))
            }
        val updateDates =
            if (sortOrder == InstalledExtensionsOrder.RecentlyUpdated) {
                installedFiltered.associate { it.pkgName to ExtensionLoader.extensionUpdateDate(context, it) }
            } else {
                emptyMap()
            }
        val installDates =
            if (sortOrder == InstalledExtensionsOrder.RecentlyInstalled) {
                installedFiltered.associate { it.pkgName to ExtensionLoader.extensionInstallDate(context, it) }
            } else {
                emptyMap()
            }
        val installedSorted =
            installedFiltered.sortedWith(
                compareBy(
                    { !it.isObsolete },
                    {
                        when (sortOrder) {
                            InstalledExtensionsOrder.Name -> it.name
                            InstalledExtensionsOrder.RecentlyUpdated ->
                                Long.MAX_VALUE - (updateDates[it.pkgName] ?: 0L)
                            InstalledExtensionsOrder.RecentlyInstalled ->
                                Long.MAX_VALUE - (installDates[it.pkgName] ?: 0L)
                            InstalledExtensionsOrder.Language -> it.lang
                        }
                    },
                    { it.name },
                ),
            )
        val untrustedSorted = untrusted.sortedBy { it.name }
        val notLoadedSorted = notLoaded.sortedBy { it.name }
        val availableSorted =
            filterAvailableExtensions(
                available = available,
                installed = installed,
                untrusted = untrusted,
                notLoaded = notLoaded,
                activeLangs = activeLangs,
                maxContentRating = maxContentRating,
                enabledContentWarnings = enabledContentWarnings,
            )

        if (updatesSorted.isNotEmpty()) {
            val header =
                ExtensionGroupItem(
                    context.resources.getQuantityString(
                        R.plurals._updates_pending,
                        updatesSorted.size,
                        updatesSorted.size,
                    ),
                    updatesSorted.size,
                    updatesSorted.count { currentDownloads.containsKey(it.pkgName) } != updatesSorted.size,
                )
            items +=
                updatesSorted.map { extension ->
                    ExtensionItem(extension, header, currentDownloads[extension.pkgName])
                }
        }
        if (installedSorted.isNotEmpty() || untrustedSorted.isNotEmpty() || notLoadedSorted.isNotEmpty()) {
            val header =
                ExtensionGroupItem(
                    context.getString(R.string.installed),
                    installedSorted.size + untrustedSorted.size + notLoadedSorted.size,
                    installedSorting = preferences.installedExtensionsOrder().get(),
                )
            items +=
                installedSorted.map { extension ->
                    ExtensionItem(extension, header, currentDownloads[extension.pkgName])
                }
            items +=
                untrustedSorted.map { extension ->
                    ExtensionItem(extension, header)
                }
            items +=
                notLoadedSorted.map { extension ->
                    ExtensionItem(extension, header)
                }
        }
        if (availableSorted.isNotEmpty()) {
            val availableGroupedByLang =
                availableSorted
                    .groupBy { LocaleHelper.getSourceDisplayName(it.lang, context) }
                    .toSortedMap()

            availableGroupedByLang
                .forEach {
                    val header = ExtensionGroupItem(it.key, it.value.size)
                    items +=
                        it.value.map { extension ->
                            ExtensionItem(extension, header, currentDownloads[extension.pkgName])
                        }
                }
        }

        this.extensions = items
        return ExtensionItemsResult(items, updateDates, installDates)
    }

    fun getExtensionUpdateCount(): Int = preferences.extensionUpdatesCount().get()

    @Synchronized
    private fun updateInstallStep(
        extension: Extension,
        state: InstallStep?,
        session: PackageInstaller.SessionInfo?,
    ): ExtensionItem? {
        val extensions = extensions.toMutableList()
        val position = extensions.indexOfFirst { it.extension.pkgName == extension.pkgName }

        return if (position != -1) {
            val item =
                extensions[position].copy(
                    installStep = state,
                    session = session,
                )
            extensions[position] = item

            this.extensions = extensions
            item
        } else {
            null
        }
    }

    fun cancelExtensionInstall(extItem: ExtensionItem) {
        val sessionId = extItem.session?.sessionId
        if (sessionId != null) {
            extensionManager.cancelInstallation(sessionId)
        } else {
            extensionManager.cancelDownload(extItem.extension.pkgName)
        }
    }

    fun installExtension(extension: Extension.Available) {
        val context = view?.context
        if (context?.isOnline() == false) {
            context.toast(R.string.no_network_connection)
            return
        }
        presenterScope.launch {
            extensionManager
                .installExtension(
                    ExtensionManager.ExtensionInfo(extension),
                    presenterScope,
                ).collect {
                    when (it.first) {
                        InstallStep.Installed, InstallStep.Error -> {
                            currentDownloads.remove(extension.pkgName)
                        }
                        else -> {
                            currentDownloads[extension.pkgName] = it
                        }
                    }
                    val item = updateInstallStep(extension, it.first, it.second)
                    if (item != null) {
                        withContext(NonCancellable + Dispatchers.Main) { view?.downloadUpdate(item) }
                    }
                }
        }
    }

    fun updateExtension(extension: Extension.Installed) {
        val availableExt =
            extensionManager.availableExtensionsFlow.value.find { it.pkgName == extension.pkgName } ?: return
        installExtension(availableExt)
    }

    fun updateAllPendingExtensions() {
        updateExtensions(extensionManager.installedExtensionsFlow.value.filter { it.hasUpdate })
    }

    fun updateExtensions(extensions: List<Extension.Installed>) {
        if (extensions.isEmpty()) return
        val context = view?.context ?: return
        extensions.forEach {
            val pkgName = it.pkgName
            currentDownloads[pkgName] = InstallStep.Pending to null
            val item = updateInstallStep(it, InstallStep.Pending, null) ?: return@forEach
            view?.downloadUpdate(item)
        }
        val availableByPkg =
            extensionManager.availableExtensionsFlow.value.associateBy { it.pkgName }
        ExtensionInstallerJob.start(
            context,
            extensions.mapNotNull { extension ->
                availableByPkg[extension.pkgName]
            },
        )
    }

    fun uninstallExtension(pkgName: String) {
        extensionManager.uninstallExtension(pkgName)
    }

    val isFetchingAvailableExtensions: Boolean
        get() = extensionManager.isFetchingAvailableExtensions.value

    val lastFetchedExtensionRepos: Set<String>?
        get() = extensionManager.lastFetchedExtensionRepos

    val hasAvailableExtensionsError: Boolean
        get() = extensionManager.availableExtensionsErrorFlow.value != null

    fun findAvailableExtensions() {
        presenterScope.launch {
            extensionManager.findAvailableExtensions()
            val result = toItems(currentSnapshot())
            extensions = result.items
            withContext(Dispatchers.Main) {
                if (extensionManager.availableExtensionsErrorFlow.value == null) {
                    view?.markOnlineExtensionsFetched(extensionManager.lastFetchedExtensionRepos)
                }
                view?.setExtensions(result.items, false, result.updateDates, result.installDates)
            }
        }
    }

    fun trustExtension(
        pkgName: String,
        versionCode: Long,
        signatureHash: String,
    ) {
        extensionManager.trust(pkgName, versionCode, signatureHash)
    }

    override fun updateDownload(download: Download) = updateDownloads()

    override fun updateDownloads() {
        presenterScope.launchUI {
            view?.updateDownloadStatus(!downloadManager.isPaused())
        }
    }
}

internal fun filterAvailableExtensions(
    available: List<Extension.Available>,
    installed: List<Extension.Installed>,
    untrusted: List<Extension.Untrusted>,
    notLoaded: List<Extension.NotLoaded>,
    activeLangs: Set<String>,
    maxContentRating: ContentRating,
    enabledContentWarnings: Set<ContentWarning>,
): List<Extension.Available> {
    if (available.isEmpty() || activeLangs.isEmpty()) return emptyList()
    val excludedPkgNames = HashSet<String>(installed.size + untrusted.size + notLoaded.size)
    installed.mapTo(excludedPkgNames) { it.pkgName }
    untrusted.mapTo(excludedPkgNames) { it.pkgName }
    notLoaded.mapTo(excludedPkgNames) { it.pkgName }
    return available
        .filter { avail ->
            avail.pkgName !in excludedPkgNames &&
                avail.lang in activeLangs &&
                isExtensionAllowed(avail, maxContentRating, enabledContentWarnings)
        }.sortedBy { it.name }
}
