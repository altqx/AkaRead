package eu.kanade.tachiyomi.ui.extension.details.compose

import android.graphics.drawable.Drawable
import eu.kanade.tachiyomi.extension.model.ContentWarning

data class ExtensionDetailsHeaderUiState(
    val name: String = "",
    val pkgName: String = "",
    val versionName: String = "",
    val versionCode: Long = 0L,
    val libVersion: Double = 0.0,
    val repoUrl: String? = null,
    val langDisplayName: String = "",
    val isNsfw: Boolean = false,
    val contentWarning: ContentWarning = if (isNsfw) ContentWarning.NSFW else ContentWarning.SAFE,
    val isObsolete: Boolean = false,
    val isShared: Boolean = false,
    val icon: Drawable? = null,
    val showWebViewButton: Boolean = false,
)
