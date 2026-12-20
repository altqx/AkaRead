package eu.kanade.tachiyomi.data.updater

object AppUpdateSkipPolicy {
    fun shouldPromptUpdate(
        releaseVersion: String,
        skippedVersion: String,
        forceCheck: Boolean,
    ): Boolean {
        if (forceCheck) return true
        if (skippedVersion.isBlank()) return true
        return releaseVersion != skippedVersion
    }
}
