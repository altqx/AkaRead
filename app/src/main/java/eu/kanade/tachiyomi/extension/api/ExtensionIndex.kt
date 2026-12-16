package eu.kanade.tachiyomi.extension.api

import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.RepoMetadata
import eu.kanade.tachiyomi.extension.util.ExtensionLoader
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import kotlin.coroutines.cancellation.CancellationException

internal data class ExtensionIndex(
    val url: String,
    val extensions: List<Extension.Available>,
    val metadata: RepoMetadata? = null,
)

internal class ExtensionIndexReader(
    private val json: Json,
    private val protoBuf: ProtoBuf,
    private val fetch: suspend (String) -> ByteArray,
) {
    suspend fun resolve(url: String): ExtensionIndex {
        val parsed = url.toHttpUrl()
        val candidates = mutableListOf(url)
        // S97 saved just the directory. Some older repositories only publish the JSON array.
        if (parsed.query == null && '.' !in parsed.pathSegments.last()) {
            val base = url.trimEnd('/')
            candidates += "$base/repo.json"
            candidates += "$base/index.min.json"
        }
        for (candidate in candidates) {
            try {
                return readIndex(candidate)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (candidate == candidates.last()) throw e
            }
        }
        error("No repository index found")
    }

    private suspend fun readIndex(
        url: String,
        previous: Set<String> = emptySet(),
        metadata: RepoMetadata? = null,
    ): ExtensionIndex {
        require(url !in previous && previous.size < 5) { "Invalid repository redirect chain" }
        val bytes = fetch(url).gunzipIfNeeded()
        val first = bytes.firstOrNull { !it.toInt().toChar().isWhitespace() }?.toInt()
        if (first == '['.code || first == '{'.code) {
            // A protobuf name field starts with 0x0a and its length can look like '[' or '{'.
            val text = runCatching { bytes.decodeToString(throwOnInvalidSequence = true).trim() }.getOrNull()
            if (text != null && first == '['.code && text.endsWith(']')) {
                val base =
                    url
                        .toHttpUrl()
                        .resolve(".")
                        .toString()
                        .trimEnd('/')
                val entries = json.decodeFromString<List<ExtensionJsonObject>>(text)
                val infoUrl = "$base/repo.json"
                val info = if (infoUrl in previous) null else optional { readRepoInfo(infoUrl) }
                val details = info?.meta?.toMetadata() ?: metadata
                info?.indexV2?.let { pointer ->
                    optional { readIndex(pointer, previous + url + infoUrl, details) }?.let { return it }
                }
                return ExtensionIndex(url, entries.toExtensions(base), details)
            }
            if (text != null && first == '{'.code && text.endsWith('}')) {
                val info = json.decodeFromString<RepoJsonObject>(text)
                val pointer = requireNotNull(info.indexV2) { "Missing index_v2 pointer" }
                return readIndex(pointer, previous + url, info.meta?.toMetadata() ?: metadata)
            }
        }

        val store = protoBuf.decodeFromByteArray<ExtensionStoreProtoObject>(bytes)
        val entries = requireNotNull(store.extensionList) { "Missing extension list" }
        val details =
            RepoMetadata(
                name = store.name.ifBlank { metadata?.name.orEmpty() },
                website =
                    store.contact
                        ?.website
                        .orEmpty()
                        .ifBlank { metadata?.website.orEmpty() },
                discordUrl = store.contact?.discord?.takeIf { it.isNotBlank() },
            ).takeIf { it.name.isNotBlank() && it.website.isNotBlank() }
        return ExtensionIndex(url, entries.extensions.toAvailableExtensions(url), details)
    }

    private suspend fun readRepoInfo(url: String): RepoJsonObject = json.decodeFromString(fetch(url).gunzipIfNeeded().decodeToString())

    // A legacy index remains usable even if its optional metadata or newer store is offline.
    private suspend fun <T> optional(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    private fun RepoJsonMeta.toMetadata() = RepoMetadata(name, website)

    private fun ByteArray.gunzipIfNeeded(): ByteArray {
        if (size < 2 || this[0] != 0x1F.toByte() || this[1] != 0x8B.toByte()) return this
        return GZIPInputStream(ByteArrayInputStream(this)).use { it.readBytes() }
    }

    private fun List<ExtensionJsonObject>.toExtensions(repoUrl: String): List<Extension.Available> =
        this
            .filter {
                val libVersion = it.version.substringBeforeLast('.').toDoubleOrNull() ?: return@filter false
                libVersion >= ExtensionLoader.LIB_VERSION_MIN && libVersion <= ExtensionLoader.LIB_VERSION_MAX
            }.map {
                Extension.Available(
                    name = it.name.substringAfter("Tachiyomi: "),
                    pkgName = it.pkg,
                    versionName = it.version,
                    versionCode = it.code,
                    libVersion = it.version.substringBeforeLast('.').toDouble(),
                    lang = it.lang,
                    isNsfw = it.nsfw == 1,
                    sources = it.sources ?: emptyList(),
                    apkName = it.apk,
                    iconUrl = "$repoUrl/icon/${it.pkg}.png",
                    repoUrl = repoUrl,
                )
            }

    private fun List<ExtensionProtoObject>.toAvailableExtensions(repoUrl: String): List<Extension.Available> =
        this
            .filter {
                val libVersion = it.extensionLib.toDoubleOrNull() ?: return@filter false
                libVersion >= ExtensionLoader.LIB_VERSION_MIN && libVersion <= ExtensionLoader.LIB_VERSION_MAX
            }.map {
                val langs = it.sources.map { source -> source.language }.toSet()
                Extension.Available(
                    name = it.name.substringAfter("Tachiyomi: "),
                    pkgName = it.packageName,
                    versionName = it.versionName,
                    versionCode = it.versionCode,
                    libVersion = it.extensionLib.toDouble(),
                    lang = if (langs.size == 1) langs.first() else "all",
                    isNsfw = it.contentWarning >= ExtensionProtoObject.ContentWarning.MIXED,
                    sources =
                        it.sources.map { source ->
                            Extension.AvailableSource(
                                name = source.name,
                                id = source.id,
                                lang = source.language,
                                baseUrl = source.homeUrl,
                            )
                        },
                    apkName = it.resources.apkUrl,
                    iconUrl = it.resources.iconUrl,
                    repoUrl = repoUrl,
                )
            }
}

@Serializable
private data class RepoJsonObject(
    @SerialName("index_v2") val indexV2: String? = null,
    val meta: RepoJsonMeta? = null,
)

@Serializable
private data class RepoJsonMeta(
    val name: String,
    val website: String,
)

@Serializable
private data class ExtensionJsonObject(
    val name: String,
    val pkg: String,
    val apk: String,
    val lang: String,
    val code: Long,
    val version: String,
    val nsfw: Int,
    val sources: List<Extension.AvailableSource>?,
)

@Serializable
private data class ExtensionStoreProtoObject(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(4) val contact: ContactProtoObject? = null,
    @ProtoNumber(101) val extensionList: ExtensionListProtoObject? = null,
)

@Serializable
private data class ContactProtoObject(
    @ProtoNumber(1) val website: String = "",
    @ProtoNumber(2) val discord: String? = null,
)

@Serializable
private data class ExtensionListProtoObject(
    @ProtoNumber(1) val extensions: List<ExtensionProtoObject> = emptyList(),
)

@Serializable
private data class ExtensionProtoObject(
    @ProtoNumber(1) val name: String,
    @ProtoNumber(2) val packageName: String,
    @ProtoNumber(3) val resources: ResourcesProtoObject,
    @ProtoNumber(4) val extensionLib: String,
    @ProtoNumber(5) val versionCode: Long,
    @ProtoNumber(6) val versionName: String,
    @ProtoNumber(7) val contentWarning: ContentWarning = ContentWarning.UNSPECIFIED,
    @ProtoNumber(8) val sources: List<SourceProtoObject> = emptyList(),
) {
    @Serializable
    enum class ContentWarning {
        @ProtoNumber(0)
        UNSPECIFIED,

        @ProtoNumber(1)
        SAFE,

        @ProtoNumber(2)
        MIXED,

        @ProtoNumber(3)
        NSFW,
    }
}

@Serializable
private data class ResourcesProtoObject(
    @ProtoNumber(1) val apkUrl: String,
    @ProtoNumber(2) val iconUrl: String,
)

@Serializable
private data class SourceProtoObject(
    @ProtoNumber(1) val id: Long,
    @ProtoNumber(2) val name: String,
    @ProtoNumber(3) val language: String,
    @ProtoNumber(4) val homeUrl: String = "",
)
