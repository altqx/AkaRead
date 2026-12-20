package app.akaread.ui.setting.track

import android.net.Uri
import timber.log.Timber

class BangumiLoginActivity : BaseOAuthLoginActivity() {
    override fun handleResult(data: Uri?) {
        val state = data?.getQueryParameter("state")
        if (!trackManager.bangumi.verifyOAuthState(state)) {
            Timber.w("Invalid or missing OAuth state from Bangumi")
            returnToSettings()
            return
        }
        val code = data?.getQueryParameter("code")
        if (code != null) {
            login { trackManager.bangumi.login(code) }
        } else {
            trackManager.bangumi.logout()
            returnToSettings()
        }
    }
}
