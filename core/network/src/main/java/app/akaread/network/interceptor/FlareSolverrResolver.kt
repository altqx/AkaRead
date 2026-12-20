package app.akaread.network.interceptor

import app.akaread.network.FlareSolverr
import app.akaread.network.FlareSolverrConfig
import okhttp3.Headers
import okhttp3.HttpUrl

class FlareSolverrResolver(
    private val configProvider: () -> FlareSolverrConfig,
    private val solverProvider: () -> FlareSolverr,
    private val isCanceled: () -> Boolean = { false },
) : ChallengeResolver {
    override fun resolve(
        url: HttpUrl,
        requestHeaders: Headers,
    ): ChallengeResolution {
        val endpoint = configProvider().endpoint() ?: return ChallengeResolution.Failed()
        return resolve(url, requestHeaders, endpoint, isCanceled)
    }

    internal fun resolve(
        url: HttpUrl,
        @Suppress("UNUSED_PARAMETER") requestHeaders: Headers,
        expectedEndpoint: HttpUrl,
        isCanceled: () -> Boolean,
    ): ChallengeResolution {
        if (isCanceled()) return ChallengeResolution.Failed()
        val solution = solverProvider().solve(expectedEndpoint, url) ?: return ChallengeResolution.Failed()
        if (isCanceled() || configProvider().endpoint() != expectedEndpoint) return ChallengeResolution.Failed()
        return ChallengeResolution.Cleared(
            cookie = solution.cookie,
            userAgent = solution.userAgent,
        )
    }
}
