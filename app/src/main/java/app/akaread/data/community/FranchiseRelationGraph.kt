package app.akaread.data.community

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.track.TrackManager
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@Serializable
enum class RelationType(
    val displayOrder: Int,
) {
    PREQUEL(0),
    PARENT(1),
    SEQUEL(2),
    SPIN_OFF(3),
    SIDE_STORY(4),
    ALTERNATIVE(5),
    ADAPTATION(6),
    OTHER(7),
}

@Serializable
enum class RelatedMediaKind {
    MANGA,
    ANIME,
    NOVEL,
    OTHER,
}

@Serializable
data class FranchiseRelation(
    val relationType: RelationType,
    val title: String,
    val altTitles: List<String> = emptyList(),
    val mediaKind: RelatedMediaKind = RelatedMediaKind.MANGA,
    val trackerServiceId: Int,
    val remoteId: Long,
    val coverUrl: String? = null,
    val externalUrl: String? = null,
    val inLibraryMangaId: Long? = null,
)

data class TrackerLinkRef(
    val serviceId: Int,
    val mediaId: Long,
)

data class LibrarySeriesRef(
    val mangaId: Long,
    val title: String,
    val altTitles: List<String> = emptyList(),
    val tracks: List<TrackerLinkRef> = emptyList(),
)

sealed class FranchiseRelationAction {
    data class OpenLibrarySeries(
        val mangaId: Long,
    ) : FranchiseRelationAction()

    data class GlobalSearch(
        val query: String,
    ) : FranchiseRelationAction()

    data class OpenExternalUrl(
        val url: String,
    ) : FranchiseRelationAction()
}

@Serializable
private data class CachedRelationEnvelope(
    val cachedAtMillis: Long,
    val relations: List<FranchiseRelation>,
)

class FranchiseRelationCache(
    private val clock: Clock = SystemClock,
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
    private val cacheDir: File? = null,
    private val json: Json = DEFAULT_JSON,
) {
    private val memory = ConcurrentHashMap<String, CachedRelationEnvelope>()

    fun get(cacheKey: String): List<FranchiseRelation>? {
        val normalizedKey = sanitizeKey(cacheKey)
        val now = clock.nowMillis()
        memory[normalizedKey]?.let { envelope ->
            if (now - envelope.cachedAtMillis < ttlMillis) {
                return envelope.relations
            }
            memory.remove(normalizedKey)
            deleteDiskEntry(normalizedKey)
            return null
        }

        val diskEnvelope = readDiskEntry(normalizedKey) ?: return null
        if (now - diskEnvelope.cachedAtMillis >= ttlMillis) {
            deleteDiskEntry(normalizedKey)
            return null
        }
        memory[normalizedKey] = diskEnvelope
        return diskEnvelope.relations
    }

    fun put(
        cacheKey: String,
        relations: List<FranchiseRelation>,
    ) {
        val normalizedKey = sanitizeKey(cacheKey)
        val envelope = CachedRelationEnvelope(clock.nowMillis(), relations)
        memory[normalizedKey] = envelope
        writeDiskEntry(normalizedKey, envelope)
    }

    fun invalidate(cacheKey: String) {
        val normalizedKey = sanitizeKey(cacheKey)
        memory.remove(normalizedKey)
        deleteDiskEntry(normalizedKey)
    }

    fun clear() {
        memory.clear()
        cacheDir?.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".json")) {
                file.delete()
            }
        }
    }

    private fun diskFile(normalizedKey: String): File? =
        cacheDir?.let { dir -> File(dir, "$normalizedKey.json") }

    private fun readDiskEntry(normalizedKey: String): CachedRelationEnvelope? {
        val file = diskFile(normalizedKey) ?: return null
        if (!file.isFile) return null
        return runCatching {
            json.decodeFromString<CachedRelationEnvelope>(file.readText())
        }.getOrNull()
    }

    private fun writeDiskEntry(
        normalizedKey: String,
        envelope: CachedRelationEnvelope,
    ) {
        val file = diskFile(normalizedKey) ?: return
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(envelope))
        }
    }

    private fun deleteDiskEntry(normalizedKey: String) {
        diskFile(normalizedKey)?.takeIf { it.exists() }?.delete()
    }

    companion object {
        const val DEFAULT_TTL_MILLIS = 7L * 24L * 60L * 60L * 1_000L
        private val DEFAULT_JSON = Json { ignoreUnknownKeys = true }

        fun keyFor(
            trackerServiceId: Int,
            remoteId: Long,
        ): String = "${trackerServiceId}_$remoteId"

        private fun sanitizeKey(key: String): String =
            key.replace(Regex("[^A-Za-z0-9._-]"), "_")
    }
}

