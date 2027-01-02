package app.akaread.ui.setting.track

import android.net.Uri
import android.widget.Toast
import app.akaread.data.track.comick.ComickMissingScopesException
import app.akaread.util.system.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ComickLoginActivity : BaseOAuthLoginActivity() {
    override fun handleResult(data: Uri?) {
        handleOAuthCodeResult(
            data = data,
            serviceName = "Comick",
            verifyState = { it != null && trackManager.comick.verifyOAuthState(it) },
        ) { code ->
            try {
                trackManager.comick.login(code)
            } catch (e: ComickMissingScopesException) {
                withContext(Dispatchers.Main) {
                    toast(e.message, Toast.LENGTH_LONG)
                }
            }
        }
    }
}
