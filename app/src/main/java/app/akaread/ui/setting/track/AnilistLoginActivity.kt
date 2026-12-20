package app.akaread.ui.setting.track

import android.net.Uri
import app.akaread.data.track.auth.parseFragmentParam
import timber.log.Timber

class AnilistLoginActivity : BaseOAuthLoginActivity() {
    override fun handleResult(data: Uri?) {
        val fragment = data?.fragment
        val state = parseFragmentParam(fragment, "state")
        if (!trackManager.aniList.verifyOAuthState(state)) {
            Timber.w("Invalid or missing OAuth state from AniList")
            returnToSettings()
            return
        }
        val accessToken = parseFragmentParam(fragment, "access_token")
        if (!accessToken.isNullOrEmpty()) {
            login { trackManager.aniList.login(accessToken) }
        } else {
            trackManager.aniList.logout()
            returnToSettings()
        }
    }
}
