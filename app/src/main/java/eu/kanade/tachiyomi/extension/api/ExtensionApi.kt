package eu.kanade.tachiyomi.extension.api

import android.content.Context
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.LoadResult
import eu.kanade.tachiyomi.extension.util.ExtensionLoader
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.util.system.withIOContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import timber.log.Timber
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy
import kotlin.coroutines.cancellation.CancellationException

internal class ExtensionApi {
    private val json: Json by injectLazy()
    private val protoBuf: ProtoBuf by injectLazy()
    private val networkService: NetworkHelper by injectLazy()
    private val preferences: PreferencesHelper by injectLazy()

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
                throw Exception()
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
            val extensions = (prefetchedExtensions?.newestByPackage() ?: findExtensions()).associateBy { it.pkgName }

            val extensionManager: ExtensionManager = Injekt.get()
            val installedExtensions =
                extensionManager.installedExtensionsFlow.value.ifEmpty {
                    ExtensionLoader
                        .loadExtensionAsync(context)
                        .filterIsInstance<LoadResult.Success>()
                        .map { it.extension }
                }

            installedExtensions.mapNotNull { installed ->
                extensions[installed.pkgName]?.takeIf { it.isUpdateFor(installed) }
            }
        }

    fun getApkUrl(extension: ExtensionManager.ExtensionInfo): String =
        if (extension.apkName.startsWith("http")) {
            extension.apkName
        } else {
            "${extension.repoUrl}/apk/${extension.apkName}"
        }
}

// Both background checks and the install screen must choose the same APK across repositories.
internal fun List<Extension.Available>.newestByPackage(): List<Extension.Available> {
    val order = compareBy(Extension.Available::versionCode, Extension.Available::libVersion)
    return groupBy { it.pkgName }.values.map { it.maxWith(order) }
}
