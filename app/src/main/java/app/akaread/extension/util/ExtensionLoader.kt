package app.akaread.extension.util

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.content.pm.PackageInfoCompat
import app.akaread.BuildConfig
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.model.ContentRating
import app.akaread.extension.model.ContentWarning
import app.akaread.extension.model.Extension
import app.akaread.extension.model.ExtensionApiVersion
import app.akaread.extension.model.LoadResult
import app.akaread.extension.model.isContentWarningAllowed
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import eu.kanade.tachiyomi.source.SourceMigrator
import eu.kanade.tachiyomi.source.SourceMigrators
import app.akaread.util.lang.Hash
import app.akaread.util.system.ChildFirstPathClassLoader
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.ConcurrentHashMap

/**
 * Class that handles the loading of the extensions installed in the system.
 */
@SuppressLint("PackageManagerGetSignatures")
internal object ExtensionLoader {
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
    private val trustExtension: TrustExtension by fromAppGraph { it.trustExtension }

    private const val EXTENSION_FEATURE = "tachiyomi.extension"
    private const val METADATA_SOURCE_CLASS = "tachiyomi.extension.class"
    private const val METADATA_SOURCE_FACTORY = "tachiyomi.extension.factory"
    private const val METADATA_NSFW = "tachiyomi.extension.nsfw"
    private const val METADATA_CONTENT_WARNING = "tachiyomix.contentWarning"
    private const val METADATA_MIGRATOR_CLASS = "tachiyomix.migratorClass"

