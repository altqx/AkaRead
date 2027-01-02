package app.akaread.ui.base.presenter

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.lang.ref.WeakReference

open class BaseCoroutinePresenter<T> {
    var presenterScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var weakView: WeakReference<T>? = null
    protected val view: T?
        get() = weakView?.get()

    open fun attachView(view: T?) {
        weakView = WeakReference(view)
    }

    open fun onCreate() {
    }

    open fun onDestroy() {
        presenterScope.cancel()
        weakView = null
    }
}
