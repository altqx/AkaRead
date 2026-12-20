package app.akaread.ui.setting.track

import android.net.Uri
import timber.log.Timber

class MyAnimeListLoginActivity : BaseOAuthLoginActivity() {
    override fun handleResult(data: Uri?) {
        val state = data?.getQueryParameter("state")
        if (!trackManager.myAnimeList.verifyOAuthState(state)) {
            Timber.w("Invalid or missing OAuth state from MyAnimeList")
            returnToSettings()
            return
        }
        val code = data?.getQueryParameter("code")
        if (!code.isNullOrEmpty()) {
            login { trackManager.myAnimeList.login(code) }
        } else {
            returnToSettings()
        }
    }
}
