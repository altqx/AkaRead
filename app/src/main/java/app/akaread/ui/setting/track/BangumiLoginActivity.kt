package app.akaread.ui.setting.track

import android.net.Uri

class BangumiLoginActivity : BaseOAuthLoginActivity() {
    override fun handleResult(data: Uri?) {
        handleOAuthCodeResult(
            data = data,
            serviceName = "Bangumi",
            verifyState = { trackManager.bangumi.verifyOAuthState(it) },
            onCode = { trackManager.bangumi.login(it) },
        )
    }
}