object FranchiseLibraryMatcher {
    fun attachLibraryMatches(
        relations: List<FranchiseRelation>,
        librarySeries: Collection<LibrarySeriesRef>,
    ): List<FranchiseRelation> {
        if (relations.isEmpty() || librarySeries.isEmpty()) return relations

        val byTrackerKey = HashMap<Pair<Int, Long>, Long>()
        val byNormalizedTitle = HashMap<String, Long>()
        for (series in librarySeries) {
            for (track in series.tracks) {
                byTrackerKey.putIfAbsent(track.serviceId to track.mediaId, series.mangaId)
            }
            normalizeTitle(series.title)?.let { byNormalizedTitle.putIfAbsent(it, series.mangaId) }
            for (alt in series.altTitles) {
                normalizeTitle(alt)?.let { byNormalizedTitle.putIfAbsent(it, series.mangaId) }
            }
        }

        return relations.map { relation ->
            val trackerMatch = byTrackerKey[relation.trackerServiceId to relation.remoteId]
            val titleMatch =
                if (trackerMatch != null || relation.mediaKind == RelatedMediaKind.ANIME) {
                    null
                } else {
                    (sequenceOf(relation.title) + relation.altTitles.asSequence())
                        .mapNotNull(::normalizeTitle)
                        .firstNotNullOfOrNull { byNormalizedTitle[it] }
                }
            val matchedId = trackerMatch ?: titleMatch
            if (matchedId != null) relation.copy(inLibraryMangaId = matchedId) else relation
        }
    }

    fun resolveAction(relation: FranchiseRelation): FranchiseRelationAction =
        when {
            relation.inLibraryMangaId != null -> FranchiseRelationAction.OpenLibrarySeries(relation.inLibraryMangaId)
            relation.mediaKind == RelatedMediaKind.ANIME && !relation.externalUrl.isNullOrBlank() ->
                FranchiseRelationAction.OpenExternalUrl(relation.externalUrl)
            else -> FranchiseRelationAction.GlobalSearch(relation.title)
        }

    internal fun normalizeTitle(raw: String): String? =
        raw
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{Nd}]+"), " ")
            .trim()
            .takeIf { it.isNotEmpty() }
}

