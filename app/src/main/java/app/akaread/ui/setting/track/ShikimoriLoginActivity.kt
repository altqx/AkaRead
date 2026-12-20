package app.akaread.ui.setting.track

import android.net.Uri
import timber.log.Timber

class ShikimoriLoginActivity : BaseOAuthLoginActivity() {
    override fun handleResult(data: Uri?) {
        val state = data?.getQueryParameter("state")
        if (!trackManager.shikimori.verifyOAuthState(state)) {
            Timber.w("Invalid or missing OAuth state from Shikimori")
            returnToSettings()
            return
        }
        val code = data?.getQueryParameter("code")
        if (code != null) {
            login { trackManager.shikimori.login(code) }
        } else {
            trackManager.shikimori.logout()
            returnToSettings()
        }
    }
}