    private val PACKAGE_FLAGS =
        PackageManager.GET_CONFIGURATIONS or
            PackageManager.GET_META_DATA or
            (
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    PackageManager.GET_SIGNING_CERTIFICATES
                } else {
                    @Suppress("DEPRECATION")
                    PackageManager.GET_SIGNATURES
                }
            )

    @Suppress("DEPRECATION")
    private val ARCHIVE_PACKAGE_FLAGS =
        PACKAGE_FLAGS or PackageManager.GET_SIGNATURES

    private const val PRIVATE_EXTENSION_EXTENSION = "ext"
    private val trustSignatures: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun getPrivateExtensionDir(context: Context) = File(context.filesDir, "exts")

    fun installPrivateExtensionFile(
        context: Context,
        file: File,
        packageInfo: PackageInfo? = getArchivePackageInfo(context, file),
    ): Boolean {
        val extension =
            packageInfo?.takeIf { isPackageAnExtension(it) } ?: return false
        val currentExtension = getExtensionPackageInfoFromPkgName(context, extension.packageName)

        if (currentExtension != null) {
            if (PackageInfoCompat.getLongVersionCode(extension) <
                PackageInfoCompat.getLongVersionCode(currentExtension)
            ) {
                Timber.e("Installed extension version is higher. Downgrading is not allowed.")
                return false
            }

            val extensionSignatures = getSignatures(extension)
            if (extensionSignatures.isNullOrEmpty()) {
                Timber.e("Extension to be installed is not signed.")
                return false
            }

            val currentSignatures = getSignatures(currentExtension)
            if (currentSignatures.isNullOrEmpty() || !extensionSignatures.containsAll(currentSignatures)) {
                Timber.e("Installed extension signature is not matched.")
                return false
            }
        }

        val dir = getPrivateExtensionDir(context)
        if (!dir.exists() && !dir.mkdirs()) {
            Timber.e("Failed to create private extension directory.")
            return false
        }
        val target = File(dir, "${extension.packageName}.$PRIVATE_EXTENSION_EXTENSION")
        val staged = File(dir, "${target.name}.part")
        return try {
            if (staged.exists()) {
                staged.delete()
            }
            file.copyTo(staged, overwrite = true)
            staged.setReadOnly()
            if (!staged.renameTo(target)) {
                throw IOException("Unable to replace ${target.name}")
            }
            if (currentExtension != null) {
                ExtensionInstallReceiver.notifyReplaced(context, extension.packageName)
            } else {
                ExtensionInstallReceiver.notifyAdded(context, extension.packageName)
            }
            true
        } catch (e: Exception) {
            Timber.e(e, "Failed to install private extension file.")
            false
        } finally {
            staged.delete()
        }
    }

    fun getArchivePackageInfo(
        context: Context,
        file: File,
    ): PackageInfo? = context.packageManager.getPackageArchiveInfo(file.absolutePath, ARCHIVE_PACKAGE_FLAGS)

    fun uninstallPrivateExtension(
        context: Context,
        pkgName: String,
    ) {
        File(getPrivateExtensionDir(context), "$pkgName.$PRIVATE_EXTENSION_EXTENSION").delete()
    }

    private fun getExtensionsPackages(context: Context): List<ExtensionInfo> {
        val pkgManager = context.packageManager

        val installedPkgs =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pkgManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(PACKAGE_FLAGS.toLong()))
            } else {
                pkgManager.getInstalledPackages(PACKAGE_FLAGS)
            }

        val sharedExtPkgs =
            installedPkgs
                .asSequence()
                .filter { isPackageAnExtension(it) }
                .map { ExtensionInfo(packageInfo = it, isShared = true) }

        val privateExtPkgs =
            getPrivateExtensionDir(context)
                .listFiles()
                ?.asSequence()
                ?.filter { it.isFile && it.extension == PRIVATE_EXTENSION_EXTENSION }
                ?.mapNotNull {
                    if (it.canWrite()) {
                        it.setReadOnly()
                    }
                    val path = it.absolutePath
                    pkgManager
                        .getPackageArchiveInfo(path, ARCHIVE_PACKAGE_FLAGS)
                        ?.apply { applicationInfo?.fixBasePaths(path) }
                }?.filter { isPackageAnExtension(it) }
                ?.map { ExtensionInfo(packageInfo = it, isShared = false) }
                // Parse each private APK once. As a lazy sequence it was re-parsed for every
                // installed extension below, which could block startup long enough to ANR.
                ?.toList()
                ?: emptyList()
        val privateByPkgName = privateExtPkgs.groupBy { it.packageInfo.packageName }

        return (sharedExtPkgs + privateExtPkgs)
            // Remove duplicates. Shared takes priority than private by default
            .distinctBy { it.packageInfo.packageName }
            // Compare version number
            .mapNotNull { sharedPkg ->
                val privatePkg =
                    privateByPkgName[sharedPkg.packageInfo.packageName]?.singleOrNull()
                selectExtensionPackage(sharedPkg, privatePkg)
            }.toList()
    }

    /**
     * Return a list of all the installed extensions initialized concurrently.
     *
     * @param context The application context.
     */
    suspend fun loadExtensions(context: Context): List<LoadResult> =
        withContext(Dispatchers.IO) {
            val filterConfig = loadContentFilterConfig()
            val extPkgs = getExtensionsPackages(context)
            val signaturesByPkg = HashMap<String, List<String>>(extPkgs.size)
            val installedByAppByPkg = HashMap<String, Boolean>(extPkgs.size)
            val trustSigs =
                extPkgs.mapNotNull { extInfo ->
                    val pkgInfo = extInfo.packageInfo
                    val pkgName = pkgInfo.packageName
                    val signatures = getSignatures(pkgInfo).orEmpty()
                    signaturesByPkg[pkgName] = signatures
                    if (signatures.isEmpty()) {
                        return@mapNotNull null
                    }
                    val installedByApp = isExtensionInstalledByApp(context, pkgName)
                    installedByAppByPkg[pkgName] = installedByApp
                    if (installedByApp) signatures.lastOrNull() else null
                }
            trustSignatures.addAll(trustSigs)
            coroutineScope {
                extPkgs
                    .map { extInfo ->
                        val pkgName = extInfo.packageInfo.packageName
                        async {
                            loadExtensionCatching(
                                context = context,
                                extensionInfo = extInfo,
                                precomputedSignatures = signaturesByPkg[pkgName],
                                precomputedInstalledByApp = installedByAppByPkg[pkgName],
                                filterConfig = filterConfig,
                            )
                        }
                    }.awaitAll()
            }
        }

    /**
     * Attempts to load an extension from the given package name. It checks if the extension
     * contains the required feature flag before trying to load it.
     */
    fun loadExtensionFromPkgName(
        context: Context,
        pkgName: String,
    ): LoadResult {
        val extensionPackage = getExtensionInfoFromPkgName(context, pkgName)
        if (extensionPackage == null) {
            Timber.e("Extension package is not found ($pkgName)")
            return LoadResult.Error
        }
        return loadExtensionCatching(context, extensionPackage)
    }

    fun getExtensionPackageInfoFromPkgName(
        context: Context,
        pkgName: String,
    ): PackageInfo? = getExtensionInfoFromPkgName(context, pkgName)?.packageInfo

    fun isExtensionPrivate(
        context: Context,
        pkgName: String,
    ): Boolean = getExtensionInfoFromPkgName(context, pkgName)?.isShared == false

    fun extensionInstallDate(
        context: Context,
        extension: Extension.Installed,
    ): Long =
        try {
            if (!extension.isShared) {
                val file = privateExtensionFile(context, extension.pkgName)
                val attr = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
                attr.creationTime().toMillis()
            } else {
                context.packageManager.getPackageInfo(extension.pkgName, 0).firstInstallTime
            }
        } catch (e: java.lang.Exception) {
            0
        }

    fun extensionUpdateDate(
        context: Context,
        extension: Extension.Installed,
    ): Long =
        try {
            if (!extension.isShared) {
                privateExtensionFile(context, extension.pkgName).lastModified()
            } else {
                context.packageManager.getPackageInfo(extension.pkgName, 0).lastUpdateTime
            }
        } catch (e: java.lang.Exception) {
            0
        }

    private fun privateExtensionFile(
        context: Context,
        pkgName: String,
    ): File = File(getPrivateExtensionDir(context), "$pkgName.$PRIVATE_EXTENSION_EXTENSION")

    private fun getExtensionInfoFromPkgName(
        context: Context,
        pkgName: String,
    ): ExtensionInfo? {
        val privateExtensionFile = File(getPrivateExtensionDir(context), "$pkgName.$PRIVATE_EXTENSION_EXTENSION")
        val privatePkg =
            if (privateExtensionFile.isFile) {
                if (privateExtensionFile.canWrite()) {
                    privateExtensionFile.setReadOnly()
                }
                context.packageManager
                    .getPackageArchiveInfo(privateExtensionFile.absolutePath, ARCHIVE_PACKAGE_FLAGS)
                    ?.takeIf { isPackageAnExtension(it) }
                    ?.let {
                        it.applicationInfo?.fixBasePaths(privateExtensionFile.absolutePath)
                        ExtensionInfo(
                            packageInfo = it,
                            isShared = false,
                        )
                    }
            } else {
                null
            }

        val sharedPkg =
            try {
                context.packageManager
                    .getPackageInfo(pkgName, PACKAGE_FLAGS)
                    .takeIf { isPackageAnExtension(it) }
                    ?.let {
                        ExtensionInfo(
                            packageInfo = it,
                            isShared = true,
                        )
                    }
            } catch (error: PackageManager.NameNotFoundException) {
                null
            }

        return selectExtensionPackage(sharedPkg, privatePkg)
    }

    fun isExtensionInstalledByApp(
        context: Context,
        pkgName: String,
    ): Boolean =
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(pkgName).installingPackageName
            } else {
                context.packageManager.getInstallerPackageName(pkgName)
            } == BuildConfig.APPLICATION_ID
        } catch (e: java.lang.Exception) {
            false
        }

    private fun loadContentFilterConfig(): ContentFilterConfig {
        preferences.migrateContentRatingPreferences()
        return ContentFilterConfig(
            maxContentRating = preferences.maxContentRating().get(),
            enabledContentWarnings = preferences.getEnabledContentWarnings(),
            applyToInstalled = preferences.applyContentWarningsToInstalled().get(),
        )
    }

    private fun loadExtensionCatching(
        context: Context,
        extensionInfo: ExtensionInfo,
        precomputedSignatures: List<String>? = null,
        precomputedInstalledByApp: Boolean? = null,
        filterConfig: ContentFilterConfig? = null,
    ): LoadResult {
        val signatures = precomputedSignatures ?: getSignatures(extensionInfo.packageInfo).orEmpty()
        return try {
            loadExtension(
                context = context,
                extensionInfo = extensionInfo,
                signatures = signatures,
                precomputedInstalledByApp = precomputedInstalledByApp,
                filterConfig = filterConfig,
            )
        } catch (e: Throwable) {
            val pkgInfo = extensionInfo.packageInfo
            Timber.e(e, "Extension load error: %s", pkgInfo.packageName)
            LoadResult.NotLoaded(
                Extension.NotLoaded(
                    name = pkgInfo.packageName,
                    pkgName = pkgInfo.packageName,
                    versionName = pkgInfo.versionName.orEmpty(),
                    versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo),
                    isShared = extensionInfo.isShared,
                    signatures = signatures,
                    reason = Extension.NotLoaded.Reason.Failed(e.rootMessage, e.stackTraceToString()),
                ),
            )
        }
    }

    /**
     * Loads an extension
     *
     * @param context The application context.
     * @param extensionInfo The extension to load.
     */
    private fun loadExtension(
        context: Context,
        extensionInfo: ExtensionInfo,
        signatures: List<String>,
        precomputedInstalledByApp: Boolean? = null,
        filterConfig: ContentFilterConfig? = null,
    ): LoadResult {
        val pkgManager = context.packageManager
        val pkgInfo = extensionInfo.packageInfo
        val appInfo = pkgInfo.applicationInfo
        val metaData = appInfo?.metaData
        val pkgName = pkgInfo.packageName

        val extName =
            if (appInfo != null) {
                pkgManager.getApplicationLabel(appInfo).toString().substringAfter("Tachiyomi: ")
            } else {
                pkgName
            }
        val versionName = pkgInfo.versionName
        val versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)

        fun notLoaded(
            reason: Extension.NotLoaded.Reason,
            libVersion: Double = 0.0,
            contentWarning: ContentWarning = ContentWarning.SAFE,
        ): LoadResult.NotLoaded =
            LoadResult.NotLoaded(
                Extension.NotLoaded(
                    name = extName,
                    pkgName = pkgName,
                    versionName = versionName.orEmpty(),
                    versionCode = versionCode,
                    libVersion = libVersion,
                    isShared = extensionInfo.isShared,
                    signatures = signatures,
                    reason = reason,
                    contentWarning = contentWarning,
                ),
            )

        if (appInfo == null || metaData == null) {
            Timber.w("Missing application info for extension $extName")
            return notLoaded(Extension.NotLoaded.Reason.Malformed)
        }

        if (versionName.isNullOrEmpty()) {
            Timber.w("Missing versionName for extension $extName")
            return notLoaded(Extension.NotLoaded.Reason.Malformed)
        }

        val libVersion = versionName.substringBeforeLast('.').toDoubleOrNull()
        if (libVersion == null || !ExtensionApiVersion.isSupported(libVersion)) {
            Timber.w(
                "Lib version is $libVersion, while only versions ${ExtensionApiVersion.LIB_VERSION_MIN} to ${ExtensionApiVersion.LIB_VERSION_MAX} are allowed",
            )
            return notLoaded(Extension.NotLoaded.Reason.UnsupportedLibVersion, libVersion ?: 0.0)
        }

        val contentWarning = parseContentWarning(metaData)

        if (signatures.isEmpty()) {
            Timber.w("Package $pkgName isn't signed")
            return notLoaded(Extension.NotLoaded.Reason.Unsigned, libVersion)
        } else if (precomputedInstalledByApp ?: isExtensionInstalledByApp(context, pkgName)) {
            if (!trustSignatures.contains(signatures.last())) {
                trustSignatures.add(signatures.last())
            }
        } else if (!isTrusted(pkgInfo, signatures) && signatures.last() !in trustSignatures) {
            val extension =
                Extension.Untrusted(
                    extName,
                    pkgName,
                    versionName,
                    versionCode,
                    libVersion,
                    signatures.last(),
                    contentWarning = contentWarning,
                )
            Timber.w("Extension $pkgName isn't trusted")
            return LoadResult.Untrusted(extension)
        }

        val resolvedFilter = filterConfig ?: loadContentFilterConfig()
        if (resolvedFilter.applyToInstalled &&
            !isContentWarningAllowed(
                contentWarning = contentWarning,
                maxContentRating = resolvedFilter.maxContentRating,
                enabledContentWarnings = resolvedFilter.enabledContentWarnings,
            )
        ) {
            Timber.w("Extension $pkgName with $contentWarning not allowed (max=${resolvedFilter.maxContentRating})")
            return notLoaded(Extension.NotLoaded.Reason.Filtered, libVersion)
        }

        val classLoader =
            try {
                ChildFirstPathClassLoader(appInfo.sourceDir, appInfo.nativeLibraryDir, context.classLoader)
            } catch (e: Throwable) {
                Timber.e(e, "Extension load error: $extName.")
                return notLoaded(
                    Extension.NotLoaded.Reason.Failed(e.rootMessage, e.stackTraceToString()),
                    libVersion,
                )
            }

        val sourceClasses = metaData.getString(METADATA_SOURCE_CLASS)
        if (sourceClasses.isNullOrBlank()) {
            Timber.w("Missing source class for extension $extName")
            return notLoaded(Extension.NotLoaded.Reason.Malformed, libVersion)
        }

        val sources =
            sourceClasses
                .split(";")
                .map {
                    val sourceClass = it.trim()
                    if (sourceClass.startsWith(".")) {
                        pkgInfo.packageName + sourceClass
                    } else {
                        sourceClass
                    }
                }.flatMap {
                    try {
                        when (val obj = Class.forName(it, false, classLoader).getDeclaredConstructor().newInstance()) {
                            is Source -> listOf(obj)
                            is SourceFactory -> obj.createSources()
                            else -> throw Exception("Unknown source class type! ${obj.javaClass}")
                        }
                    } catch (e: Throwable) {
                        Timber.e(e, "Extension load error: $extName.")
                        return notLoaded(
                            Extension.NotLoaded.Reason.Failed(e.rootMessage, e.stackTraceToString()),
                            libVersion,
                        )
                    }
                }

        val langs =
            sources
                .filterIsInstance<CatalogueSource>()
                .map { it.lang }
                .toSet()
        val lang =
            when (langs.size) {
                0 -> ""
                1 -> langs.first()
                else -> "all"
            }

        val migratorClassName =
            metaData
                .getString(METADATA_MIGRATOR_CLASS)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { if (it.startsWith(".")) pkgInfo.packageName + it else it }

        val extension =
            Extension.Installed(
                name = extName,
                pkgName = pkgName,
                versionName = versionName,
                versionCode = versionCode,
                libVersion = libVersion,
                lang = lang,
                contentWarning = contentWarning,
                sources = sources,
                pkgFactory = metaData.getString(METADATA_SOURCE_FACTORY),
                icon = appInfo.loadIcon(pkgManager),
                isShared = extensionInfo.isShared,
                migratorClassName = migratorClassName,
            )
        return LoadResult.Success(extension)
    }

    fun loadMigrators(
        context: Context,
        extension: Extension.Installed,
    ): List<SourceMigrator> {
        val migratorClass = extension.migratorClassName?.takeIf { it.isNotBlank() } ?: return emptyList()
        val extensionInfo = getExtensionInfoFromPkgName(context, extension.pkgName) ?: return emptyList()
        val appInfo = extensionInfo.packageInfo.applicationInfo ?: return emptyList()
        return runCatching {
            val classLoader =
                ChildFirstPathClassLoader(appInfo.sourceDir, appInfo.nativeLibraryDir, context.classLoader)
            val factory =
                Class
                    .forName(migratorClass, false, classLoader)
                    .getDeclaredConstructor()
                    .newInstance()
            if (factory is SourceMigrators) {
                factory()
            } else {
                Timber.w("Unexpected migrator class %s in %s", factory.javaClass.name, extension.pkgName)
                emptyList()
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to load source migrators for %s", extension.pkgName)
        }.getOrDefault(emptyList())
    }

    /**
     * Choose which extension package to use based on version code
     *
     * @param shared extension installed to system
     * @param private extension installed to data directory
     */
    private fun selectExtensionPackage(
        shared: ExtensionInfo?,
        private: ExtensionInfo?,
    ): ExtensionInfo? {
        when {
            private == null && shared != null -> return shared
            shared == null && private != null -> return private
            shared == null && private == null -> return null
        }

        return if (PackageInfoCompat.getLongVersionCode(shared!!.packageInfo) >=
            PackageInfoCompat.getLongVersionCode(private!!.packageInfo)
        ) {
            shared
        } else {
            private
        }
    }

    fun isPackageNameAnExtension(
        packageManager: PackageManager,
        pkgName: String,
    ): Boolean =
        try {
            isPackageAnExtension(packageManager.getPackageInfo(pkgName, PACKAGE_FLAGS))
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    /**
     * Returns true if the given package is an extension.
     *
     * @param pkgInfo The package info of the application.
     */
    private fun isPackageAnExtension(pkgInfo: PackageInfo): Boolean = pkgInfo.reqFeatures.orEmpty().any { it.name == EXTENSION_FEATURE }

    /**
     * Returns the signatures of the package or null if it's not signed.
     *
     * @param pkgInfo The package info of the application.
     * @return List SHA256 digest of the signatures
     */
    fun getSignatures(pkgInfo: PackageInfo): List<String>? {
        val rawSignatures =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = pkgInfo.signingInfo
                when {
                    signingInfo == null -> {
                        @Suppress("DEPRECATION")
                        pkgInfo.signatures
                    }
                    signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners
                    else -> signingInfo.signingCertificateHistory
                }
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.signatures
            }
        return rawSignatures
            ?.map { Hash.sha256(it.toByteArray()) }
            ?.toList()
    }

    private fun parseContentWarning(metaData: Bundle?): ContentWarning =
        ContentWarning.fromMetadata(
            contentWarningCode =
                metaData
                    ?.takeIf { it.containsKey(METADATA_CONTENT_WARNING) }
                    ?.getInt(METADATA_CONTENT_WARNING),
            legacyNsfwFlag = metaData?.getInt(METADATA_NSFW),
        )

    private fun isTrusted(
        pkgInfo: PackageInfo,
        signatures: List<String>,
    ): Boolean = trustExtension.isTrusted(pkgInfo, signatures)

    /**
     * On Android 13+ the ApplicationInfo generated by getPackageArchiveInfo doesn't
     * have sourceDir which breaks assets loading (used for getting icon here).
     */
    private fun ApplicationInfo.fixBasePaths(apkPath: String) {
        if (sourceDir == null) {
            sourceDir = apkPath
        }
        if (publicSourceDir == null) {
            publicSourceDir = apkPath
        }
    }

    private data class ContentFilterConfig(
        val maxContentRating: ContentRating,
        val enabledContentWarnings: Set<ContentWarning>,
        val applyToInstalled: Boolean,
    )

    private data class ExtensionInfo(
        val packageInfo: PackageInfo,
        val isShared: Boolean,
    )
}

private val Throwable.rootMessage: String
    get() {
        val root = generateSequence(this) { it.cause }.last()
        return listOfNotNull(root::class.simpleName, root.message).joinToString(": ")
    }
