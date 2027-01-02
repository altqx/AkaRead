package app.akaread.data.updater

import android.content.Context
import android.os.Build
import app.akaread.BuildConfig
import app.akaread.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.parseAs
import app.akaread.util.system.localeContext
import app.akaread.util.system.withIOContext
import app.akaread.di.AppGraph
import kotlinx.serialization.json.Json
import java.util.Date
import java.util.concurrent.TimeUnit

class AppUpdateChecker(
    private val networkService: NetworkHelper = AppGraph.get().networkHelper,
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
    private val json: Json = AppGraph.get().json,
) {

    suspend fun checkForUpdate(
        context: Context,
        isUserPrompt: Boolean = false,
        doExtrasAfterNewUpdate: Boolean = true,
    ): AppUpdateResult {
        // Limit checks to once a day at most
        if (!isUserPrompt && Date().time < preferences.lastAppCheck().get() + TimeUnit.DAYS.toMillis(1)) {
            return AppUpdateResult.NoNewUpdate
        }

        return withIOContext {
            val result =
                with(json) {
                    if (preferences.checkForBetas().get()) {
                        networkService.client
                            .newCall(GET("https://api.github.com/repos/$GITHUB_REPO/releases"))
                            .await()
                            .parseAs<List<GithubRelease>>()
                            .let { githubReleases ->
                                val releases =
                                    githubReleases.take(10).filter {
                                        !it.downloadLinkOrNull.isNullOrBlank() && isNewVersion(it.version)
                                    }
                                // Check if any of the latest versions are newer than the current version
                                val release =
                                    releases
                                        .maxWithOrNull { r1, r2 ->
                                            when {
                                                r1.version == r2.version -> 0
                                                isNewVersion(r2.version, r1.version) -> -1
                                                else -> 1
                                            }
                                        }
                                preferences.lastAppCheck().set(Date().time)

                                if (release != null) {
                                    AppUpdateResult.NewUpdate(release)
                                } else {
                                    AppUpdateResult.NoNewUpdate
                                }
                            }
                    } else {
                        networkService.client
                            .newCall(GET("https://api.github.com/repos/$GITHUB_REPO/releases/latest"))
                            .await()
                            .parseAs<GithubRelease>()
                            .let {
                                preferences.lastAppCheck().set(Date().time)

                                if (!it.downloadLinkOrNull.isNullOrBlank() && isNewVersion(it.version)) {
                                    AppUpdateResult.NewUpdate(it)
                                } else {
                                    AppUpdateResult.NoNewUpdate
                                }
                            }
                    }
                }
            if (result is AppUpdateResult.NewUpdate &&
                !AppUpdateSkipPolicy.shouldPromptUpdate(
                    releaseVersion = result.release.version,
                    skippedVersion = preferences.skipUpdateVersion().get(),
                    forceCheck = isUserPrompt,
                )
            ) {
                return@withIOContext AppUpdateResult.NoNewUpdate
            }
            if (doExtrasAfterNewUpdate && result is AppUpdateResult.NewUpdate) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    preferences.appShouldAutoUpdate() != AppDownloadInstallJob.NEVER
                ) {
                    AppDownloadInstallJob.start(context, null, false, waitUntilIdle = true)
                }
                AppUpdateNotifier(context.localeContext).promptUpdate(result.release)
            }

            result
        }
    }

    private fun isNewVersion(
        versionTag: String,
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): Boolean {
        val newParsed = parseVersion(versionTag) ?: return false
        val oldParsed = parseVersion(currentVersion) ?: return false

        val commonLen = minOf(newParsed.semVer.size, oldParsed.semVer.size)
        for (index in 0 until commonLen) {
            if (newParsed.semVer[index] != oldParsed.semVer[index]) {
                return newParsed.semVer[index] > oldParsed.semVer[index]
            }
        }
        if (newParsed.semVer.size != oldParsed.semVer.size) {
            return newParsed.semVer.size > oldParsed.semVer.size
        }

        val newPre = newParsed.preReleaseTokens
        val oldPre = oldParsed.preReleaseTokens
        return when {
            oldPre == null -> false
            newPre == null -> true
            else -> comparePreReleaseTokens(newPre, oldPre) > 0
        }
    }

    private fun parseVersion(raw: String): ParsedVersion? {
        val withoutBuild = raw.trim().substringBefore('+')
        val hyphenIndex = withoutBuild.indexOf('-')
        val corePart =
            (if (hyphenIndex >= 0) withoutBuild.substring(0, hyphenIndex) else withoutBuild)
                .trimStart { it.isLetter() }
        val coreSegments = corePart.split(".")
        if (coreSegments.isEmpty() || coreSegments.any { it.isEmpty() }) return null
        val semVer = coreSegments.map { it.toLongOrNull() ?: return null }

        val preReleaseTokens =
            if (hyphenIndex >= 0) {
                val preRaw = withoutBuild.substring(hyphenIndex + 1)
                if (preRaw.isEmpty()) return null
                val tokens = PRE_RELEASE_TOKEN_REGEX.findAll(preRaw).map { it.value }.toList()
                if (tokens.isEmpty()) return null
                tokens
            } else {
                null
            }
        return ParsedVersion(semVer, preReleaseTokens)
    }

    private fun comparePreReleaseTokens(
        newTokens: List<String>,
        oldTokens: List<String>,
    ): Int {
        val commonLen = minOf(newTokens.size, oldTokens.size)
        for (index in 0 until commonLen) {
            val newToken = newTokens[index]
            val oldToken = oldTokens[index]
            val newNum = newToken.toLongOrNull()
            val oldNum = oldToken.toLongOrNull()
            val cmp =
                when {
                    newNum != null && oldNum != null -> newNum.compareTo(oldNum)
                    newNum != null -> -1
                    oldNum != null -> 1
                    else -> newToken.compareTo(oldToken, ignoreCase = true)
                }
            if (cmp != 0) return cmp
        }
        return newTokens.size.compareTo(oldTokens.size)
    }

    private data class ParsedVersion(
        val semVer: List<Long>,
        val preReleaseTokens: List<String>?,
    )

    companion object {
        private val PRE_RELEASE_TOKEN_REGEX = Regex("\\d+|[^\\d.-]+")
    }
}

val RELEASE_TAG: String by lazy {
    "v${BuildConfig.VERSION_NAME}"
}

const val GITHUB_REPO: String = "altqx/AkaRead"

const val GITHUB_URL = "https://github.com/$GITHUB_REPO"

val RELEASE_URL = "$GITHUB_URL/releases/tag/$RELEASE_TAG"
