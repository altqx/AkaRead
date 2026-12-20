package app.akaread.widget

import android.content.Context
import android.util.AttributeSet
import androidx.core.widget.NestedScrollView
import androidx.viewbinding.ViewBinding
import app.akaread.data.preference.PreferencesHelper
import app.akaread.ui.library.LibraryController
import app.akaread.ui.reader.ReaderActivity
import app.akaread.ui.recents.RecentsController
import app.akaread.util.view.RecyclerWindowInsetsListener
import uy.kohesive.injekt.injectLazy

abstract class BaseTabbedScrollView<VB : ViewBinding>
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : NestedScrollView(context, attrs) {
        lateinit var binding: VB
            private set

        init {
            clipToPadding = false
        }

        internal val preferences by injectLazy<PreferencesHelper>()

        abstract fun initGeneralPreferences()

        abstract fun inflateBinding(): VB

        override fun onFinishInflate() {
            super.onFinishInflate()
            binding = inflateBinding()
            setOnApplyWindowInsetsListener(RecyclerWindowInsetsListener)
            initGeneralPreferences()
        }
    }

abstract class BaseRecentsDisplayView<VB : ViewBinding>
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : BaseTabbedScrollView<VB>(context, attrs) {
        var controller: RecentsController? = null
    }

abstract class BaseLibraryDisplayView<VB : ViewBinding>
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : BaseTabbedScrollView<VB>(context, attrs) {
        var controller: LibraryController? = null
    }

abstract class BaseReaderSettingsView<VB : ViewBinding>
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : BaseTabbedScrollView<VB>(context, attrs) {
        lateinit var activity: ReaderActivity
    }
