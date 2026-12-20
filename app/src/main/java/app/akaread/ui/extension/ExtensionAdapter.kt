package app.akaread.ui.extension

import android.widget.TextView
import app.akaread.di.fromAppGraph
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.util.ExtensionInstaller
import app.akaread.ui.extension.ExtensionAdapter.OnButtonClickListener

/**
 * Adapter that holds the catalogue cards.
 *
 * @param listener instance of [OnButtonClickListener].
 */
class ExtensionAdapter(
    val listener: OnButtonClickListener,
) : FlexibleAdapter<IFlexible<*>>(null, listener, true) {
    val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }

    var installedSortOrder = preferences.installedExtensionsOrder().get()
    var installPrivately = preferences.extensionInstaller().get() == ExtensionInstaller.PRIVATE

    init {
        setDisplayHeadersAtStartUp(true)
    }

    /**
     * Listener for browse item clicks.
     */
    val buttonClickListener: OnButtonClickListener = listener

    interface OnButtonClickListener {
        fun onButtonClick(position: Int)

        fun onCancelClick(position: Int)

        fun onWebViewClick(position: Int)

        fun onUpdateAllClicked(position: Int)

        fun onExtSortClicked(
            view: TextView,
            position: Int,
        )
    }
}
