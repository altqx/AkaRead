package app.akaread.extension.api

import app.akaread.extension.model.ContentWarning
import app.akaread.extension.model.Extension
import app.akaread.extension.model.ExtensionApiVersion
import app.akaread.extension.model.RepoMetadata
import eu.kanade.tachiyomi.network.HttpException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.ZipException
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
        val tried = mutableSetOf<String>()
        for (candidate in candidates) {
            try {
                return readIndex(candidate, previous = tried)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tried += candidate
                if (candidate == candidates.last() || !shouldProbeNextCandidate(e)) throw e
            }
        }
        error("No repository index found")
    }

    private fun shouldProbeNextCandidate(error: Throwable): Boolean {
        if (error is HttpException) {
            return error.code == 403 || error.code == 404
        }
        return !error.hasTransportFailure()
    }

    private fun Throwable.hasTransportFailure(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is IOException && current !is ZipException) return true
            current = current.cause
        }
        return false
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
                val element = json.parseToJsonElement(text) as? JsonObject
                if (element != null && "index_v2" in element) {
                    val info = json.decodeFromJsonElement<RepoJsonObject>(element)
                    val pointer = requireNotNull(info.indexV2) { "Missing index_v2 pointer" }
                    return readIndex(pointer, previous + url, info.meta?.toMetadata() ?: metadata)
                }
                val store =
                    if (element != null) {
                        json.decodeFromJsonElement<ExtensionStoreProtoObject>(element)
                    } else {
                        json.decodeFromString<ExtensionStoreProtoObject>(text)
                    }
                return readStore(url, store, previous, metadata)
            }
        }

        val store = protoBuf.decodeFromByteArray<ExtensionStoreProtoObject>(bytes)
        return readStore(url, store, previous, metadata)
    }

    private suspend fun readStore(
        url: String,
        store: ExtensionStoreProtoObject,
        previous: Set<String>,
        metadata: RepoMetadata?,
    ): ExtensionIndex {
        val inlineList = store.extensionList
        val listUrl =
            store.extensionListUrl
                ?.takeIf { it.isNotBlank() }
                ?.let { raw -> url.toHttpUrlOrNull()?.resolve(raw)?.toString() ?: raw }
        val entries =
            when {
                inlineList != null -> inlineList
                listUrl != null -> readExtensionList(listUrl, previous + url)
                else -> throw IllegalArgumentException("Missing extension list")
            }
        return ExtensionIndex(url, entries.extensions.toAvailableExtensions(url), store.toMetadata(metadata))
    }

    private suspend fun readExtensionList(
        url: String,
        previous: Set<String>,
    ): ExtensionListProtoObject {
        require(url !in previous && previous.size < 5) { "Invalid repository redirect chain" }
        val bytes = fetch(url).gunzipIfNeeded()
        val first = bytes.firstOrNull { !it.toInt().toChar().isWhitespace() }?.toInt()
        if (first == '{'.code) {
            val text = runCatching { bytes.decodeToString(throwOnInvalidSequence = true).trim() }.getOrNull()
            if (text != null && text.endsWith('}')) {
                return json.decodeFromString<ExtensionListProtoObject>(text)
            }
        }
        return protoBuf.decodeFromByteArray<ExtensionListProtoObject>(bytes)
    }

    private fun ExtensionStoreProtoObject.toMetadata(fallback: RepoMetadata?): RepoMetadata? =
        RepoMetadata(
            name = name.ifBlank { fallback?.name.orEmpty() },
            website =
                contact
                    ?.website
                    .orEmpty()
                    .ifBlank { fallback?.website.orEmpty() },
            discordUrl = contact?.discord?.takeIf { it.isNotBlank() } ?: fallback?.discordUrl,
            iconUrl = iconUrl?.takeIf { it.isNotBlank() } ?: fallback?.iconUrl,
            badgeLabel = badgeLabel.ifBlank { fallback?.badgeLabel.orEmpty() },
            signingKey = signingKey.ifBlank { fallback?.signingKey.orEmpty() },
        ).takeIf { it.name.isNotBlank() || it.website.isNotBlank() || it.signingKey.isNotBlank() }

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
            .mapNotNull {
                val libVersion = ExtensionApiVersion.parseSupported(it.version) ?: return@mapNotNull null
                Extension.Available(
                    name = it.name.substringAfter("Tachiyomi: "),
                    pkgName = it.pkg,
                    versionName = it.version,
                    versionCode = it.code,
                    libVersion = libVersion,
                    lang = it.lang,
                    contentWarning = ContentWarning.fromLegacyNsfwFlag(it.nsfw),
                    sources = it.sources ?: emptyList(),
                    apkName = it.apk,
                    iconUrl = "$repoUrl/icon/${it.pkg}.png",
                    repoUrl = repoUrl,
                )
            }

    private fun List<ExtensionProtoObject>.toAvailableExtensions(repoUrl: String): List<Extension.Available> {
        val baseUrl = repoUrl.toHttpUrlOrNull()
        return this.mapNotNull {
            val libVersion = it.extensionLib.toDoubleOrNull()?.takeIf(ExtensionApiVersion::isSupported) ?: return@mapNotNull null
            val normalizedSources =
                it.sources.map { source ->
                    Extension.AvailableSource(
                        name = source.name,
                        id = source.id,
                        lang = normalizeV2LanguageTag(source.language),
                        baseUrl = source.homeUrl,
                    )
                }
            val langs = normalizedSources.mapTo(LinkedHashSet()) { source -> source.lang }
            val extLang =
                when (langs.size) {
                    0 -> "other"
                    1 -> langs.first()
                    else -> "all"
                }
            Extension.Available(
                name = it.name.substringAfter("Tachiyomi: "),
                pkgName = it.packageName,
                versionName = it.versionName,
                versionCode = it.versionCode,
                libVersion = libVersion,
                lang = extLang,
                contentWarning = it.contentWarning.toDomain(),
                sources = normalizedSources,
                apkName = resolveResourceUrl(baseUrl, it.resources.apkUrl),
                iconUrl = resolveResourceUrl(baseUrl, it.resources.iconUrl),
                repoUrl = repoUrl,
            )
        }
    }

    private fun resolveResourceUrl(
        baseUrl: HttpUrl?,
        resourceUrl: String,
    ): String =
        if (resourceUrl.isBlank()) {
            resourceUrl
        } else {
            baseUrl?.resolve(resourceUrl)?.toString() ?: resourceUrl
        }
}

