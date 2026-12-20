package app.akaread.extension.model

object ExtensionApiVersion {
    const val LIB_VERSION_MIN = 1.3
    const val LIB_VERSION_MAX = 1.7

    fun isSupported(libVersion: Double?): Boolean =
        libVersion != null && libVersion in LIB_VERSION_MIN..LIB_VERSION_MAX

    fun parseSupported(versionName: String?): Double? =
        versionName
            ?.substringBeforeLast('.')
            ?.toDoubleOrNull()
            ?.takeIf(::isSupported)
}
