package app.akaread.ui.base.controller

import android.os.Bundle
import android.view.View
import androidx.viewbinding.ViewBinding
import app.akaread.ui.base.presenter.BaseCoroutinePresenter

abstract class BaseCoroutineController<VB : ViewBinding, PS : BaseCoroutinePresenter<*>>(
    bundle: Bundle? = null,
) : BaseController<VB>(bundle) {
    abstract val presenter: PS

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        presenter.takeView(this)
        presenter.onCreate()
    }

    private fun <V> BaseCoroutinePresenter<V>.takeView(view: Any) = attachView(view as? V)

    override fun onDestroy() {
        super.onDestroy()
        presenter.onDestroy()
    }
}
