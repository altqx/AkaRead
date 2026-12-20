package app.akaread.ui.source.browse.repos

import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import app.akaread.extension.ExtensionManager
import app.akaread.extension.api.ExtensionApi
import app.akaread.ui.base.presenter.BaseCoroutinePresenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * Presenter of [RepoController]. Used to manage the repos for the extensions.
 */
class RepoPresenter(
    private val controller: RepoController,
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
    private val extensionManager: ExtensionManager = AppGraph.get().extensionManager,
) : BaseCoroutinePresenter<RepoController>() {
    /**
     * List containing repos, keyed by their literal index URL (whatever the user entered or a
     * repo.json pointer resolved to) - no filename or path pattern is assumed.
     */
    private var repos: Set<String>
        get() =
            preferences
                .extensionRepos()
                .get()
                .sorted()
                .toSet()
        set(value) = preferences.extensionRepos().set(value)

    /**
     * Called when the presenter is created.
     */
    fun getRepos() {
        presenterScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                controller.updateRepos()
            }
        }
    }

    fun getReposWithCreate(): List<RepoItem> {
        val metadataByUrl = preferences.extensionRepoMetadata().get()
        return (listOf(CREATE_REPO_ITEM) + repos).map { repo ->
            RepoItem(repo, if (repo == CREATE_REPO_ITEM) null else metadataByUrl[repo])
        }
    }

    fun getRepoUrl(repo: String): String {
        val website = preferences.extensionRepoMetadata().get()[repo]?.website
        if (!website.isNullOrBlank()) return website

        return githubRepoRegex
            .find(repo)
            ?.let {
                val (user, repoName) = it.destructured
                "https://github.com/$user/$repoName"
            } ?: repo
    }

    fun getDiscordUrl(repo: String): String? = preferences.extensionRepoMetadata().get()[repo]?.discordUrl

    /**
     * Returns true if the URL is at least shaped like a URL. Deliberately doesn't require any
     * particular filename or path pattern - a repo's index can be served from anywhere, and
     * the real validation happens in [createOrRenameRepo] by actually fetching it. This is
     * just a fast, offline check to catch obvious typos before bothering the network.
     */
    fun isValidRepoFormat(name: String): Boolean = name.matches(repoRegex)

    /**
     * Validates a repo over the network and, if reachable, adds it (or renames [oldRepo] to
     * it). Mirrors mihon's add flow: the repo is only saved once the fetch succeeds, so a
     * bad URL never ends up in the list.
     *
     * @param oldRepo The repo being renamed, or null when creating a new one.
     * @param newName The new repo URL.
     * @param onResult Called on the main thread with whether the repo was saved.
     */
    fun createOrRenameRepo(
        oldRepo: String?,
        newName: String,
        onResult: (success: Boolean) -> Unit,
    ) {
        if (oldRepo != null && oldRepo.equals(newName, true)) {
            onResult(true)
            return
        }

        if (repoExists(newName)) {
            controller.onRepoExistsError()
            onResult(false)
            return
        }

        presenterScope.launch(Dispatchers.IO) {
            try {
                val resolvedUrl = ExtensionApi().validateRepo(newName)
                if ((oldRepo == null || !oldRepo.equals(resolvedUrl, true)) && repoExists(resolvedUrl)) {
                    withContext(Dispatchers.Main) {
                        controller.onRepoExistsError()
                        onResult(false)
                    }
                    return@launch
                }
                oldRepo?.takeIf { !it.equals(resolvedUrl, true) }?.let {
                    repos -= it
                    preferences.extensionRepoMetadata().set(preferences.extensionRepoMetadata().get() - it)
                }
                repos += resolvedUrl
                withContext(Dispatchers.Main) { onResult(true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    controller.onRepoUnreachableError()
                    onResult(false)
                }
            }
        }
    }

    fun refreshRepos(onFinished: () -> Unit) {
        presenterScope.launch(Dispatchers.IO) {
            try {
                if (repos.isNotEmpty()) {
                    extensionManager.findAvailableExtensions()
                }
            } finally {
                withContext(Dispatchers.Main) { onFinished() }
            }
        }
    }

    /**
     * Deletes the repo from the database.
     *
     * @param repo The repo to delete.
     */
    fun deleteRepo(repo: String?) {
        val safeRepo = repo ?: return
        repos -= safeRepo
        preferences.extensionRepoMetadata().set(preferences.extensionRepoMetadata().get() - safeRepo)
        controller.updateRepos()
    }

    /**
     * Returns true if a repo with the given name already exists.
     */
    private fun repoExists(name: String): Boolean = repos.any { it.equals(name, true) }

    companion object {
        private val repoRegex = """^https://\S+$""".toRegex()
        private val githubRepoRegex = """https://(?:raw.githubusercontent.com|github.com)/(.+?)/(.+?)/.+""".toRegex()
        const val CREATE_REPO_ITEM = "create_repo"
    }
}
