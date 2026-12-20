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
        if (data.thumbnail_url.isNullOrBlank()) return null
        return if (!data.favorite) {
            data.thumbnail_url!!
        } else {
            DiskUtil.hashKeyForDisk(data.thumbnail_url!!)
        }
    }
}
