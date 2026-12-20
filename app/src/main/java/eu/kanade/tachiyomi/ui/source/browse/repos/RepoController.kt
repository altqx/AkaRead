package eu.kanade.tachiyomi.ui.source.browse.repos

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.browse.rememberShellScrollConnection
import eu.kanade.tachiyomi.ui.base.SmallToolbarInterface
import eu.kanade.tachiyomi.ui.base.controller.BaseController
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.main.compose.mainShellState
import eu.kanade.tachiyomi.ui.main.compose.recordAppBarScrollProgress
import eu.kanade.tachiyomi.ui.main.compose.recordBottomBarHiddenProgress
import eu.kanade.tachiyomi.ui.main.compose.rememberShellContentPadding
import eu.kanade.tachiyomi.ui.source.browse.repos.compose.ComposeViewBinding
import eu.kanade.tachiyomi.ui.source.browse.repos.compose.RepoItemUi
import eu.kanade.tachiyomi.ui.source.browse.repos.compose.RepoScreen
import eu.kanade.tachiyomi.ui.source.browse.repos.compose.createComposeViewBinding
import eu.kanade.tachiyomi.ui.source.browse.repos.compose.setOwnersFrom
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.isOnline
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.copyToClipboard
import eu.kanade.tachiyomi.util.view.fullAppBarHeight
import eu.kanade.tachiyomi.util.view.requestApplyInsetsWhenAttached
import eu.kanade.tachiyomi.util.view.snack

