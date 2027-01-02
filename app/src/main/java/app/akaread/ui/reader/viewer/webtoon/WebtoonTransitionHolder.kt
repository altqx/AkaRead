package app.akaread.ui.reader.viewer.webtoon

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.view.isNotEmpty
import androidx.core.view.isVisible
import app.akaread.R
import app.akaread.ui.reader.model.ChapterTransition
import app.akaread.ui.reader.model.ReaderChapter
import app.akaread.ui.reader.viewer.ReaderTransitionView
import app.akaread.util.system.dpToPx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Holder of the webtoon viewer that contains a chapter transition.
 */
class WebtoonTransitionHolder(
    val layout: LinearLayout,
    viewer: WebtoonViewer,
) : WebtoonBaseHolder(layout, viewer) {
    private var scope: CoroutineScope? = null
    private var stateJob: Job? = null
    private var transition: ChapterTransition? = null

    private val transitionView = ReaderTransitionView(context)

    /**
     * View container of the current status of the transition page. Child views will be added
     * dynamically.
     */
    private var pagesContainer =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }

    init {
        layout.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        layout.orientation = LinearLayout.VERTICAL
        layout.gravity = Gravity.CENTER

        val paddingVertical = 128.dpToPx
        val paddingHorizontal = 32.dpToPx
        layout.setPadding(paddingHorizontal, paddingVertical, paddingHorizontal, paddingVertical)

        val childMargins = 16.dpToPx
        val childParams =
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                setMargins(0, childMargins, 0, childMargins)
            }

        transitionView.setTextColors(Color.WHITE)
        layout.addView(transitionView)
        layout.addView(pagesContainer, childParams)
        layout.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    val currentTransition = transition ?: return
                    if (stateJob?.isActive != true) {
                        currentTransition.to?.let { observeStatus(it, currentTransition) }
                    }
                }

                override fun onViewDetachedFromWindow(v: View) {
                    cancelScope()
                }
            },
        )
    }

    private fun ensureScope(): CoroutineScope = scope ?: MainScope().also { scope = it }

    private fun cancelScope() {
        scope?.cancel()
        scope = null
        stateJob = null
    }

    /**
     * Binds the given [transition] with this view holder, subscribing to its state.
     */
    fun bind(transition: ChapterTransition) {
        this.transition = transition
        stateJob?.cancel()
        stateJob = null
        transitionView.bind(transition, viewer.downloadManager, viewer.activity.viewModel.manga)

        transition.to?.let { observeStatus(it, transition) }
    }

    /**
     * Called when the view is recycled and being added to the view pool.
     */
    override fun recycle() {
        transition = null
        cancelScope()
    }

    /**
     * Observes the status of the page list of the next/previous chapter. Whenever there's a new
     * state, the pages container is cleaned up before setting the new state.
     */
    private fun observeStatus(
        chapter: ReaderChapter,
        transition: ChapterTransition,
    ) {
        stateJob?.cancel()
        stateJob =
            ensureScope().launch {
                chapter.stateFlow
                    .collectLatest { state ->
                        pagesContainer.removeAllViews()
                        when (state) {
                            is ReaderChapter.State.Loading -> setLoading()
                            is ReaderChapter.State.Error -> setError(state.error, transition)
                            is ReaderChapter.State.Wait, is ReaderChapter.State.Loaded -> {
                                // No additional view is added
                            }
                        }
                        pagesContainer.isVisible = pagesContainer.isNotEmpty()
                    }
            }
    }

    /**
     * Sets the loading state on the pages container.
     */
    private fun setLoading() {
        val progress = ProgressBar(context, null, android.R.attr.progressBarStyle)

        val textView =
            AppCompatTextView(context).apply {
                wrapContent()
                setText(R.string.loading_pages)
            }

        pagesContainer.addView(progress)
        pagesContainer.addView(textView)
    }

    /**
     * Sets the loaded state on the pages container.
     */
    private fun setLoaded() {
        // No additional view is added
    }

    /**
     * Sets the error state on the pages container.
     */
    private fun setError(
        error: Throwable,
        transition: ChapterTransition,
    ) {
        val textView =
            AppCompatTextView(context).apply {
                wrapContent()
                text = context.getString(R.string.failed_to_load_pages_, error.message)
            }

        val retryBtn =
            AppCompatButton(context).apply {
                wrapContent()
                setText(R.string.retry)
                setOnClickListener {
                    val toChapter = transition.to
                    if (toChapter != null) {
                        viewer.activity.requestPreloadChapter(toChapter)
                    }
                }
            }

        pagesContainer.addView(textView)
        pagesContainer.addView(retryBtn)
    }
}
