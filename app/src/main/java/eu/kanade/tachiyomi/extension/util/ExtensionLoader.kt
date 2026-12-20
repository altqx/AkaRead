package eu.kanade.tachiyomi.extension.util

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.content.pm.PackageInfoCompat
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.extension.model.ContentWarning
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.LoadResult
import eu.kanade.tachiyomi.extension.model.isContentWarningAllowed
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import eu.kanade.tachiyomi.util.lang.Hash
import eu.kanade.tachiyomi.util.system.ChildFirstPathClassLoader
import eu.kanade.tachiyomi.util.system.withIOContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import timber.log.Timber
import uy.kohesive.injekt.injectLazy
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
    private val preferences: PreferencesHelper by injectLazy()
    private val trustExtension: TrustExtension by injectLazy()

    private const val EXTENSION_FEATURE = "tachiyomi.extension"
    private const val METADATA_SOURCE_CLASS = "tachiyomi.extension.class"
    private const val METADATA_SOURCE_FACTORY = "tachiyomi.extension.factory"
    private const val METADATA_NSFW = "tachiyomi.extension.nsfw"
    private const val METADATA_CONTENT_WARNING = "tachiyomix.contentWarning"
    const val LIB_VERSION_MIN = 1.3
    const val LIB_VERSION_MAX = 1.6

    @Suppress("DEPRECATION")
    private val PACKAGE_FLAGS =
        PackageManager.GET_CONFIGURATIONS or
            PackageManager.GET_META_DATA or
            PackageManager.GET_SIGNATURES or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else 0)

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

            if (!extensionSignatures.containsAll(getSignatures(currentExtension)!!)) {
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
    ): PackageInfo? = context.packageManager.getPackageArchiveInfo(file.absolutePath, PACKAGE_FLAGS)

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
                    it.setReadOnly()
                    val path = it.absolutePath
                    pkgManager
                        .getPackageArchiveInfo(path, PACKAGE_FLAGS)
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
    fun loadExtensions(context: Context): List<LoadResult> {
        val extPkgs = getExtensionsPackages(context)
        // Load each extension concurrently and wait for completion
        return runBlocking {
            val trustSigs =
                extPkgs.mapNotNull { extInfo ->
                    val pkgInfo = extInfo.packageInfo
                    val signatures = getSignatures(pkgInfo) ?: return@mapNotNull null
                    if (isExtensionInstalledByApp(context, pkgInfo.packageName)) {
                        return@mapNotNull signatures.lastOrNull()
                    }
                    return@mapNotNull null
                }
            trustSignatures.addAll(trustSigs)
            val deferred =
                extPkgs.map {
                    async { loadExtensionCatching(context, it) }
                }
            deferred.awaitAll()
        }
    }

    suspend fun loadExtensionAsync(context: Context): List<LoadResult> {
        val extPkgs = getExtensionsPackages(context)
        return withIOContext {
            val deferred =
                extPkgs.map {
                    async { loadExtensionCatching(context, it) }
                }
            deferred.awaitAll()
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
                privateExtensionFile.setReadOnly()
                context.packageManager
                    .getPackageArchiveInfo(privateExtensionFile.absolutePath, PACKAGE_FLAGS)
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

    private fun loadExtensionCatching(
        context: Context,
        extensionInfo: ExtensionInfo,
    ): LoadResult =
        try {
            loadExtension(context, extensionInfo)
        } catch (e: Throwable) {
            val pkgInfo = extensionInfo.packageInfo
            Timber.e(e, "Extension load error: %s", pkgInfo.packageName)
            val signatures = getSignatures(pkgInfo).orEmpty()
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

    /**
     * Loads an extension
     *
     * @param context The application context.
     * @param extensionInfo The extension to load.
     */
    private fun loadExtension(
        context: Context,
        extensionInfo: ExtensionInfo,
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
        val signatures = getSignatures(pkgInfo).orEmpty()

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

        // Validate lib version
        val libVersion = versionName.substringBeforeLast('.').toDoubleOrNull()
        if (libVersion == null || libVersion < LIB_VERSION_MIN || libVersion > LIB_VERSION_MAX) {
            Timber.w(
                "Lib version is $libVersion, while only versions $LIB_VERSION_MIN to $LIB_VERSION_MAX are allowed",
            )
            return notLoaded(Extension.NotLoaded.Reason.UnsupportedLibVersion, libVersion ?: 0.0)
        }

        val contentWarning = parseContentWarning(metaData)

        if (signatures.isEmpty()) {
            Timber.w("Package $pkgName isn't signed")
            return notLoaded(Extension.NotLoaded.Reason.Unsigned, libVersion)
        } else if (isExtensionInstalledByApp(context, pkgName)) {
            if (!trustSignatures.contains(signatures.last())) {
                trustSignatures.add(signatures.last())
            }
        } else if (!isTrusted(pkgInfo, signatures) && signatures.any { !trustSignatures.contains(it) }) {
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

        preferences.migrateContentRatingPreferences()
        val maxContentRating = preferences.maxContentRating().get()
        val enabledContentWarnings = preferences.getEnabledContentWarnings()
        val applyToInstalled = preferences.applyContentWarningsToInstalled().get()
        if (applyToInstalled &&
            !isContentWarningAllowed(
                contentWarning = contentWarning,
                maxContentRating = maxContentRating,
                enabledContentWarnings = enabledContentWarnings,
            )
        ) {
            Timber.w("Extension $pkgName with $contentWarning not allowed (max=$maxContentRating)")
            return notLoaded(Extension.NotLoaded.Reason.Filtered, libVersion)
        }

        val classLoader =
            try {
                ChildFirstPathClassLoader(appInfo.sourceDir, null, context.classLoader)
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
            )
        return LoadResult.Success(extension)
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
    ): Boolean = isPackageAnExtension(packageManager.getPackageInfo(pkgName, PACKAGE_FLAGS))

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
    fun getSignatures(pkgInfo: PackageInfo): List<String>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo ?: return null
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures
        }?.map { Hash.sha256(it.toByteArray()) }
            ?.toList()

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