class RepoController(
    bundle: Bundle? = null,
) : BaseController<ComposeViewBinding>(bundle),
    FlexibleAdapter.OnItemClickListener,
    SmallToolbarInterface,
    RepoAdapter.RepoItemListener {
    constructor(repoUrl: String) : this(
        Bundle().apply {
            putString(REPO_URL, repoUrl)
        },
    )

    private var pendingRepoUrl: String? = bundle?.getString(REPO_URL)

    private var repoItems by mutableStateOf<List<RepoItemUi>>(emptyList())
    private var editingRepo by mutableStateOf<String?>(null)
    private var loadingRepo by mutableStateOf<String?>(null)
    private var isRefreshing by mutableStateOf(false)
    private var createPrefill by mutableStateOf<String?>(null)
    private var pendingDeleteItem by mutableStateOf<RepoItemUi?>(null)
    private var deletedItem: RepoItemUi? = null
    private var deletedIndex = -1
    private var snack: Snackbar? = null
    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)

    private val presenter = RepoPresenter(this)

    override fun getTitle(): String? = resources?.getString(R.string.extension_repos)

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        setupWindowInsets()
        binding.composeView.setContent {
            AppComposeTheme {
                val shellState = mainShellState
                val contentPadding = rememberShellContentPadding(shellState)
                val scrollConnection =
                    rememberShellScrollConnection(
                        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
                        setAppBarProgress = ::recordAppBarScrollProgress,
                        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
                        setBottomBarProgress = ::recordBottomBarHiddenProgress,
                    )
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    RepoScreen(
                        repos = repoItems,
                        editingRepo = editingRepo,
                        loadingRepo = loadingRepo,
                        isRefreshing = isRefreshing,
                        createPrefill = createPrefill,
                        pendingDeleteItem = pendingDeleteItem,
                        contentPadding = contentPadding,
                        nestedScrollConnection = scrollConnection,
                        onStartEditing = ::startEditing,
                        onCancelEditing = {
                            editingRepo = null
                            createPrefill = null
                        },
                        onSubmitEditing = ::submitRepoEdit,
                        onWebsiteClick = ::openWebsite,
                        onDiscordClick = ::openDiscord,
                        onCopyClick = ::copyRepoUrl,
                        onDeleteRequest = ::onItemDelete,
                        onDeleteConfirm = ::confirmPendingDeletion,
                        onDeleteDismiss = { pendingDeleteItem = null },
                    )
                }
            }
        }
        presenter.getRepos()
    }

    private fun setupWindowInsets() {
        val composeView = binding.composeView
        ViewCompat.setOnApplyWindowInsetsListener(composeView) { _, insets ->
            val systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topPaddingPx = systemInsets.top + (fullAppBarHeight ?: 0)
            bottomPaddingPx =
                insets
                    .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
                    .bottom
            insets
        }
        composeView.requestApplyInsetsWhenAttached()
        activityBinding?.appBar?.doOnLayout { composeView.requestApplyInsets() }
    }

    override fun onDestroyView(view: View) {
        snack?.dismiss()
        view.clearFocus()
        confirmDelete()
        snack = null
        super.onDestroyView(view)
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.extension_repos, menu)
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        super.onPrepareOptionsMenu(menu)
        menu.findItem(R.id.action_refresh)?.isEnabled = !isRefreshing
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_refresh -> {
                refreshRepos()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    override fun handleBack(): Boolean {
        view?.clearFocus()
        confirmDelete()
        return super.handleBack()
    }

    fun updateRepos() {
        repoItems =
            presenter.getReposWithCreate().map { item ->
                val isCreate = item.repo == RepoPresenter.CREATE_REPO_ITEM
                RepoItemUi(
                    repo = item.repo,
                    title =
                        if (isCreate) {
                            ""
                        } else {
                            item.metadata?.name?.takeIf { it.isNotBlank() } ?: item.repo
                        },
                    metadataName = item.metadata?.name,
                    discordUrl = item.metadata?.discordUrl,
                    iconUrl = item.metadata?.iconUrl,
                    badgeLabel = item.metadata?.badgeLabel?.takeIf { it.isNotBlank() },
                    isCreate = isCreate,
                )
            }
        loadingRepo = null

        val url = pendingRepoUrl
        if (url != null) {
            pendingRepoUrl = null
            createPrefill = url
            editingRepo = RepoPresenter.CREATE_REPO_ITEM
        } else {
            createPrefill = null
            editingRepo = null
        }
    }

    private fun startEditing(item: RepoItemUi) {
        editingRepo = item.repo
        if (!item.isCreate) {
            createPrefill = null
        }
    }

    private fun submitRepoEdit(
        item: RepoItemUi,
        newName: String,
    ): Boolean {
        if (loadingRepo == item.repo) return false
        if (newName.isBlank()) {
            activity?.toast(R.string.repo_cannot_be_blank)
            return false
        }
        if (!presenter.isValidRepoFormat(newName)) {
            onRepoInvalidNameError()
            return false
        }

        val oldRepo = item.repo.takeIf { it != RepoPresenter.CREATE_REPO_ITEM }
        loadingRepo = item.repo
        presenter.createOrRenameRepo(oldRepo, newName) { success ->
            loadingRepo = null
            if (success) {
                editingRepo = null
                createPrefill = null
                updateRepos()
            }
        }
        return true
    }

    private fun openWebsite(item: RepoItemUi) {
        val repoUrl = presenter.getRepoUrl(item.repo)
        if (isNotOnline()) return

        if (repoUrl.isBlank()) {
            activity?.toast(R.string.url_not_set_click_again)
        } else {
            activity?.openInBrowser(repoUrl.toUri())
        }
    }

    private fun openDiscord(item: RepoItemUi) {
        val discordUrl = presenter.getDiscordUrl(item.repo) ?: return
        if (isNotOnline()) return

        activity?.openInBrowser(discordUrl.toUri())
    }

    private fun copyRepoUrl(item: RepoItemUi) {
        copyToClipboard(item.repo, resources?.getString(R.string.extension_repo_url), false)
    }

    private fun refreshRepos() {
        if (isRefreshing || isNotOnline()) return
        isRefreshing = true
        activity?.invalidateOptionsMenu()
        presenter.refreshRepos {
            isRefreshing = false
            activity?.invalidateOptionsMenu()
            updateRepos()
        }
    }

    private fun isNotOnline(showSnackbar: Boolean = true): Boolean {
        if (activity == null || !activity!!.isOnline()) {
            if (showSnackbar) view?.snack(R.string.no_network_connection)
            return true
        }
        return false
    }

    override fun onItemClick(
        view: View?,
        position: Int,
    ): Boolean {
        repoItems.getOrNull(position)?.let { startEditing(it) }
        return true
    }

    override fun onLogoClick(position: Int) {
        repoItems.getOrNull(position)?.let { openWebsite(it) }
    }

    override fun onDiscordClick(position: Int) {
        repoItems.getOrNull(position)?.let { openDiscord(it) }
    }

    override fun onRepoRename(
        position: Int,
        newName: String,
    ) {
        repoItems.getOrNull(position)?.let { submitRepoEdit(it, newName) }
    }

    override fun onItemDelete(position: Int) {
        repoItems.getOrNull(position)?.let { onItemDelete(it) }
    }

    private fun onItemDelete(item: RepoItemUi) {
        pendingDeleteItem = item
    }

    private fun confirmPendingDeletion() {
        val item = pendingDeleteItem ?: return
        pendingDeleteItem = null
        deleteRepo(item)
    }

    private fun deleteRepo(item: RepoItemUi) {
        confirmDelete()
        val index = repoItems.indexOfFirst { it.repo == item.repo }
        if (index < 0) return
        deletedItem = item
        deletedIndex = index
        if (editingRepo == item.repo) {
            editingRepo = null
        }
        if (item.isCreate) {
            createPrefill = null
        }
        repoItems = repoItems.toMutableList().apply { removeAt(index) }
        snack =
            view?.snack(R.string.snack_repo_deleted, Snackbar.LENGTH_INDEFINITE) {
                var undoing = false
                setAction(R.string.undo) {
                    restoreDeletedItem()
                    undoing = true
                }
                addCallback(
                    object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                        override fun onDismissed(
                            transientBottomBar: Snackbar?,
                            event: Int,
                        ) {
                            super.onDismissed(transientBottomBar, event)
                            if (!undoing) confirmDelete()
                        }
                    },
                )
            }
        (activity as? MainActivity)?.setUndoSnackBar(snack)
    }

    private fun restoreDeletedItem() {
        val item = deletedItem ?: return
        val index = deletedIndex.coerceIn(0, repoItems.size)
        deletedItem = null
        deletedIndex = -1
        repoItems = repoItems.toMutableList().apply { add(index, item) }
    }

    fun confirmDelete() {
        val item =
            deletedItem ?: run {
                snack = null
                return
            }
        deletedItem = null
        deletedIndex = -1
        snack = null
        presenter.deleteRepo(item.repo)
    }

    fun onRepoExistsError() {
        activity?.toast(R.string.error_repo_exists)
    }

    fun onRepoInvalidNameError() {
        activity?.toast(R.string.invalid_repo_name)
    }

    fun onRepoUnreachableError() {
        activity?.toast(R.string.error_repo_unreachable)
    }

    companion object {
        const val REPO_URL = "repo_url"
    }
}
