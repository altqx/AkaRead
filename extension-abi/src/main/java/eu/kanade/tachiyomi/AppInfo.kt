package eu.kanade.tachiyomi

import app.akaread.extension.abi.ExtensionAbiRuntime
import eu.kanade.tachiyomi.source.model.SManga

/**
 * Used by extensions.
 */
object AppInfo {
    /**
     * Version code of the host application. May be useful for sharing as User-Agent information.
     * Note that this value differs between forks so logic should not rely on it.
     *
     * @since extension-lib 1.3
     */
    fun getVersionCode(): Int = ExtensionAbiRuntime.versionCode

    /**
     * Version name of the host application. May be useful for sharing as User-Agent information.
     * Note that this value differs between forks so logic should not rely on it.
     *
     * @since extension-lib 1.3
     */
    fun getVersionName(): String = ExtensionAbiRuntime.versionName

    /**
     * A list of supported image MIME types by the reader.
     * e.g. ["image/jpeg", "image/png", ...]
     *
     * @since extension-lib 1.5
     */
    fun getSupportedImageMimeTypes(): List<String> = ExtensionAbiRuntime.supportedImageMimeTypes

    /**
     * Highest [SManga.ContentRating] the user allows in the app.
     *
     * @since extensions-lib 1.7
     */
    fun getMaxContentRating(): SManga.ContentRating = ExtensionAbiRuntime.maxContentRating()
}
