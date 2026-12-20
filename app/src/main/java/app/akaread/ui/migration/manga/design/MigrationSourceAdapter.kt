package app.akaread.ui.migration.manga.design

import android.os.Bundle
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import eu.davidea.flexibleadapter.FlexibleAdapter
import app.akaread.extension.ExtensionManager
import app.akaread.source.SourceManager

class MigrationSourceAdapter(
    var items: List<MigrationSourceItem>,
    controllerPre: PreMigrationController,
) : FlexibleAdapter<MigrationSourceItem>(
        items,
        controllerPre,
        true,
    ) {
    val extensionManager: ExtensionManager = AppGraph.get().extensionManager
    val enabledLanguages = AppGraph.get().preferencesHelper.enabledLanguages().get()

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putParcelableArrayList(
            SELECTED_SOURCES_KEY,
            ArrayList(
                currentItems.map {
                    it.asParcelable()
                },
            ),
        )
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        val sourceManager: SourceManager by fromAppGraph { it.sourceManager }
        savedInstanceState
            .getParcelableArrayList<MigrationSourceItem.ParcelableSI>(
                SELECTED_SOURCES_KEY,
            )?.let {
                updateDataSet(it.map { MigrationSourceItem.fromParcelable(sourceManager, it) })
            }

        super.onRestoreInstanceState(savedInstanceState)
    }

    fun updateItems() {
        items = currentItems
    }

    companion object {
        private const val SELECTED_SOURCES_KEY = "selected_sources"
    }
}
