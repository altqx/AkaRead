package app.akaread.ui.source

import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.di.AppGraph

/**
 * Adapter that holds the catalogue cards.
 *
 * @param controller instance of [BrowseController].
 */
class SourceAdapter(
    val controller: BrowseController,
) : FlexibleAdapter<IFlexible<*>>(null, controller, true) {
    init {
        setDisplayHeadersAtStartUp(true)
    }

    val sourceListener: SourceListener = controller

    val enabledLanguages = AppGraph.get().preferencesHelper.enabledLanguages().get()

    val extensionManager = controller.presenter.extensionManager

    override fun onItemSwiped(
        position: Int,
        direction: Int,
    ) {
        super.onItemSwiped(position, direction)
        controller.hideCatalogue(position)
    }

    interface SourceListener {
        fun onPinClick(position: Int)

        fun onLatestClick(position: Int)
    }
}
