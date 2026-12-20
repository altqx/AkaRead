package app.akaread.ui.setting.track

import android.net.Uri
import timber.log.Timber

class HikkaLoginActivity : BaseOAuthLoginActivity() {
    override fun handleResult(data: Uri?) {
        if (!trackManager.hikka.consumePendingLogin()) {
            Timber.w("Ignoring unsolicited Hikka OAuth callback")
            returnToSettings()
            return
        }
        val reference = data?.getQueryParameter("reference")
        if (reference != null) {
            login { trackManager.hikka.login(reference) }
        } else {
            trackManager.hikka.logout()
            returnToSettings()
        }
    }
}
