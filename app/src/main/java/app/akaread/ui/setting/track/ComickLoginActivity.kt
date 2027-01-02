package app.akaread.ui.setting.track

import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import app.akaread.data.track.comick.ComickMissingScopesException
import app.akaread.util.system.launchIO
import app.akaread.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

class ComickLoginActivity : BaseOAuthLoginActivity() {
    override fun handleResult(data: Uri?) {
        val state = data?.getQueryParameter("state")
        if (data == null || state == null || !trackManager.comick.verifyOAuthState(state)) {
            Timber.w("Invalid or missing OAuth state from Comick")
            returnToSettings()
            return
        }
        val code = data.getQueryParameter("code")
        if (code.isNullOrEmpty()) {
            returnToSettings()
            return
        }
        lifecycleScope.launchIO {
            try {
                trackManager.comick.login(code)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ComickMissingScopesException) {
                withContext(Dispatchers.Main) {
                    toast(e.message, Toast.LENGTH_LONG)
                }
            } catch (e: Exception) {
                Timber.e(e)
            }
            withContext(Dispatchers.Main) {
                returnToSettings()
            }
        }
    }
}
