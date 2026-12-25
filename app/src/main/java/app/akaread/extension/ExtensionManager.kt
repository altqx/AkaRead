package app.akaread.extension

import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Parcelable
import app.akaread.R
import app.akaread.crash.ExtensionSafeMode
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.api.ExtensionApi
import app.akaread.extension.model.Extension
import app.akaread.extension.model.InstallStep
import app.akaread.extension.model.LoadResult
import app.akaread.extension.util.ExtensionInstallReceiver
import app.akaread.extension.util.ExtensionInstaller
import app.akaread.extension.util.ExtensionLoader
import app.akaread.extension.util.SourceMigratorRunner
import app.akaread.extension.util.TrustExtension
import eu.kanade.tachiyomi.source.Source
import app.akaread.ui.extension.ExtensionIntallInfo
import app.akaread.util.system.launchNow
import app.akaread.di.AppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import timber.log.Timber
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * The manager of extensions installed as another apk which extend the available sources. It handles
 * the retrieval of remotely available extensions as well as installing, updating and removing them.
 * To avoid malicious distribution, every extension must be signed and it will only be loaded if its
 * signature is trusted, otherwise the user will be prompted with a warning to trust it before being
 * loaded.
 *
 * @param context The application context.
 * @param preferences The application preferences.
 */
class ExtensionManager(
    private val context: Context,
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
    private val trustExtension: TrustExtension = AppGraph.get().trustExtension,
    private val api: ExtensionApi = ExtensionApi(),
) {
    /**
     * The installer which installs, updates and uninstalls the extensions.
     */
    private val installer by lazy { ExtensionInstaller(context) }

    private val sourceMigratorRunner by lazy { SourceMigratorRunner(context) }

    private val iconMap = ConcurrentHashMap<String, Drawable>()
    private val extensionsLock = Any()

    @Volatile
    private var sourcePackageMap = ConcurrentHashMap<Long, String>()

    val downloadSharedFlow = installer.downloadSharedFlow

    private fun getExtension(downloadId: Long): String? = installer.packageNameFor(downloadId)

    /**
     * Relay used to notify the installed extensions.
     */
    private val _installedExtensionsFlow = MutableStateFlow(emptyList<Extension.Installed>())
    val installedExtensionsFlow = _installedExtensionsFlow.asStateFlow()

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized = _isInitialized.asStateFlow()

    private val _safeModeActive = MutableStateFlow(ExtensionSafeMode.isEnabled(context))
    val safeModeActive = _safeModeActive.asStateFlow()

    private val initialLoadComplete = CompletableDeferred<Unit>()

    suspend fun awaitLoaded() {
        initialLoadComplete.await()
    }

    private var subLanguagesEnabledOnFirstRun = preferences.enabledLanguages().isSet()

    fun getAppIconForSource(source: Source): Drawable? = getAppIconForSource(source.id)

    fun getPackageName(sourceId: Long): String? = sourcePackageMap[sourceId]

    private fun getAppIconForSource(sourceId: Long): Drawable? {
        val pkgName = getPackageName(sourceId) ?: return null
        iconMap[pkgName]?.let { return it }
        val loadedIcon = _installedExtensionsFlow.value.find { it.pkgName == pkgName }?.icon
        if (loadedIcon != null) {
            iconMap[pkgName] = loadedIcon
            return loadedIcon
        }
        return try {
            ExtensionLoader
                .getExtensionPackageInfoFromPkgName(context, pkgName)
                ?.applicationInfo
                ?.loadIcon(context.packageManager)
                ?.also { iconMap[pkgName] = it }
        } catch (_: Exception) {
            null
        }
    }

    private fun updateInstalledExtensions(
        transform: (List<Extension.Installed>) -> List<Extension.Installed>,
    ): List<Extension.Installed> =
        synchronized(extensionsLock) {
            val current = _installedExtensionsFlow.value
            val next = transform(current)
            if (next !== current) {
                applyInstalledExtensionsLocked(next)
            }
            next
        }

    private fun applyInstalledExtensionsLocked(extensions: List<Extension.Installed>) {
        val nextMap = ConcurrentHashMap<Long, String>(extensions.size * 2)
        for (ext in extensions) {
            for (source in ext.sources) {
                nextMap[source.id] = ext.pkgName
            }
        }
        sourcePackageMap = nextMap
        _installedExtensionsFlow.value = extensions
    }

    /**
     * Relay used to notify the available extensions.
     */
    private val _availableExtensionsFlow = MutableStateFlow(emptyList<Extension.Available>())
    val availableExtensionsFlow = _availableExtensionsFlow.asStateFlow()

    private val _availableExtensionsErrorFlow = MutableStateFlow<Throwable?>(null)
    val availableExtensionsErrorFlow = _availableExtensionsErrorFlow.asStateFlow()

    private val _isFetchingAvailableExtensions = MutableStateFlow(false)
    val isFetchingAvailableExtensions = _isFetchingAvailableExtensions.asStateFlow()

    private val availableFetchLock = Any()
    private var inFlightFetchRepos: Set<String>? = null
    private var inFlightFetchJob: Job? = null

    @Volatile
    private var lastFetchedRepos: Set<String>? = null

    val lastFetchedExtensionRepos: Set<String>?
        get() = lastFetchedRepos

    @Volatile
    private var availableSources = ConcurrentHashMap<Long, Extension.AvailableSource>()

    private val _untrustedExtensionsFlow = MutableStateFlow(emptyList<Extension.Untrusted>())
    val untrustedExtensionsFlow = _untrustedExtensionsFlow.asStateFlow()

    private val _notLoadedExtensionsFlow = MutableStateFlow(emptyList<Extension.NotLoaded>())
    val notLoadedExtensionsFlow = _notLoadedExtensionsFlow.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        initExtensions()
        ExtensionInstallReceiver(InstallationListener()).register(context)
        scope.launch {
            merge(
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
                reloadInstalledExtensions()
            }
        }
        scope.launch {
            preferences
                .extensionRepos()
                .asFlow()
                .distinctUntilChanged()
                .drop(1)
                .collectLatest { repos ->
                    if (repos != lastFetchedRepos) {
                        findAvailableExtensions()
                    }
                }
        }
    }

    /**
     * Loads and registers the installed extensions.
     */
    private fun initExtensions() {
        scope.launch {
            var installed: List<Extension.Installed> = emptyList()
            try {
                preferences.migrateContentRatingPreferences()
                if (ExtensionSafeMode.isEnabled(context)) {
                    _safeModeActive.value = true
                    publishLoadedExtensions(emptyList())
                } else {
                    _safeModeActive.value = false
                    publishLoadedExtensions(ExtensionLoader.loadExtensions(context))
                    installed = _installedExtensionsFlow.value
                    val available = _availableExtensionsFlow.value
                    if (available.isNotEmpty()) {
                        updatedInstalledExtensionsStatuses(available)
                    }
                }
            } finally {
                _isInitialized.value = true
                initialLoadComplete.complete(Unit)
            }
            if (installed.isNotEmpty()) {
                launchSourceMigrators(installed)
            }
        }
    }

    fun enterSafeMode() {
        ExtensionSafeMode.enable(context)
        _safeModeActive.value = true
        publishLoadedExtensions(emptyList())
    }

    fun exitSafeModeAndReload() {
        ExtensionSafeMode.disable(context)
        _safeModeActive.value = false
        scope.launch {
            reloadInstalledExtensions()
        }
    }

    suspend fun runSourceMigratorsForAllInstalled() {
        awaitLoaded()
        val installed = _installedExtensionsFlow.value
        if (installed.none { !it.migratorClassName.isNullOrBlank() }) return
        sourceMigratorRunner.runForExtensions(installed, installed)
    }

    private fun launchSourceMigrators(extensions: List<Extension.Installed>) {
        if (extensions.none { !it.migratorClassName.isNullOrBlank() }) return
        scope.launch {
            runCatching {
                sourceMigratorRunner.runForExtensions(extensions, _installedExtensionsFlow.value)
            }.onFailure { e ->
                if (e is CancellationException) throw e
                Timber.e(e, "Failed to run source migrators")
            }
        }
    }

    private suspend fun reloadInstalledExtensions() {
        if (ExtensionSafeMode.isEnabled(context)) {
            _safeModeActive.value = true
            publishLoadedExtensions(emptyList())
            return
        }
        _safeModeActive.value = false
        publishLoadedExtensions(ExtensionLoader.loadExtensions(context))
        updatedInstalledExtensionsStatuses(_availableExtensionsFlow.value)
        launchSourceMigrators(_installedExtensionsFlow.value)
    }

    private fun publishLoadedExtensions(extensions: List<LoadResult>) {
        val installed =
            extensions
                .filterIsInstance<LoadResult.Success>()
                .map { it.extension }
        val installedPkgNames = HashSet<String>(installed.size)
        for (ext in installed) {
            installedPkgNames.add(ext.pkgName)
        }
        val untrusted =
            extensions
                .filterIsInstance<LoadResult.Untrusted>()
                .map { it.extension }
        val notLoaded =
            extensions
                .filterIsInstance<LoadResult.NotLoaded>()
                .map { it.extension }

        synchronized(extensionsLock) {
            iconMap.keys.retainAll(installedPkgNames)
            applyInstalledExtensionsLocked(installed)
            _untrustedExtensionsFlow.value = untrusted
            _notLoadedExtensionsFlow.value = notLoaded
        }
    }

    fun isInstalledByApp(extension: Extension.Available): Boolean = ExtensionLoader.isExtensionInstalledByApp(context, extension.pkgName)

    /**
     * Finds the available extensions in the [api] and updates [availableExtensionsFlow].
     */
    suspend fun findAvailableExtensions() {
        val currentRepos = preferences.extensionRepos().get()
        val job =
            synchronized(availableFetchLock) {
                val activeJob = inFlightFetchJob
                if (activeJob != null && activeJob.isActive && inFlightFetchRepos == currentRepos) {
                    activeJob
                } else {
                    activeJob?.cancel()
                    inFlightFetchRepos = currentRepos
                    _isFetchingAvailableExtensions.value = true
                    val launchedJob =
                        scope.launch(start = CoroutineStart.LAZY) {
                            val currentJob = coroutineContext[Job]
                            try {
                                runAvailableExtensionsFetch()
                            } finally {
                                synchronized(availableFetchLock) {
                                    if (inFlightFetchJob === currentJob) {
                                        inFlightFetchJob = null
                                        inFlightFetchRepos = null
                                        _isFetchingAvailableExtensions.value = false
                                    }
                                }
                            }
                        }
                    inFlightFetchJob = launchedJob
                    launchedJob.start()
                    launchedJob
                }
            }
        job.join()
    }

    private suspend fun runAvailableExtensionsFetch() {
        var error: Throwable? = null
        val availableExtensions =
            try {
                api.findExtensions()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e
                Timber.e(e, context.getString(R.string.extension_api_error))
                null
            }
        kotlin.coroutines.coroutineContext.ensureActive()
        _availableExtensionsErrorFlow.value = error
        if (availableExtensions != null) {
            lastFetchedRepos = preferences.extensionRepos().get()
            reloadNewlyTrustedExtensions()
            enableAdditionalSubLanguages(availableExtensions)
            _availableExtensionsFlow.value = availableExtensions
            updatedInstalledExtensionsStatuses(availableExtensions)
            setupAvailableSourcesMap()
        }
        val step = if (error == null) InstallStep.Done else InstallStep.Error
        emitToInstaller("Finished/Available/${_availableExtensionsFlow.value.size}", (step to null))
    }

    private fun reloadNewlyTrustedExtensions() {
        if (ExtensionSafeMode.isEnabled(context)) return
        val untrusted = _untrustedExtensionsFlow.value
        if (untrusted.isEmpty()) return
        val promoted = mutableListOf<Extension.Installed>()
        val promotedPkgs = mutableSetOf<String>()
        for (ext in untrusted) {
            val result = ExtensionLoader.loadExtensionFromPkgName(context, ext.pkgName)
            if (result is LoadResult.Success) {
                promoted += result.extension
                promotedPkgs += ext.pkgName
            }
        }
        if (promoted.isEmpty()) return
        synchronized(extensionsLock) {
            _untrustedExtensionsFlow.update { list -> list.filterNot { it.pkgName in promotedPkgs } }
            val updated = _installedExtensionsFlow.value.filterNot { it.pkgName in promotedPkgs } + promoted
            applyInstalledExtensionsLocked(updated)
        }
    }

    /**
     * Enables the additional sub-languages in the app first run. This addresses
     * the issue where users still need to enable some specific languages even when
     * the device language is inside that major group. As an example, if a user
     * has a zh device language, the app will also enable zh-Hans and zh-Hant.
     *
     * If the user have already changed the enabledLanguages preference value once,
     * the new languages will not be added to respect the user enabled choices.
     */
    private fun enableAdditionalSubLanguages(extensions: List<Extension.Available>) {
        if (subLanguagesEnabledOnFirstRun || extensions.isEmpty()) {
            return
        }

        // Use the source lang as some aren't present on the extension level.
        val availableLanguages =
            extensions
                .flatMap(Extension.Available::sources)
                .distinctBy(Extension.AvailableSource::lang)
                .map(Extension.AvailableSource::lang)

        val deviceLanguage = Locale.getDefault().language
        val defaultLanguages = preferences.enabledLanguages().defaultValue
        val languagesToEnable =
            availableLanguages.filter {
                it != deviceLanguage && it.startsWith(deviceLanguage) && !it.startsWith("en")
            }

        preferences.enabledLanguages().set(defaultLanguages + languagesToEnable)
        subLanguagesEnabledOnFirstRun = true
    }

    private fun setupAvailableSourcesMap() {
        val nextSources = ConcurrentHashMap<Long, Extension.AvailableSource>()
        _availableExtensionsFlow.value.forEach { ext ->
            ext.sources.forEach { nextSources[it.id] = it }
        }
        availableSources = nextSources
    }

    fun getStubSource(id: Long) = availableSources[id]

    /**
     * Sets the update field of the installed extensions with the given [availableExtensions].
     *
     * @param availableExtensions The list of extensions given by the [api].
     */
    private fun updatedInstalledExtensionsStatuses(availableExtensions: List<Extension.Available>) {
        if (availableExtensions.isEmpty()) {
            preferences.extensionUpdatesCount().set(0)
            return
        }
        val availableByPkg = HashMap<String, Extension.Available>(availableExtensions.size)
        for (ext in availableExtensions) {
            availableByPkg[ext.pkgName] = ext
        }
        val updatedInstalled =
            updateInstalledExtensions { current ->
                val mutInstalledExtensions = current.toMutableList()
                var changed = false
                for ((index, installedExt) in mutInstalledExtensions.withIndex()) {
                    val availableExt = availableByPkg[installedExt.pkgName]
                    val updatedExt = reconcileInstalledExtension(installedExt, availableExt)
                    if (updatedExt !== installedExt) {
                        mutInstalledExtensions[index] = updatedExt
                        changed = true
                    }
                }
                if (changed) mutInstalledExtensions else current
            }
        preferences.extensionUpdatesCount().set(updatedInstalled.count { it.hasUpdate })
    }

    /**
     * Returns a flow of the installation process for the given extension. It will complete
     * once the extension is installed or throws an error. The process will be canceled the scope
     * is canceled before its completion.
     *
     * @param extension The extension to be installed.
     */
    suspend fun installExtension(
        extension: ExtensionInfo,
        scope: CoroutineScope,
    ): Flow<ExtensionIntallInfo> = installer.downloadAndInstall(api.getApkUrl(extension), extension, scope)

    /**
     * Sets the result of the installation of an extension.
     *
     * @param downloadId The id of the download.
     * @param result Whether the extension was installed or not.
     */
    fun setInstallationResult(
        downloadId: Long,
        result: Boolean,
    ) {
        val pkgName = getExtension(downloadId) ?: return
        setInstallationResult(pkgName, result)
    }

    fun cleanUpInstallation(pkgName: String) {
        installer.cleanUpInstallation(pkgName)
    }

    fun setInstallationResult(
        pkgName: String,
        result: Boolean,
    ) {
        installer.setInstallationResult(pkgName, result)
    }

    /** Sets the result of the installation of an extension.
     *
     * @param sessionId The id of the download.
     */
    fun cancelInstallation(sessionId: Int) {
        installer.cancelInstallation(sessionId)
    }

    fun cancelDownload(pkgName: String) {
        installer.cancelDownload(pkgName)
    }

    /**
     * Sets the result of the installation of an extension.
     *
     * @param downloadId The id of the download.
     */
    fun setInstalling(
        downloadId: Long,
        sessionId: Int,
    ) {
        val pkgName = getExtension(downloadId) ?: return
        installer.setInstalling(pkgName, sessionId)
    }

    suspend fun setPending(pkgName: String) {
        installer.setPending(pkgName)
    }

    fun getInstallInfo(pkgName: String): ExtensionIntallInfo? {
        val sessionInfo =
            installer.sessionIdFor(pkgName)?.let { sessionId ->
                context.packageManager.packageInstaller.getSessionInfo(sessionId)
            }
        val installStep =
            when {
                sessionInfo != null -> InstallStep.Installing
                installer.hasActiveDownload(pkgName) -> InstallStep.Downloading
                ExtensionInstallerJob
                    .activeInstalls()
                    .contains(pkgName) -> InstallStep.Pending
                else -> return null
            }
        return ExtensionIntallInfo(installStep, sessionInfo)
    }

    /**
     * Uninstalls the extension that matches the given package name.
     *
     * @param pkgName The package name of the application to uninstall.
     */
    fun uninstallExtension(pkgName: String) {
        ExtensionLoader.uninstallPrivateExtension(context, pkgName)
        installer.uninstallApk(pkgName)
    }

    /**
     * Adds the given extension to the list of trusted extensions. It also loads in background the
     * now trusted extensions.
     *
     * @param pkgName the package name of the extension to trust
     * @param versionCode the version code of the extension to trust
     * @param signatureHash the signature hash of the extension to trust
     */
    fun trust(
        pkgName: String,
        versionCode: Long,
        signatureHash: String,
    ) {
        if (ExtensionSafeMode.isEnabled(context)) return
        val nowTrustedExtensions =
            synchronized(extensionsLock) {
                val matching =
                    _untrustedExtensionsFlow.value
                        .filter { it.pkgName == pkgName && it.versionCode == versionCode }
                if (matching.isEmpty()) return
                trustExtension.trust(pkgName, versionCode, signatureHash)
                _untrustedExtensionsFlow.update { list ->
                    list.filterNot { it.pkgName == pkgName && it.versionCode == versionCode }
                }
                matching
            }

        launchNow {
            val newlyTrusted = mutableListOf<Extension.Installed>()
            nowTrustedExtensions
                .map { extension ->
                    async { ExtensionLoader.loadExtensionFromPkgName(context, extension.pkgName) }
                }.awaitAll()
                .forEach { result ->
                    when (result) {
                        is LoadResult.Success -> {
                            registerNewExtension(result.extension)
                            newlyTrusted.add(result.extension)
                        }
                        is LoadResult.NotLoaded -> registerNotLoadedExtension(result.extension)
                        else -> {}
                    }
                }
            launchSourceMigrators(newlyTrusted)
        }
    }

    private fun registerNotLoadedExtension(extension: Extension.NotLoaded) {
        synchronized(extensionsLock) {
            iconMap.remove(extension.pkgName)
            applyInstalledExtensionsLocked(_installedExtensionsFlow.value.filterNot { it.pkgName == extension.pkgName })
            _untrustedExtensionsFlow.update { list -> list.filterNot { it.pkgName == extension.pkgName } }
            _notLoadedExtensionsFlow.update { list ->
                list.filterNot { it.pkgName == extension.pkgName } + extension
            }
        }
        emitToInstaller(
            "Finished/${extension.pkgName}",
            ExtensionIntallInfo(InstallStep.Done, null),
        )
    }

    /**
     * Registers the given extension in this and the source managers.
     *
     * @param extension The extension to be registered.
     */
    private fun registerNewExtension(extension: Extension.Installed) {
        synchronized(extensionsLock) {
            iconMap.remove(extension.pkgName)
            applyInstalledExtensionsLocked(
                _installedExtensionsFlow.value.filterNot { it.pkgName == extension.pkgName } + extension,
            )
            _untrustedExtensionsFlow.update { list -> list.filterNot { it.pkgName == extension.pkgName } }
            _notLoadedExtensionsFlow.update { list -> list.filterNot { it.pkgName == extension.pkgName } }
        }
        emitToInstaller(
            "Finished/${extension.pkgName}",
            ExtensionIntallInfo(InstallStep.Installed, null),
        )
    }

    /**
     * Registers the given updated extension in this and the source managers previously removing
     * the outdated ones.
     *
     * @param extension The extension to be registered.
     */
    private fun registerUpdatedExtension(extension: Extension.Installed) {
        registerNewExtension(extension)
    }

    fun emitToInstaller(
        name: String,
        extensionInfo: ExtensionIntallInfo,
    ) = installer.emitToFlow(name, extensionInfo)

    /**
     * Unregisters the extension in this and the source managers given its package name. Note this
     * method is called for every uninstalled application in the system.
     *
     * @param pkgName The package name of the uninstalled application.
     */
    private fun unregisterExtension(pkgName: String) {
        synchronized(extensionsLock) {
            iconMap.remove(pkgName)
            val currentInstalled = _installedExtensionsFlow.value
            if (currentInstalled.any { it.pkgName == pkgName }) {
                applyInstalledExtensionsLocked(currentInstalled.filterNot { it.pkgName == pkgName })
            }
            _untrustedExtensionsFlow.update { list -> list.filterNot { it.pkgName == pkgName } }
            _notLoadedExtensionsFlow.update { list -> list.filterNot { it.pkgName == pkgName } }
        }
        installer.emitToFlow("Uninstalled/$pkgName", ExtensionIntallInfo(InstallStep.Done, null))
    }

    /**
     * Listener which receives events of the extensions being installed, updated or removed.
     */
    private inner class InstallationListener : ExtensionInstallReceiver.Listener {
        override fun onExtensionInstalled(extension: Extension.Installed) {
            val registered = extension.withUpdateCheck()
            registerNewExtension(registered)
            preferences.extensionUpdatesCount().set(installedExtensionsFlow.value.count { it.hasUpdate })
            launchSourceMigrators(listOf(registered))
        }

        override fun onExtensionUpdated(extension: Extension.Installed) {
            val registered = extension.withUpdateCheck()
            registerUpdatedExtension(registered)
            preferences.extensionUpdatesCount().set(installedExtensionsFlow.value.count { it.hasUpdate })
            launchSourceMigrators(listOf(registered))
        }

        override fun onExtensionUntrusted(extension: Extension.Untrusted) {
            synchronized(extensionsLock) {
                iconMap.remove(extension.pkgName)
                val currentInstalled = _installedExtensionsFlow.value
                if (currentInstalled.any { it.pkgName == extension.pkgName }) {
                    applyInstalledExtensionsLocked(currentInstalled.filterNot { it.pkgName == extension.pkgName })
                }
                _notLoadedExtensionsFlow.update { list -> list.filterNot { it.pkgName == extension.pkgName } }
                _untrustedExtensionsFlow.update { list ->
                    list.filterNot { it.pkgName == extension.pkgName } + extension
                }
            }
            preferences.extensionUpdatesCount().set(installedExtensionsFlow.value.count { it.hasUpdate })
            emitToInstaller(
                "Finished/${extension.pkgName}",
                ExtensionIntallInfo(InstallStep.Done, null),
            )
        }

        override fun onExtensionNotLoaded(extension: Extension.NotLoaded) {
            registerNotLoadedExtension(extension)
            preferences.extensionUpdatesCount().set(installedExtensionsFlow.value.count { it.hasUpdate })
        }

        override fun onPackageUninstalled(pkgName: String) {
            unregisterExtension(pkgName)
            preferences.extensionUpdatesCount().set(installedExtensionsFlow.value.count { it.hasUpdate })
        }
    }

    /**
     * Extension method to set the update field of an installed extension.
     */
    private fun Extension.Installed.withUpdateCheck(): Extension.Installed = if (updateExists()) copy(hasUpdate = true) else this

    private fun Extension.Installed.updateExists(availableExtension: Extension.Available? = null): Boolean {
        val availableExt =
            availableExtension ?: availableExtensionsFlow.value.find { it.pkgName == pkgName }
                ?: return false

        return availableExt.isUpdateFor(this)
    }

    @kotlinx.serialization.Serializable
    @Parcelize
    data class ExtensionInfo(
        val apkName: String,
        val pkgName: String,
        val name: String,
        val versionCode: Long,
        val libVersion: Double,
        val repoUrl: String,
    ) : Parcelable {
        constructor(extension: Extension.Available) : this(
            apkName = extension.apkName,
            pkgName = extension.pkgName,
            name = extension.name,
            versionCode = extension.versionCode,
            libVersion = extension.libVersion,
            repoUrl = extension.repoUrl,
        )
    }

    companion object {
        fun canAutoInstallUpdates(checkIfShizukuIsRunning: Boolean = false): Boolean {
            val prefs = AppGraph.get().preferencesHelper.extensionInstaller().get()
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ||
                (
                    prefs == ExtensionInstaller.SHIZUKU &&
                        (!checkIfShizukuIsRunning || ShizukuInstaller.isShizukuRunning())
                ) ||
                prefs == ExtensionInstaller.PRIVATE
        }
    }
}

internal fun reconcileInstalledExtension(
    installedExt: Extension.Installed,
    availableExt: Extension.Available?,
): Extension.Installed {
    val isObsolete = availableExt == null
    var updated = if (installedExt.isObsolete != isObsolete) installedExt.copy(isObsolete = isObsolete) else installedExt
    if (availableExt != null) {
        val hasUpdate = availableExt.isUpdateFor(updated)
        if (updated.hasUpdate != hasUpdate || updated.repoUrl != availableExt.repoUrl) {
            updated =
                updated.copy(
                    hasUpdate = hasUpdate,
                    repoUrl = availableExt.repoUrl,
                )
        }
    }
    return updated
}
