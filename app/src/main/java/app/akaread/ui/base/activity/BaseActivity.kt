package app.akaread.ui.base.activity

import android.os.Bundle
import androidx.viewbinding.ViewBinding
import app.akaread.ui.main.SearchActivity
import app.akaread.ui.security.SecureActivityDelegate

abstract class BaseActivity<VB : ViewBinding> : BaseThemedActivity() {
    lateinit var binding: VB
    val isBindingInitialized get() = this::binding.isInitialized

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SecureActivityDelegate.setSecure(this)
    }

    override fun onResume() {
        super.onResume()
        if (this !is SearchActivity) {
            SecureActivityDelegate.promptLockIfNeeded(this)
        }
    }
}
