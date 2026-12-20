package app.akaread.extension.model

import android.graphics.drawable.Drawable
import eu.kanade.tachiyomi.source.Source
import kotlinx.serialization.Serializable

sealed class Extension {
    abstract val name: String
    abstract val pkgName: String
    abstract val versionName: String
    abstract val versionCode: Long
    abstract val libVersion: Double
    abstract val lang: String?
    abstract val contentWarning: ContentWarning

    val contentRating: ContentRating
        get() = contentWarning.minContentRating

    val isNsfw: Boolean
        get() = contentWarning != ContentWarning.SAFE

    data class Installed(
        override val name: String,
        override val pkgName: String,
        override val versionName: String,
        override val versionCode: Long,
        override val libVersion: Double,
        override val lang: String,
        override val contentWarning: ContentWarning = ContentWarning.SAFE,
        val pkgFactory: String?,
        val sources: List<Source>,
        val icon: Drawable?,
        val hasUpdate: Boolean = false,
        val isObsolete: Boolean = false,
        val isShared: Boolean,
        val repoUrl: String? = null,
        val migratorClassName: String? = null,
    ) : Extension()

    data class Available(
        override val name: String,
        override val pkgName: String,
        override val versionName: String,
        override val versionCode: Long,
        override val libVersion: Double,
        override val lang: String,
        override val contentWarning: ContentWarning = ContentWarning.SAFE,
        val apkName: String,
        val iconUrl: String,
        val sources: List<AvailableSource>,
        val repoUrl: String,
    ) : Extension() {
        fun isUpdateFor(installed: Installed): Boolean =
            versionCode > installed.versionCode ||
                (versionCode == installed.versionCode && libVersion > installed.libVersion)
    }

    @Serializable
    data class AvailableSource(
        val name: String,
        val id: Long,
        val lang: String,
        val baseUrl: String,
    )

    data class Untrusted(
        override val name: String,
        override val pkgName: String,
        override val versionName: String,
        override val versionCode: Long,
        override val libVersion: Double,
        val signatureHash: String,
        override val lang: String? = null,
        override val contentWarning: ContentWarning = ContentWarning.SAFE,
    ) : Extension()

    data class NotLoaded(
        override val name: String,
        override val pkgName: String,
        override val versionName: String,
        override val versionCode: Long,
        override val libVersion: Double = 0.0,
        val isShared: Boolean,
        val signatures: List<String>,
        val reason: Reason,
        override val lang: String? = null,
        override val contentWarning: ContentWarning = ContentWarning.SAFE,
    ) : Extension() {
        sealed interface Reason {
            data object Malformed : Reason

            data object UnsupportedLibVersion : Reason

            data object Unsigned : Reason

            data class Untrusted(
                val signatureHash: String,
            ) : Reason

            data object Filtered : Reason

            data class Failed(
                val message: String,
                val stackTrace: String,
            ) : Reason
        }
    }
}
