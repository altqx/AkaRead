package app.akaread.data.updater

import android.os.Build
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Release object.
 * Contains information about the latest release from GitHub.
 *
 * @param version version of latest release.
 * @param info log of latest release.
 * @param assets assets of latest release.
 */
@Serializable
data class GithubRelease(
    @SerialName("tag_name") val version: String,
    @SerialName("body") val info: String,
    @SerialName("html_url") val releaseLink: String,
    @SerialName("prerelease") val preRelease: Boolean?,
    @SerialName("assets") private val assets: List<Assets> = emptyList(),
) {
    /**
     * Get download link of latest release from the assets.
     * @return download link of latest release, or an empty string if the release has no assets.
     */
    val downloadLink: String
        get() = downloadLinkOrNull.orEmpty()

    internal val downloadLinkOrNull: String?
        get() {
            val apkVariant =
                when (Build.SUPPORTED_ABIS.firstOrNull()) {
                    "arm64-v8a" -> "-arm64-v8a"
                    "armeabi-v7a" -> "-armeabi-v7a"
                    "x86" -> "-x86"
                    "x86_64" -> "-x86_64"
                    else -> ""
                }

            return assets.find { it.downloadLink.contains("AkaRead$apkVariant-") }?.downloadLink
                ?: assets.firstOrNull()?.downloadLink
        }

    /**
     * Assets class containing download url.
     * @param downloadLink download url.
     */
    @Serializable
    data class Assets(
        @SerialName("browser_download_url") val downloadLink: String,
    )
}
