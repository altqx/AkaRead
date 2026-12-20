package app.akaread.extension.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.os.Build
import androidx.core.net.toUri
import app.akaread.R
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.ExtensionInstallerJob
import app.akaread.extension.ExtensionManager
import app.akaread.extension.ShizukuInstaller
import app.akaread.extension.model.InstallStep
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import app.akaread.ui.extension.ExtensionIntallInfo
import app.akaread.util.storage.getUriCompat
import app.akaread.util.system.hasMiuiPackageInstaller
import app.akaread.util.system.isAppInForeground
import app.akaread.util.system.isOnline
import app.akaread.util.system.isPackageInstalled
import app.akaread.util.system.launchUI
import app.akaread.util.system.toast
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okhttp3.Request
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds

/**
 * The installer which installs, updates and uninstalls the extensions.
 *
 * @param context The application context.
 */
internal class ExtensionInstaller(
    private val context: Context,
) {
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
    private val networkHelper: NetworkHelper by fromAppGraph { it.networkHelper }
    private val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }

    private val installTracker = ExtensionInstallTracker<MutableStateFlow<ExtensionIntallInfo>>()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val shizukuLock = Any()
    private var installer: ShizukuInstaller? = null

    private val shizukuInstaller: ShizukuInstaller?
        get() =
            synchronized(shizukuLock) {
                installer ?: run {
                    try {
                        installer =
                            ShizukuInstaller(context) { finished ->
                                synchronized(shizukuLock) {
                                    if (installer === finished) {
                                        installer = null
                                    }
                                }
                                finished.onDestroy()
                                ioScope.launch {
                                    delay(500.milliseconds)
                                    _downloadsSharedFlow.emit("Finished" to (InstallStep.Installed to null))
                                }
                            }
                    } catch (e: Exception) {
                        ioScope.launchUI {
                            context.toast(e.message)
                        }
                    }
                    installer
                }
            }

    private val _downloadsSharedFlow = MutableSharedFlow<Pair<String, ExtensionIntallInfo>>()
    val downloadSharedFlow = _downloadsSharedFlow.asSharedFlow()

    fun packageNameFor(downloadId: Long): String? = installTracker.packageNameFor(downloadId)

    fun sessionIdFor(pkgName: String): Int? = installTracker.sessionIdFor(pkgName)

    fun hasActiveDownload(pkgName: String): Boolean = installTracker.isActive(pkgName)

    fun emitToFlow(
        name: String,
        extensionInfo: ExtensionIntallInfo,
    ) = ioScope.launch { _downloadsSharedFlow.emit(name to extensionInfo) }

    fun downloadAndInstall(
        url: String,
        extension: ExtensionManager.ExtensionInfo,
        scope: CoroutineScope,
    ): Flow<ExtensionIntallInfo> {
        val pkgName = extension.pkgName

        if (!context.isOnline()) {
            return flowOf(ExtensionIntallInfo(InstallStep.Error, null))
        }

        activeJobs.remove(pkgName)?.cancel()
        installTracker.removeSession(pkgName)?.let { sessionId ->
            try {
                context.packageManager.packageInstaller.abandonSession(sessionId)
            } catch (_: Exception) {
            }
        }

        val stepFlow = MutableStateFlow(ExtensionIntallInfo(InstallStep.Pending, null))
        val downloadId = installTracker.start(pkgName, stepFlow)

        val job =
            scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                val currentJob = coroutineContext[Job]
                val tmpFile = apkFileFor(pkgName)
                try {
                    updateStep(pkgName, downloadId, InstallStep.Downloading)
                    val request = Request.Builder().url(url).build()
                    networkHelper.client.newCall(request).await().use { response ->
                        if (!response.isSuccessful) {
                            throw IOException("Failed to download extension (HTTP ${response.code})")
                        }
                        // Interruptible so cancelDownload stops the body read too
                        runInterruptible {
                            response.body.byteStream().use { input ->
                                tmpFile.outputStream().use { output ->
                                    input.copyTo(output)
                                }
                            }
                        }
                    }

                    val expectedSigningKey =
                        findRepoSigningKey(preferences.extensionRepoMetadata().get(), extension.repoUrl)
                    val packageInfo = ExtensionLoader.getArchivePackageInfo(context, tmpFile)
                    if (expectedSigningKey != null) {
                        val signatures = packageInfo?.let { ExtensionLoader.getSignatures(it) }.orEmpty()
                        if (packageInfo == null || !signingKeyMatches(signatures, expectedSigningKey)) {
                            tmpFile.delete()
                            throw SecurityException(
                                context.getString(R.string.extension_signature_mismatch, extension.name),
                            )
                        }
                    }

                    ensureActive()
                    updateStep(pkgName, downloadId, InstallStep.Loading)
                    installApk(downloadId, pkgName, tmpFile, packageInfo)
                } catch (e: CancellationException) {
                    if (activeJobs[pkgName] === currentJob) {
                        tmpFile.delete()
                        deleteDownload(pkgName)
                    }
                    throw e
                } catch (e: Exception) {
                    if (activeJobs[pkgName] === currentJob) {
                        tmpFile.delete()
                        Timber.e(e, "Failed to download or verify extension %s", pkgName)
                        if (e is SecurityException) {
                            ioScope.launchUI {
                                context.toast(
                                    e.message ?: context.getString(R.string.could_not_install_extension),
                                )
                            }
                        }
                        setInstallationResult(pkgName, false)
                    }
                } finally {
                    if (currentJob != null) {
                        activeJobs.remove(pkgName, currentJob)
                    }
                }
            }

        activeJobs[pkgName] = job
        job.start()

        return stepFlow
            .asStateFlow()
            .transformWhile {
                emit(it)
                !it.first.isCompleted()
            }
    }

    private fun installApk(
        downloadId: Long,
        pkgName: String,
        tempFile: File,
        packageInfo: PackageInfo?,
    ) {
        val installerMode =
            preferences.extensionInstaller().get().let { mode ->
                if (mode == PACKAGE_INSTALLER && context.hasMiuiPackageInstaller) LEGACY else mode
            }
        val isExistingPrivate =
            extensionManager.installedExtensionsFlow.value
                .find { it.pkgName == pkgName }
                ?.isShared == false

        if (installerMode == PRIVATE || (isExistingPrivate && installerMode != SHIZUKU)) {
            installPrivately(pkgName, tempFile, packageInfo)
            return
        }

        val uri = tempFile.getUriCompat(context)
        when (installerMode) {
            SHIZUKU -> {
                val shizuku = shizukuInstaller
                if (shizuku == null) {
                    tempFile.delete()
                    setInstallationResult(pkgName, false)
                    return
                }
                setInstalling(pkgName, uri.hashCode())
                shizuku.addToQueue(downloadId, pkgName, uri)
            }
            LEGACY -> {
                if (!context.isAppInForeground()) {
                    setInstallationResult(pkgName, false)
                    return
                }
                val intent =
                    Intent(context, ExtensionInstallActivity::class.java)
                        .setAction(ExtensionInstallBroadcast.LEGACY_INSTALL_ACTION)
                        .setDataAndType(uri, APK_MIME)
                        .putExtra(EXTRA_DOWNLOAD_ID, downloadId)
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                runCatching { context.startActivity(intent) }
                    .onFailure {
                        Timber.e(it, "Failed to start legacy extension installer for %s", pkgName)
                        setInstallationResult(pkgName, false)
                    }
            }
            else -> {
                val useActivity =
                    !ExtensionLoader.isExtensionInstalledByApp(context, pkgName) ||
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                val intent =
                    if (useActivity) {
                        Intent(context, ExtensionInstallActivity::class.java)
                    } else {
                        Intent(context, ExtensionInstallBroadcast::class.java)
                    }.setDataAndType(uri, APK_MIME)
                        .putExtra(EXTRA_DOWNLOAD_ID, downloadId)
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (useActivity) {
                    if (!context.isAppInForeground()) {
                        setInstallationResult(pkgName, false)
                        return
                    }
                    runCatching { context.startActivity(intent) }
                        .onFailure {
                            Timber.e(it, "Failed to start extension installer activity for %s", pkgName)
                            setInstallationResult(pkgName, false)
                        }
                } else {
                    context.sendBroadcast(intent)
                }
            }
        }
    }

    private fun installPrivately(
        pkgName: String,
        tempFile: File,
        packageInfo: PackageInfo?,
    ) {
        try {
            val installed = ExtensionLoader.installPrivateExtensionFile(context, tempFile, packageInfo)
            setInstallationResult(pkgName, installed)
        } catch (e: Exception) {
            Timber.e(e, "Failed to install extension privately: %s", pkgName)
            setInstallationResult(pkgName, false)
        } finally {
            tempFile.delete()
        }
    }

    fun uninstallApk(pkgName: String) {
        if (context.isPackageInstalled(pkgName)) {
            @Suppress("DEPRECATION")
            val intent =
                Intent(Intent.ACTION_UNINSTALL_PACKAGE, "package:$pkgName".toUri())
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } else {
            ExtensionLoader.uninstallPrivateExtension(context, pkgName)
            ExtensionInstallReceiver.notifyRemoved(context, pkgName)
        }
    }

    fun setInstalling(
        pkgName: String,
        sessionId: Int,
    ) {
        installTracker.setSession(pkgName, sessionId)
        val info = ExtensionIntallInfo(InstallStep.Installing, null)
        installTracker.stateFor(pkgName)?.value = info
        emitToFlow(pkgName, info)
    }

    suspend fun setPending(pkgName: String) {
        _downloadsSharedFlow.emit(pkgName to ExtensionIntallInfo(InstallStep.Pending, null))
    }

    fun cancelDownload(pkgName: String) {
        activeJobs.remove(pkgName)?.cancel()
        val info = ExtensionIntallInfo(InstallStep.Error, null)
        installTracker.stateFor(pkgName)?.value = info
        deleteDownload(pkgName)
        emitToFlow(pkgName, info)
    }

    fun cancelInstallation(sessionId: Int) {
        val pkgName = installTracker.packageNameForSession(sessionId) ?: return
        setInstallationResult(pkgName, false)
        try {
            context.packageManager.packageInstaller.abandonSession(sessionId)
        } catch (_: Exception) {
        }
    }

    fun cleanUpInstallation(pkgName: String) {
        val sessionId = installTracker.removeSession(pkgName) ?: return
        try {
            context.packageManager.packageInstaller.abandonSession(sessionId)
        } catch (_: Exception) {
        }
    }

    fun setInstallationResult(
        pkgName: String,
        result: Boolean,
    ) {
        val step = if (result) InstallStep.Installed else InstallStep.Error
        val info = ExtensionIntallInfo(step, null)
        installTracker.stateFor(pkgName)?.value = info
        deleteDownload(pkgName)
        emitToFlow(pkgName, info)
    }

    private fun updateStep(
        pkgName: String,
        downloadId: Long,
        step: InstallStep,
    ) {
        if (installTracker.downloadIdFor(pkgName) != downloadId) return
        val info = ExtensionIntallInfo(step, null)
        installTracker.stateFor(pkgName)?.value = info
        emitToFlow(pkgName, info)
    }

    private fun deleteDownload(pkgName: String) {
        installTracker.finish(pkgName)
        apkFileFor(pkgName).delete()
        ExtensionInstallerJob.removeActiveInstall(pkgName)
    }

    private fun apkFileFor(pkgName: String): File {
        val dir = File(context.cacheDir, APK_CACHE_DIR).apply { mkdirs() }
        val safeName = pkgName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(dir, "$safeName.apk")
        check(file.parentFile == dir) { "Invalid extension package name: $pkgName" }
        return file
    }

    companion object {
        const val APK_MIME = "application/vnd.android.package-archive"
        const val EXTRA_DOWNLOAD_ID = "ExtensionInstaller.extra.DOWNLOAD_ID"
        private const val APK_CACHE_DIR = "extension_apks"

        const val PACKAGE_INSTALLER = 0
        const val SHIZUKU = 1
        const val PRIVATE = 2
        const val LEGACY = 3
    }
}

