package app.akaread.ui.extension.details

import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import app.akaread.extension.ExtensionManager
import app.akaread.ui.base.presenter.BaseCoroutinePresenter
import app.akaread.util.system.launchUI
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

class ExtensionDetailsPresenter(
    val pkgName: String,
    private val extensionManager: ExtensionManager = AppGraph.get().extensionManager,
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
) : BaseCoroutinePresenter<ExtensionDetailsController>() {
    val extension = extensionManager.installedExtensionsFlow.value.find { it.pkgName == pkgName }

    override fun onCreate() {
        super.onCreate()
        bindToUninstalledExtension()
    }

    private fun bindToUninstalledExtension() {
        extensionManager.installedExtensionsFlow
            .drop(1)
            .onEach { extensions ->
                if (extensions.none { it.pkgName == pkgName }) {
                    presenterScope.launchUI { view?.onExtensionUninstalled() }
                }
            }.launchIn(presenterScope)
    }

    fun uninstallExtension() {
        val extension = extension ?: return
        extensionManager.uninstallExtension(extension.pkgName)
    }

    fun toggleAllSources(enable: Boolean) {
        val sources = extension?.sources ?: return
        val sourceIds = sources.map { it.id.toString() }.toSet()
        val currentHidden = preferences.hiddenSources().get()
        val updatedHidden =
            if (enable) {
                currentHidden - sourceIds
            } else {
                currentHidden + sourceIds
            }
        preferences.hiddenSources().set(updatedHidden)
    }
}
