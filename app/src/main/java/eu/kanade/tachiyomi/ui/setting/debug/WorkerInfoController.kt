package eu.kanade.tachiyomi.ui.setting.debug

import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.controller.BaseCoroutineController
import eu.kanade.tachiyomi.ui.more.stats.compose.ComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.createComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.setOwnersFrom
import eu.kanade.tachiyomi.ui.setting.debug.compose.WorkerInfoScreen
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.launchUI
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.copyToClipboard
import eu.kanade.tachiyomi.util.view.fullAppBarHeight
import eu.kanade.tachiyomi.util.view.requestApplyInsetsWhenAttached

class WorkerInfoController : BaseCoroutineController<ComposeViewBinding, WorkerInfoPresenter>() {
    companion object {
        const val title = "Worker info"
    }

    override var presenter = WorkerInfoPresenter()

    private var enqueuedText by mutableStateOf("")
    private var finishedText by mutableStateOf("")
    private var runningText by mutableStateOf("")
    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)

    override fun getTitle() = title

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        setupWindowInsets()
        viewScope.launchUI {
            presenter.enqueued.collect { enqueuedText = it }
        }
        viewScope.launchUI {
            presenter.finished.collect { finishedText = it }
        }
        viewScope.launchUI {
            presenter.running.collect { runningText = it }
        }
        binding.composeView.setContent {
            val density = LocalDensity.current
            AppComposeTheme {
                WorkerInfoScreen(
                    enqueued = enqueuedText,
                    finished = finishedText,
                    running = runningText,
                    contentPadding =
                        PaddingValues(
                            top = with(density) { topPaddingPx.toDp() },
                            bottom = with(density) { bottomPaddingPx.toDp() },
                        ),
                )
            }
        }
    }

    private fun setupWindowInsets() {
        val composeView = binding.composeView
        ViewCompat.setOnApplyWindowInsetsListener(composeView) { _, insets ->
            val systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topPaddingPx = systemInsets.top + (fullAppBarHeight ?: 0)
            bottomPaddingPx = systemInsets.bottom
            insets
        }
        composeView.requestApplyInsetsWhenAttached()
        activityBinding?.appBar?.doOnLayout { composeView.requestApplyInsets() }
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.sub_debug_info, menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_copy ->
                copyToClipboard(
                    "${presenter.enqueued.value}\n${presenter.finished.value}\n${presenter.running.value}",
                    "Backup file schema",
                    true,
                )
        }
        return super.onOptionsItemSelected(item)
    }
}
