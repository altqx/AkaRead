package app.akaread.extension.api

import android.content.Context
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.ExtensionManager
import app.akaread.extension.model.Extension
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import app.akaread.util.system.withIOContext
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import timber.log.Timber
import kotlin.coroutines.cancellation.CancellationException

class ExtensionApi {
    private val json: Json by fromAppGraph { it.json }
    private val protoBuf: ProtoBuf by fromAppGraph { it.protoBuf }
    private val networkService: NetworkHelper by fromAppGraph { it.networkHelper }
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }

    private val reader by lazy {
        ExtensionIndexReader(json, protoBuf) { url ->
            networkService.client
                .newCall(GET(url))
                .awaitSuccess()
                .use { it.body.bytes() }
        }
    }

    suspend fun findExtensions(): List<Extension.Available> {
        return withIOContext {
            val repos = preferences.extensionRepos().get()
            if (repos.isEmpty()) {
                return@withIOContext emptyList()
            }
            val extensions = repos.flatMap { getExtensions(it) }

            if (extensions.isEmpty()) {
                throw Exception("No extensions found in configured repositories")
            }

            extensions.newestByPackage()
        }
    }

    suspend fun validateRepo(indexUrl: String): String = withIOContext { resolveExtensions(indexUrl).url }

    private suspend fun resolveExtensions(indexUrl: String): ExtensionIndex {
        val index = reader.resolve(indexUrl)
        index.metadata?.let { metadata ->
            val pref = preferences.extensionRepoMetadata()
            pref.set(pref.get() + (index.url to metadata))
        }
        return index
    }

    private suspend fun getExtensions(indexUrl: String): List<Extension.Available> =
        try {
            val index = resolveExtensions(indexUrl)
            if (index.url != indexUrl) {
                val pref = preferences.extensionRepos()
                val repos = pref.get()
                if (indexUrl in repos) pref.set(repos - indexUrl + index.url)
            }
            index.extensions
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Failed to get extensions from $indexUrl")
            emptyList()
        }

    suspend fun checkForUpdates(
        context: Context,
        prefetchedExtensions: List<Extension.Available>? = null,
    ): List<Extension.Available> =
        withIOContext {
            val extensions = prefetchedExtensions?.newestByPackage() ?: findExtensions()
            val extensionManager: ExtensionManager = AppGraph.get().extensionManager
            resolveExtensionUpdates(
                availableExtensions = extensions,
                awaitInstalledLoaded = extensionManager::awaitLoaded,
                installedExtensionsProvider = { extensionManager.installedExtensionsFlow.value },
            )
        }

    fun getApkUrl(extension: ExtensionManager.ExtensionInfo): String =
        if (extension.apkName.startsWith("http://", ignoreCase = true) ||
            extension.apkName.startsWith("https://", ignoreCase = true)
        ) {
            extension.apkName
        } else {
            "${extension.repoUrl.trimEnd('/')}/apk/${extension.apkName}"
        }
}

internal suspend fun resolveExtensionUpdates(
    availableExtensions: List<Extension.Available>,
    awaitInstalledLoaded: suspend () -> Unit,
    installedExtensionsProvider: () -> List<Extension.Installed>,
): List<Extension.Available> {
    if (availableExtensions.isEmpty()) return emptyList()
    awaitInstalledLoaded()
    val installedExtensions = installedExtensionsProvider()
    if (installedExtensions.isEmpty()) return emptyList()
    val byPkg = availableExtensions.associateBy { it.pkgName }
    return installedExtensions.mapNotNull { installed ->
        byPkg[installed.pkgName]?.takeIf { it.isUpdateFor(installed) }
    }
}

// Both background checks and the install screen must choose the same APK across repositories.
internal fun List<Extension.Available>.newestByPackage(): List<Extension.Available> {
    val order = compareBy(Extension.Available::versionCode, Extension.Available::libVersion)
    return groupBy { it.pkgName }.values.map { it.maxWith(order) }
}