class FranchiseRelationGraph(
    private val cache: FranchiseRelationCache = FranchiseRelationCache(),
) {
    fun getOrCompute(
        trackerServiceId: Int,
        remoteId: Long,
        librarySeries: Collection<LibrarySeriesRef> = emptyList(),
        loader: () -> List<FranchiseRelation>,
    ): List<FranchiseRelation> {
        val key = FranchiseRelationCache.keyFor(trackerServiceId, remoteId)
        val cached = cache.get(key)
        val raw =
            if (cached != null) {
                cached
            } else {
                val loaded = mergeAndSort(loader())
                cache.put(key, loaded)
                loaded
            }
        return FranchiseLibraryMatcher.attachLibraryMatches(raw, librarySeries)
    }

    companion object {
        private val DEFAULT_JSON = Json { ignoreUnknownKeys = true }
        private val MANGABAKA_TITLE_PRIORITIES = listOf("en", "ja-Latn", "ja", "ko-Latn", "ko", "zh-Latn", "zh")

        fun mergeAndSort(relations: List<FranchiseRelation>): List<FranchiseRelation> {
            val deduped = LinkedHashMap<String, FranchiseRelation>()
            for (relation in relations) {
                val key =
                    "${relation.trackerServiceId}:${relation.remoteId}:${relation.mediaKind}"
                val existing = deduped[key]
                if (existing == null || (existing.inLibraryMangaId == null && relation.inLibraryMangaId != null)) {
                    deduped[key] = relation
                }
            }
            return deduped.values.sortedWith(
                compareBy<FranchiseRelation> { it.relationType.displayOrder }
                    .thenBy { it.mediaKind.ordinal }
                    .thenBy { it.title.lowercase(Locale.ROOT) },
            )
        }

        fun normalizeRelationType(raw: String?): RelationType {
            val normalized =
                raw
                    ?.trim()
                    ?.uppercase(Locale.ROOT)
                    ?.replace('-', '_')
                    ?.replace(' ', '_')
                    ?: return RelationType.OTHER
            return when (normalized) {
                "PREQUEL" -> RelationType.PREQUEL
                "SEQUEL" -> RelationType.SEQUEL
                "SPIN_OFF", "SPINOFF" -> RelationType.SPIN_OFF
                "SIDE_STORY", "SIDESTORY" -> RelationType.SIDE_STORY
                "ADAPTATION" -> RelationType.ADAPTATION
                "ALTERNATIVE", "ALTERNATIVE_VERSION", "ALTERNATIVE_SETTING" -> RelationType.ALTERNATIVE
                "PARENT", "PARENT_STORY", "FULL_STORY" -> RelationType.PARENT
                else -> RelationType.OTHER
            }
        }

        fun parseAniListRelations(
            payload: String,
            json: Json = DEFAULT_JSON,
        ): List<FranchiseRelation> {
            val root = parseJsonObject(payload, json) ?: return emptyList()
            val media =
                (root["data"] as? JsonObject)?.get("Media") as? JsonObject
                    ?: root["Media"] as? JsonObject
                    ?: root
            val edges =
                (media["relations"] as? JsonObject)?.get("edges") as? JsonArray
                    ?: return emptyList()

            return edges.mapNotNull { element ->
                val edge = element as? JsonObject ?: return@mapNotNull null
                val node = edge["node"] as? JsonObject ?: return@mapNotNull null
                val id = node["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val titleObj = node["title"] as? JsonObject
                val preferred =
                    titleObj?.get("userPreferred")?.jsonPrimitive?.contentOrNull
                        ?: titleObj?.get("english")?.jsonPrimitive?.contentOrNull
                        ?: titleObj?.get("romaji")?.jsonPrimitive?.contentOrNull
                        ?: titleObj?.get("native")?.jsonPrimitive?.contentOrNull
                        ?: return@mapNotNull null
                val altTitles =
                    listOfNotNull(
                        titleObj?.get("english")?.jsonPrimitive?.contentOrNull,
                        titleObj?.get("romaji")?.jsonPrimitive?.contentOrNull,
                        titleObj?.get("native")?.jsonPrimitive?.contentOrNull,
                    ).map { it.trim() }
                        .filter { it.isNotEmpty() && !it.equals(preferred.trim(), ignoreCase = true) }
                        .distinct()
                val mediaKind = classifyMediaKind(node["type"]?.jsonPrimitive?.contentOrNull, node["format"]?.jsonPrimitive?.contentOrNull)
                val coverObj = node["coverImage"] as? JsonObject
                val coverUrl =
                    coverObj?.get("large")?.jsonPrimitive?.contentOrNull
                        ?: coverObj?.get("medium")?.jsonPrimitive?.contentOrNull
                val siteUrl =
                    node["siteUrl"]?.jsonPrimitive?.contentOrNull
                        ?: "https://anilist.co/${if (mediaKind == RelatedMediaKind.ANIME) "anime" else "manga"}/$id"
                FranchiseRelation(
                    relationType = normalizeRelationType(edge["relationType"]?.jsonPrimitive?.contentOrNull),
                    title = preferred.trim(),
                    altTitles = altTitles,
                    mediaKind = mediaKind,
                    trackerServiceId = TrackManager.ANILIST,
                    remoteId = id,
                    coverUrl = coverUrl,
                    externalUrl = siteUrl,
                )
            }
        }

        fun parseMalRelations(
            payload: String,
            json: Json = DEFAULT_JSON,
        ): List<FranchiseRelation> {
            val root = parseJsonObject(payload, json) ?: return emptyList()
            val results = mutableListOf<FranchiseRelation>()
            parseMalRelatedArray(root["related_manga"] as? JsonArray, RelatedMediaKind.MANGA, "manga", results)
            parseMalRelatedArray(root["related_anime"] as? JsonArray, RelatedMediaKind.ANIME, "anime", results)
            return results
        }

        private fun parseMalRelatedArray(
            entries: JsonArray?,
            mediaKind: RelatedMediaKind,
            pathSegment: String,
            output: MutableList<FranchiseRelation>,
        ) {
            if (entries == null) return
            for (element in entries) {
                val obj = element as? JsonObject ?: continue
                val node = obj["node"] as? JsonObject ?: continue
                val id = node["id"]?.jsonPrimitive?.longOrNull ?: continue
                val title = node["title"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val picture = node["main_picture"] as? JsonObject
                val coverUrl =
                    picture?.get("large")?.jsonPrimitive?.contentOrNull
                        ?: picture?.get("medium")?.jsonPrimitive?.contentOrNull
                val rawType =
                    obj["relation_type"]?.jsonPrimitive?.contentOrNull
                        ?: obj["relation_type_formatted"]?.jsonPrimitive?.contentOrNull
                output +=
                    FranchiseRelation(
                        relationType = normalizeRelationType(rawType),
                        title = title,
                        mediaKind = mediaKind,
                        trackerServiceId = TrackManager.MYANIMELIST,
                        remoteId = id,
                        coverUrl = coverUrl,
                        externalUrl = "https://myanimelist.net/$pathSegment/$id",
                    )
            }
        }

        fun parseMangaBakaRelations(
            payload: String,
            json: Json = DEFAULT_JSON,
        ): List<FranchiseRelation> {
            val root = parseJsonObject(payload, json) ?: return emptyList()
            val data = root["data"] as? JsonObject ?: root
            val relationships =
                data["relationships"]
                    ?: data["relations"]
                    ?: return emptyList()

            val results = mutableListOf<FranchiseRelation>()
            when (relationships) {
                is JsonObject -> {
                    for ((key, value) in relationships) {
                        val array = value as? JsonArray ?: continue
                        val relationType = normalizeRelationType(key)
                        for (entry in array) {
                            parseMangaBakaNode(entry, relationType)?.let { results += it }
                        }
                    }
                }
                is JsonArray -> {
                    for (entry in relationships) {
                        val obj = entry as? JsonObject ?: continue
                        val rawType =
                            obj["relation_type"]?.jsonPrimitive?.contentOrNull
                                ?: obj["relation"]?.jsonPrimitive?.contentOrNull
                                ?: obj["type"]?.jsonPrimitive?.contentOrNull
                        val target =
                            obj["series"] as? JsonObject
                                ?: obj["target"] as? JsonObject
                                ?: obj
                        parseMangaBakaNode(target, normalizeRelationType(rawType))?.let { results += it }
                    }
                }
                else -> Unit
            }
            return results
        }

        private fun parseMangaBakaNode(
            element: JsonElement,
            relationType: RelationType,
        ): FranchiseRelation? {
            val obj = element as? JsonObject ?: return null
            val id = obj["id"]?.jsonPrimitive?.longOrNull ?: return null
            val (title, altTitles) = extractMangaBakaTitles(obj)
            if (title.isBlank()) return null
            val coverUrl =
                (obj["cover"] as? JsonObject)
                    ?.let { it["x250"] as? JsonObject }
                    ?.get("x1")
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?: obj["cover_url"]?.jsonPrimitive?.contentOrNull
            val mediaKind = classifyMediaKind(obj["type"]?.jsonPrimitive?.contentOrNull, null)
            return FranchiseRelation(
                relationType = relationType,
                title = title,
                altTitles = altTitles,
                mediaKind = mediaKind,
                trackerServiceId = TrackManager.MANGABAKA,
                remoteId = id,
                coverUrl = coverUrl,
                externalUrl = "https://mangabaka.org/$id",
            )
        }

        private fun extractMangaBakaTitles(obj: JsonObject): Pair<String, List<String>> {
            val titlesArray = obj["titles"] as? JsonArray
            if (titlesArray != null && titlesArray.isNotEmpty()) {
                val parsed =
                    titlesArray.mapNotNull { el ->
                        val item = el as? JsonObject ?: return@mapNotNull null
                        val text = item["title"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                        val language = item["language"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val isPrimary = item["is_primary"]?.jsonPrimitive?.booleanOrNull == true
                        Triple(text, language, isPrimary)
                    }
                val best =
                    MANGABAKA_TITLE_PRIORITIES.firstNotNullOfOrNull { lang ->
                        parsed
                            .filter { it.second == lang }
                            .minByOrNull { if (it.third) 0 else 1 }
                            ?.first
                    } ?: parsed.firstOrNull()?.first
                if (best != null) {
                    val alts =
                        parsed
                            .map { it.first }
                            .filter { !it.equals(best, ignoreCase = true) }
                            .distinct()
                    return best to alts
                }
            }
            val directTitle = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            return directTitle to emptyList()
        }

        fun parseShikimoriRelations(
            payload: String,
            json: Json = DEFAULT_JSON,
        ): List<FranchiseRelation> {
            val array = runCatching { json.parseToJsonElement(payload) as? JsonArray }.getOrNull() ?: return emptyList()
            return array.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val relationType =
                    normalizeRelationType(
                        obj["relation"]?.jsonPrimitive?.contentOrNull
                            ?: obj["relation_russian"]?.jsonPrimitive?.contentOrNull,
                    )
                val mangaNode = obj["manga"] as? JsonObject
                val animeNode = obj["anime"] as? JsonObject
                val (node, defaultKind) =
                    when {
                        mangaNode != null -> mangaNode to RelatedMediaKind.MANGA
                        animeNode != null -> animeNode to RelatedMediaKind.ANIME
                        else -> return@mapNotNull null
                    }
                val id = node["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val name = node["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val russian = node["russian"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && !it.equals(name, ignoreCase = true) }
                val kind =
                    if (defaultKind == RelatedMediaKind.ANIME) {
                        RelatedMediaKind.ANIME
                    } else {
                        classifyMediaKind(null, node["kind"]?.jsonPrimitive?.contentOrNull)
                    }
                val imageObj = node["image"] as? JsonObject
                val imagePath =
                    imageObj?.get("original")?.jsonPrimitive?.contentOrNull
                        ?: imageObj?.get("preview")?.jsonPrimitive?.contentOrNull
                val coverUrl = resolveShikimoriUrl(imagePath)
                val externalUrl = resolveShikimoriUrl(node["url"]?.jsonPrimitive?.contentOrNull)
                FranchiseRelation(
                    relationType = relationType,
                    title = name,
                    altTitles = listOfNotNull(russian),
                    mediaKind = kind,
                    trackerServiceId = TrackManager.SHIKIMORI,
                    remoteId = id,
                    coverUrl = coverUrl,
                    externalUrl = externalUrl,
                )
            }
        }

        fun parseKitsuRelations(
            payload: String,
            json: Json = DEFAULT_JSON,
        ): List<FranchiseRelation> {
            val root = parseJsonObject(payload, json) ?: return emptyList()
            val included = root["included"] as? JsonArray ?: return emptyList()

            val destinationsByKey = HashMap<Pair<String, String>, JsonObject>()
            val relationships = mutableListOf<JsonObject>()
            for (element in included) {
                val obj = element as? JsonObject ?: continue
                val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: continue
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: continue
                if (type == "mediaRelationships") {
                    relationships += obj
                } else {
                    destinationsByKey[type to id] = obj
                }
            }

            return relationships.mapNotNull { rel ->
                val attrs = rel["attributes"] as? JsonObject ?: return@mapNotNull null
                val role = attrs["role"]?.jsonPrimitive?.contentOrNull
                val destRef =
                    (rel["relationships"] as? JsonObject)
                        ?.let { it["destination"] as? JsonObject }
                        ?.let { it["data"] as? JsonObject }
                        ?: return@mapNotNull null
                val destType = destRef["type"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val destIdStr = destRef["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val destId = destIdStr.toLongOrNull() ?: return@mapNotNull null
                val destObj = destinationsByKey[destType to destIdStr] ?: return@mapNotNull null
                val destAttrs = destObj["attributes"] as? JsonObject ?: return@mapNotNull null

                val titlesObj = destAttrs["titles"] as? JsonObject
                val title =
                    destAttrs["canonicalTitle"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                        ?: titlesObj?.get("en")?.jsonPrimitive?.contentOrNull?.trim()
                        ?: titlesObj?.get("en_jp")?.jsonPrimitive?.contentOrNull?.trim()
                        ?: return@mapNotNull null
                val altTitles =
                    titlesObj
                        ?.values
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }
                        ?.filter { it.isNotEmpty() && !it.equals(title, ignoreCase = true) }
                        ?.distinct()
                        .orEmpty()

                val poster = destAttrs["posterImage"] as? JsonObject
                val coverUrl =
                    poster?.get("large")?.jsonPrimitive?.contentOrNull
                        ?: poster?.get("original")?.jsonPrimitive?.contentOrNull
                        ?: poster?.get("medium")?.jsonPrimitive?.contentOrNull
                val slug = destAttrs["slug"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: destIdStr
                val mediaKind = classifyMediaKind(destType, destAttrs["subtype"]?.jsonPrimitive?.contentOrNull)
                val urlSegment = if (mediaKind == RelatedMediaKind.ANIME) "anime" else "manga"

                FranchiseRelation(
                    relationType = normalizeRelationType(role),
                    title = title,
                    altTitles = altTitles,
                    mediaKind = mediaKind,
                    trackerServiceId = TrackManager.KITSU,
                    remoteId = destId,
                    coverUrl = coverUrl,
                    externalUrl = "https://kitsu.app/$urlSegment/$slug",
                )
            }
        }

        private fun parseJsonObject(
            payload: String,
            json: Json,
        ): JsonObject? = runCatching { json.parseToJsonElement(payload) as? JsonObject }.getOrNull()

        private fun resolveShikimoriUrl(path: String?): String? {
            val trimmed = path?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://shikimori.one${if (trimmed.startsWith("/")) trimmed else "/$trimmed"}"
            }
        }

        private fun classifyMediaKind(
            type: String?,
            format: String?,
        ): RelatedMediaKind {
            val normFormat = format?.trim()?.uppercase(Locale.ROOT)
            if (normFormat == "NOVEL" || normFormat == "LIGHT_NOVEL") {
                return RelatedMediaKind.NOVEL
            }
            return when (type?.trim()?.uppercase(Locale.ROOT)) {
                "ANIME" -> RelatedMediaKind.ANIME
                "MANGA", "MANHWA", "MANHUA", "ONE_SHOT", "OEL", "DOUJINSHI" -> RelatedMediaKind.MANGA
                "NOVEL", "LIGHT_NOVEL" -> RelatedMediaKind.NOVEL
                else -> RelatedMediaKind.MANGA
            }
        }
    }
}