internal fun normalizeV2LanguageTag(language: String): String {
    val trimmed = language.trim()
    return when (trimmed.lowercase(Locale.ROOT)) {
        "mul" -> "all"
        "", "und" -> "other"
        else -> trimmed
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
    @ProtoNumber(2) val badgeLabel: String = "",
    @ProtoNumber(3) val signingKey: String = "",
    @ProtoNumber(4) val contact: ContactProtoObject? = null,
    @ProtoNumber(5) val iconUrl: String? = null,
    @ProtoNumber(101) val extensionList: ExtensionListProtoObject? = null,
    @ProtoNumber(102) val extensionListUrl: String? = null,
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
        @JsonNames("CONTENT_WARNING_UNSPECIFIED")
        UNSPECIFIED,

        @ProtoNumber(1)
        @JsonNames("CONTENT_WARNING_SAFE")
        SAFE,

        @ProtoNumber(2)
        @JsonNames("CONTENT_WARNING_MIXED")
        MIXED,

        @ProtoNumber(3)
        @JsonNames("CONTENT_WARNING_NSFW")
        NSFW,
        ;

        fun toDomain(): app.akaread.extension.model.ContentWarning =
            when (this) {
                UNSPECIFIED, SAFE -> app.akaread.extension.model.ContentWarning.SAFE
                MIXED -> app.akaread.extension.model.ContentWarning.MIXED
                NSFW -> app.akaread.extension.model.ContentWarning.NSFW
            }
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
