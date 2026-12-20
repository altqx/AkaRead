package eu.kanade.tachiyomi.appwidget

import app.akaread.appwidget.UpdatesGridCoverScreenGlanceReceiver as AkaUpdatesGridCoverScreenGlanceReceiver
import app.akaread.appwidget.UpdatesGridGlanceReceiver as AkaUpdatesGridGlanceReceiver

// Preserves 0.0.3 home-screen widget component names across in-place upgrade
class UpdatesGridGlanceReceiver : AkaUpdatesGridGlanceReceiver()

class UpdatesGridCoverScreenGlanceReceiver : AkaUpdatesGridCoverScreenGlanceReceiver()
