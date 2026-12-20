package app.akaread.data.image.coil

import coil3.key.Keyer
import coil3.request.Options
import app.akaread.data.database.models.Manga
import app.akaread.util.storage.DiskUtil

class MangaCoverKeyer : Keyer<Manga> {
    override fun key(
        data: Manga,
        options: Options,
    ): String? {
        val url = data.thumbnail_url
        if (url.isNullOrBlank()) return null
        return DiskUtil.hashKeyForDisk(url)
    }
}
