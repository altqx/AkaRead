package eu.kanade.tachiyomi.ui.setting.track

import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import eu.kanade.tachiyomi.data.track.comick.ComickMissingScopesException
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

class ComickLoginActivity : BaseOAuthLoginActivity() {
    override fun handleResult(data: Uri?) {
        val state = data?.getQueryParameter("state")
        val code = data?.getQueryParameter("code")
        if (state == null) {
            Timber.w("Did not receive state parameter from Comick OAuth")
            returnToSettings()
            return
        }
        if (code == null) {
            trackManager.comick.logout()
            returnToSettings()
            return
        }
        if (!trackManager.comick.verifyOAuthState(state)) {
            Timber.w("Received wrong OAuth state back from Comick")
            returnToSettings()
            return
        }
        lifecycleScope.launchIO {
            try {
                trackManager.comick.login(code)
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
