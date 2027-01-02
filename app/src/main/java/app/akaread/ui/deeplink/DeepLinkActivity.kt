package app.akaread.ui.deeplink

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Manga
import app.akaread.data.sync.CloudSyncCoordinator
import app.akaread.data.sync.CloudSyncJob
import app.akaread.di.fromAppGraph
import app.akaread.presentation.core.components.LoadingScreen
import app.akaread.source.SourceManager
import app.akaread.ui.base.activity.BaseThemedActivity
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.SearchActivity
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.reader.ReaderActivity
import app.akaread.util.chapter.syncChaptersWithSource
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.isInNightMode
import app.akaread.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DeepLinkActivity : BaseThemedActivity() {
    private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }
    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }

    private val resolver by lazy {
        DeepLinkResolver(
            sourcesProvider = { sourceManager.getAll() },
            networkToLocalManga = { sManga, sourceId ->
                val existing = db.getManga(sManga.url, sourceId).executeAsBlocking()
                if (existing != null) {
                    existing.id
                } else {
                    val newManga = Manga.create(sManga.url, sManga.title, sourceId)
                    newManga.copyFrom(sManga)
                    db.insertManga(newManga).executeAsBlocking().insertedId()
                }
            },
            findChapterIdByUrl = { chapterUrl, mangaId ->
                db.getChapter(chapterUrl, mangaId).executeAsBlocking()?.id
            },
            syncChaptersForManga = { mangaId, _, source ->
                val manga = db.getManga(mangaId).executeAsBlocking() ?: return@DeepLinkResolver
                val chapters = source.getChapterList(manga)
                syncChaptersWithSource(db, chapters, manga, source)
            },
        )
    }

    private var uiState by mutableStateOf<DeepLinkUiState>(DeepLinkUiState.Loading)
    private var resolveJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val composeView =
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(this@DeepLinkActivity)
                setViewTreeViewModelStoreOwner(this@DeepLinkActivity)
                setViewTreeSavedStateRegistryOwner(this@DeepLinkActivity)
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
            }
        setContentView(composeView)
        val lightBars = !isInNightMode()
        WindowInsetsControllerCompat(window, composeView).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }

        composeView.setContent {
            AppComposeTheme {
                DeepLinkScreen(
                    state = uiState,
                    onSearchGlobally = ::openGlobalSearch,
                    onClose = ::finish,
                )
            }
        }

        resolveIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        resolveIntent(intent)
    }

    private fun resolveIntent(intent: Intent?) {
        resolveJob?.cancel()
        val dataUri = intent?.data
        if (isGoogleDriveOAuthRedirect(dataUri)) {
            handleGoogleDriveOAuthRedirect(dataUri!!)
            return
        }
        val rawText =
            when (intent?.action) {
                Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                Intent.ACTION_VIEW -> intent.dataString
                else -> intent?.dataString ?: intent?.getStringExtra(Intent.EXTRA_TEXT)
            }
        uiState = DeepLinkUiState.Loading
        resolveJob =
            lifecycleScope.launch(Dispatchers.IO) {
                if (!sourceManager.isLoaded) {
                    sourceManager.awaitLoaded()
                }
                val result = resolver.resolve(rawText)
                withContext(Dispatchers.Main) {
                    handleResult(result)
                }
            }
    }

    private fun isGoogleDriveOAuthRedirect(uri: Uri?): Boolean {
        if (uri == null) return false
        if (!uri.scheme.equals(GOOGLE_DRIVE_OAUTH_SCHEME, ignoreCase = true)) return false
        val host = uri.host.orEmpty()
        val path = uri.path.orEmpty()
        return host.equals(GOOGLE_DRIVE_OAUTH_SEGMENT, ignoreCase = true) ||
            path == "/$GOOGLE_DRIVE_OAUTH_SEGMENT" ||
            path.startsWith("/$GOOGLE_DRIVE_OAUTH_SEGMENT/")
    }

    private fun handleGoogleDriveOAuthRedirect(uri: Uri) {
        val error = uri.getQueryParameter("error")?.trim()
        if (!error.isNullOrBlank()) {
            toast("Google Drive authorization cancelled: $error", Toast.LENGTH_LONG)
            finish()
            return
        }
        val code = uri.getQueryParameter("code")?.trim()
        if (code.isNullOrBlank()) {
            toast("Google Drive authorization failed: missing code", Toast.LENGTH_LONG)
            finish()
            return
        }
        val state = uri.getQueryParameter("state")?.trim()
        val fallbackRedirect =
            uri
                .buildUpon()
                .clearQuery()
                .fragment(null)
                .build()
                .toString()
                .ifBlank { CloudSyncCoordinator.DEFAULT_GOOGLE_DRIVE_REDIRECT_URI }

        uiState = DeepLinkUiState.Loading
        resolveJob =
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        CloudSyncCoordinator
                            .fromAppGraph(applicationContext)
                            .completeGoogleDriveAuthFromRedirect(
                                authorizationCode = code,
                                returnedState = state,
                                fallbackRedirectUri = fallbackRedirect,
                            )
                    }
                    CloudSyncJob.setupTask(applicationContext)
                    toast("Google Drive connected")
                    finish()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast(e.message ?: "Google Drive authorization failed", Toast.LENGTH_LONG)
                    finish()
                }
            }
    }

    private fun handleResult(result: DeepLinkResult) {
        when (result) {
            is DeepLinkResult.Manga -> {
                val targetIntent =
                    if (result.chapterId != null) {
                        ReaderActivity.newIntent(this, result.mangaId, result.chapterId)
                    } else {
                        Intent(this, MainActivity::class.java).apply {
                            action = MainActivity.SHORTCUT_MANGA
                            putExtra(MangaDetailsController.MANGA_EXTRA, result.mangaId)
                            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                startActivity(targetIntent)
                finish()
            }
            is DeepLinkResult.NoResults -> {
                uiState = DeepLinkUiState.NoResults(result.query)
            }
            DeepLinkResult.Invalid -> {
                uiState = DeepLinkUiState.Invalid
            }
        }
    }

    private fun openGlobalSearch(query: String) {
        val searchIntent =
            Intent(this, SearchActivity::class.java).apply {
                action = MainActivity.INTENT_SEARCH
                putExtra(MainActivity.INTENT_SEARCH_QUERY, query)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        startActivity(searchIntent)
        finish()
    }

    private companion object {
        private const val GOOGLE_DRIVE_OAUTH_SCHEME = "app.akaread"
        private const val GOOGLE_DRIVE_OAUTH_SEGMENT = "oauth2redirect"
    }
}

private sealed interface DeepLinkUiState {
    data object Loading : DeepLinkUiState

    data class NoResults(
        val query: String,
    ) : DeepLinkUiState

    data object Invalid : DeepLinkUiState
}

@Composable
private fun DeepLinkScreen(
    state: DeepLinkUiState,
    onSearchGlobally: (String) -> Unit,
    onClose: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.open_in_akaread),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close_24dp),
                            contentDescription = stringResource(R.string.close),
                        )
                    }
                },
                windowInsets =
                    WindowInsets.systemBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surface,
                    ),
            )
        },
    ) { contentPadding ->
        when (state) {
            DeepLinkUiState.Loading -> {
                LoadingScreen(Modifier.padding(contentPadding))
            }
            is DeepLinkUiState.NoResults -> {
                DeepLinkMessageScreen(
                    title = stringResource(R.string.no_results_found),
                    subtitle = stringResource(R.string.deep_link_not_found_subtitle, state.query),
                    modifier = Modifier.padding(contentPadding),
                    primaryActionLabel = stringResource(R.string.label_global_search),
                    onPrimaryAction = { onSearchGlobally(state.query) },
                    closeLabel = stringResource(R.string.close),
                    onClose = onClose,
                )
            }
            DeepLinkUiState.Invalid -> {
                DeepLinkMessageScreen(
                    title = stringResource(R.string.deep_link_invalid_title),
                    subtitle = stringResource(R.string.deep_link_invalid_subtitle),
                    modifier = Modifier.padding(contentPadding),
                    primaryActionLabel = null,
                    onPrimaryAction = null,
                    closeLabel = stringResource(R.string.close),
                    onClose = onClose,
                )
            }
        }
    }
}

@Composable
private fun DeepLinkMessageScreen(
    title: String,
    subtitle: String,
    primaryActionLabel: String?,
    onPrimaryAction: (() -> Unit)?,
    closeLabel: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.LinkOff,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(24.dp))
        if (primaryActionLabel != null && onPrimaryAction != null) {
            Button(onClick = onPrimaryAction) {
                Text(text = primaryActionLabel)
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
        OutlinedButton(onClick = onClose) {
            Text(text = closeLabel)
        }
    }
}
