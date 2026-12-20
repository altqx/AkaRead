package app.akaread.data.image.coil

import coil3.getOrDefault
import coil3.key.Keyer
import coil3.request.Options
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.models.Manga
import app.akaread.di.AppGraph
import app.akaread.util.storage.DiskUtil

class MangaCoverKeyer(
    private val coverCache: CoverCache? = null,
) : Keyer<Manga> {
    override fun key(
        data: Manga,
        options: Options,
    ): String? {
        val useCustomCover = options.extras.getOrDefault(MangaCoverFetcher.useCustomCoverKey)
        if (useCustomCover) {
            val cache = coverCache ?: runCatching { AppGraph.get().coverCache }.getOrNull()
            val customCoverFile = cache?.getCustomCoverFile(data)?.takeIf { it.exists() }
            if (customCoverFile != null) {
                return "custom:${data.id}:${customCoverFile.lastModified()}"
            }
        }
        val url = data.thumbnail_url
        if (url.isNullOrBlank()) return null
        val hash = DiskUtil.hashKeyForDisk(url)
        return if (useCustomCover) hash else "online:$hash"
    }
}
