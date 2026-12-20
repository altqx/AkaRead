package app.akaread.ui.setting.track

import android.net.Uri
import timber.log.Timber

class MangaBakaLoginActivity : BaseOAuthLoginActivity() {
    override fun handleResult(data: Uri?) {
        val state = data?.getQueryParameter("state")
        if (state == null || !trackManager.mangaBaka.verifyOAuthState(state)) {
            Timber.w("Invalid or missing OAuth state from MangaBaka")
            returnToSettings()
            return
        }
        val code = data?.getQueryParameter("code")
        if (code != null) {
            login { trackManager.mangaBaka.login(code) }
        } else {
            trackManager.mangaBaka.logout()
            returnToSettings()
        }
    }
}
