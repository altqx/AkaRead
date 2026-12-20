package eu.kanade.tachiyomi.ui.extension.details.compose

import android.graphics.drawable.Drawable

data class ExtensionDetailsHeaderUiState(
    val name: String = "",
    val pkgName: String = "",
    val versionName: String = "",
    val langDisplayName: String = "",
    val isNsfw: Boolean = false,
    val isObsolete: Boolean = false,
    val isShared: Boolean = false,
    val icon: Drawable? = null,
    val showWebViewButton: Boolean = false,
)