internal class ExtensionInstallTracker<S>(
    private val idGenerator: AtomicLong = AtomicLong(1L),
) {
    private val pkgToId = ConcurrentHashMap<String, Long>()
    private val idToPkg = ConcurrentHashMap<Long, String>()
    private val pkgToState = ConcurrentHashMap<String, S>()
    private val pkgToSession = ConcurrentHashMap<String, Int>()

    fun start(
        pkgName: String,
        initialState: S,
    ): Long {
        val downloadId = idGenerator.getAndIncrement()
        val previousId = pkgToId.put(pkgName, downloadId)
        if (previousId != null) {
            idToPkg.remove(previousId, pkgName)
        }
        idToPkg[downloadId] = pkgName
        pkgToState[pkgName] = initialState
        return downloadId
    }

    fun packageNameFor(downloadId: Long): String? = idToPkg[downloadId]

    fun downloadIdFor(pkgName: String): Long? = pkgToId[pkgName]

    fun stateFor(pkgName: String): S? = pkgToState[pkgName]

    fun setSession(
        pkgName: String,
        sessionId: Int,
    ) {
        pkgToSession[pkgName] = sessionId
    }

    fun sessionIdFor(pkgName: String): Int? = pkgToSession[pkgName]

    fun removeSession(pkgName: String): Int? = pkgToSession.remove(pkgName)

    fun packageNameForSession(sessionId: Int): String? =
        pkgToSession.entries.find { it.value == sessionId }?.key

    fun finish(pkgName: String): S? {
        pkgToSession.remove(pkgName)
        val id = pkgToId.remove(pkgName)
        if (id != null) {
            idToPkg.remove(id, pkgName)
        }
        return pkgToState.remove(pkgName)
    }

    fun isActive(pkgName: String): Boolean = pkgToId.containsKey(pkgName)
}
