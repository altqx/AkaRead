package app.akaread.ui.extension

import android.content.pm.PackageInstaller
import app.akaread.extension.model.Extension
import app.akaread.extension.model.InstallStep

/**
 * Item that contains source information.
 *
 * @param header The header for this item.
 */
data class ExtensionItem(
    val extension: Extension,
    val header: ExtensionGroupItem? = null,
    val installStep: InstallStep? = null,
    val session: PackageInstaller.SessionInfo? = null,
) {
    constructor(
        extension: Extension,
        header: ExtensionGroupItem? = null,
        installInfo: ExtensionIntallInfo?,
    ) : this(extension, header, installInfo?.first, installInfo?.second)

    val sessionProgress: Int?
        get() = (session?.progress?.times(100)?.toInt())

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        return extension.pkgName == (other as ExtensionItem).extension.pkgName
    }

    override fun hashCode(): Int = extension.pkgName.hashCode()
}
