package app.akaread.ui.extension.details

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.preference.DialogPreference
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.RecyclerView
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import com.google.android.material.snackbar.Snackbar
import app.akaread.R
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.preference.SharedPreferencesDataStore
import app.akaread.data.preference.minusAssign
import app.akaread.data.preference.plusAssign
import app.akaread.extension.model.Extension
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.nameBasedOnEnabledLanguages
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.source.preferenceKey
import eu.kanade.tachiyomi.source.sourcePreferences
import app.akaread.ui.base.controller.BaseCoroutineController
import app.akaread.ui.base.controller.compose.ComposeViewBinding
import app.akaread.ui.extension.details.compose.ExtensionDetailsHeader
import app.akaread.ui.extension.details.compose.ExtensionDetailsHeaderUiState
import app.akaread.ui.extension.details.compose.ExtensionDetailsScreen
import app.akaread.ui.base.controller.compose.createComposeViewBinding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.akaread.core.preferences.NetworkPreferences
import app.akaread.network.SourceUrlOverrideRegistry
import app.akaread.network.SourceUrlOverrideValidator
import app.akaread.network.proxy.ProxyCredentialStore
import app.akaread.network.proxy.ProxyRuleResolver
import app.akaread.network.proxy.SourceProxyMode
import app.akaread.network.proxy.SourceProxyOverride
import app.akaread.network.proxy.WebViewProxyBridge
import app.akaread.ui.base.controller.compose.setOwnersFrom
import app.akaread.ui.extension.getApplicationIcon
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.setting.DSL
import app.akaread.ui.setting.compose.advancedsettings.SourceProxyConfigDialog
import app.akaread.ui.setting.defaultValue
import app.akaread.ui.setting.iconRes
import app.akaread.ui.setting.iconTint
import app.akaread.ui.setting.onChange
import app.akaread.ui.webview.WebViewActivity
import app.akaread.ui.webview.compose.CookieInspectorDialog
import app.akaread.ui.webview.compose.candidateCookieUrls
import app.akaread.ui.webview.compose.primaryCookieUrl
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.LocaleHelper
import app.akaread.util.system.getResourceColor
import app.akaread.util.system.toast
import app.akaread.util.view.activityBinding
import app.akaread.util.view.copyToClipboard
import app.akaread.util.view.fullAppBarHeight
import app.akaread.util.view.openInBrowser
import app.akaread.util.view.requestApplyInsetsWhenAttached
import app.akaread.util.view.scrollViewWith
import app.akaread.util.view.snack
import app.akaread.widget.LinearLayoutManagerAccurateOffset
import app.akaread.widget.AkaTextInputEditText.Companion.setIncognito
import app.akaread.widget.preference.EditTextResetPreference
import app.akaread.widget.preference.ListMatPreference
import app.akaread.widget.preference.MultiListMatPreference
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import okhttp3.HttpUrl.Companion.toHttpUrl
import timber.log.Timber

@SuppressLint("RestrictedApi")
class ExtensionDetailsController(
    bundle: Bundle? = null,
) : BaseCoroutineController<ComposeViewBinding, ExtensionDetailsPresenter>(bundle),
    PreferenceManager.OnDisplayPreferenceDialogListener,
    DialogPreference.TargetFragment {
    private var lastOpenPreferencePosition: Int? = null

    private var preferenceScreen: PreferenceScreen? = null

    private var prefsRecyclerView: RecyclerView? = null

    private var headerState by mutableStateOf<ExtensionDetailsHeaderUiState?>(null)
    private var extensionMissing by mutableStateOf(false)
    private var showHeader by mutableStateOf(false)
    private var showUninstallDialog by mutableStateOf(false)
    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)
    private var webViewSource: HttpSource? = null
    private var baseUrlOverrideTarget by mutableStateOf<HttpSource?>(null)
    private var proxyOverrideTarget by mutableStateOf<HttpSource?>(null)
    private var cookieInspectorTarget by mutableStateOf<HttpSource?>(null)
    private val baseUrlPrefRefs = mutableMapOf<Long, Preference>()
    private val proxyPrefRefs = mutableMapOf<Long, Preference>()

    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper
    private val network: NetworkHelper by fromAppGraph { it.networkHelper }
    private val networkPreferences: NetworkPreferences by fromAppGraph { it.networkPreferences }
    private val sourceUrlOverrideRegistry: SourceUrlOverrideRegistry by fromAppGraph { it.sourceUrlOverrideRegistry }
    private val proxyRuleResolver: ProxyRuleResolver by fromAppGraph { it.proxyRuleResolver }
    private val proxyCredentialStore: ProxyCredentialStore by fromAppGraph { it.proxyCredentialStore }
    private val webViewProxyBridge: WebViewProxyBridge by fromAppGraph { it.webViewProxyBridge }
    private val sourceId = args.getLong(SOURCE_ID_KEY)

    init {
        setHasOptionsMenu(true)
    }

    constructor(pkgName: String) : this(
        Bundle().apply {
            putString(PKGNAME_KEY, pkgName)
        },
    )

    constructor(pkgName: String, sourceId: Long) : this(
        Bundle().apply {
            putString(PKGNAME_KEY, pkgName)
            putLong(SOURCE_ID_KEY, sourceId)
        },
    )

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override val presenter = ExtensionDetailsPresenter(args.getString(PKGNAME_KEY).orEmpty())

    override fun getTitle(): String? {
        val enabledLanguages by lazy { preferences.enabledLanguages().get() }
        val singleSource =
            if (sourceId != 0L) presenter.extension?.sources?.find { it.id == sourceId } else null
        return singleSource?.nameBasedOnEnabledLanguages(enabledLanguages) ?: resources?.getString(R.string.extension_info)
    }

    @SuppressLint("PrivateResource")
    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        setupWindowInsets()

        val extension = presenter.extension
        if (extension == null) {
            prefsRecyclerView =
                RecyclerView(view.context).apply {
                    clipToPadding = false
                }
            headerState = null
            extensionMissing = true
            showHeader = false
            webViewSource = null
            setComposeContent()
            return
        }
        extensionMissing = false

        val context = view.context

        val themedContext = getPreferenceThemeContext() ?: context
        val manager = PreferenceManager(themedContext)
        val dataStore =
            SharedPreferencesDataStore(
                context.getSharedPreferences(extension.getPreferenceKey(), Context.MODE_PRIVATE),
            )
        manager.preferenceDataStore = dataStore
        manager.onDisplayPreferenceDialogListener = this
        val screen = manager.createPreferenceScreen(themedContext)
        preferenceScreen = screen

        addIncognitoPreference(screen, extension.pkgName)

        val multiSource = extension.sources.size > 1
        val isMultiLangSingleSource =
            multiSource &&
                extension.sources
                    .map { it.name }
                    .distinct()
                    .size == 1
        val languages = preferences.enabledLanguages().get()

        val singleSource =
            if (sourceId != 0L) extension.sources.find { it.id == sourceId } else null
        if (singleSource != null) {
            addPreferencesForSource(
                screen,
                singleSource,
                multiSource,
                isMultiLangSingleSource,
                false,
            )
        } else {
            for (source in extension.sources.sortedByDescending { it.isLangEnabled(languages) }) {
                addPreferencesForSource(screen, source, multiSource, isMultiLangSingleSource)
            }
        }

        manager.setPreferences(screen)

        webViewSource =
            extension.sources
                .filterIsInstance<HttpSource>()
                .firstOrNull { it.getHomeUrl().ifBlank { it.baseUrl }.isNotBlank() }
        showHeader = singleSource == null
        headerState =
            ExtensionDetailsHeaderUiState(
                name = extension.name,
                pkgName = extension.pkgName,
                versionName = extension.versionName,
                versionCode = extension.versionCode,
                libVersion = extension.libVersion,
                repoUrl = extension.repoUrl,
                langDisplayName = LocaleHelper.getSourceDisplayName(extension.lang, context),
                isNsfw = extension.isNsfw,
                contentWarning = extension.contentWarning,
                isObsolete = extension.isObsolete,
                isShared = extension.isShared,
                icon = extension.icon ?: extension.getApplicationIcon(context) ?: getFallbackIcon(context),
                showWebViewButton = webViewSource != null,
            )

        val concatAdapterConfig =
            ConcatAdapter.Config
                .Builder()
                .setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS)
                .build()
        screen.setShouldUseGeneratedIds(true)
        val headerAdapter =
            headerState?.takeIf { showHeader }?.let { state ->
                ExtensionHeaderAdapter(
                    state = state,
                    onHeaderClick = ::copyExtensionDebugInfo,
                    onUninstallClick = ::onUninstallClick,
                    onAppInfoClick = ::openAppInfo,
                    onWebViewClick = ::openWebView,
                )
            }
        val concatAdapter =
            if (headerAdapter != null) {
                ConcatAdapter(concatAdapterConfig, headerAdapter, PreferenceGroupAdapter(screen))
            } else {
                ConcatAdapter(concatAdapterConfig, PreferenceGroupAdapter(screen))
            }
        val recycler =
            RecyclerView(themedContext).apply {
                clipToPadding = false
                layoutManager = LinearLayoutManagerAccurateOffset(context)
                adapter = concatAdapter
                addItemDecoration(ExtensionSettingsDividerItemDecoration(context))
            }
        prefsRecyclerView = recycler
        scrollViewWith(recycler, customPadding = true)

        setComposeContent()
    }

    private fun setComposeContent() {
        val recyclerView =
            prefsRecyclerView ?: RecyclerView(binding.composeView.context)
                .apply {
                    clipToPadding = false
                }.also { prefsRecyclerView = it }
        binding.composeView.setContent {
            AppComposeTheme {
                val contentPadding = rememberShellContentPadding(mainShellState)
                ExtensionDetailsScreen(
                    headerState = headerState,
                    extensionMissing = extensionMissing,
                    showUninstallDialog = showUninstallDialog,
                    prefsView = recyclerView,
                    contentPadding = contentPadding,
                    onUninstallConfirm = ::onUninstallConfirm,
                    onUninstallDismiss = { showUninstallDialog = false },
                )

                val urlTarget = baseUrlOverrideTarget
                if (urlTarget != null) {
                    var urlInput by remember(urlTarget.id) {
                        mutableStateOf(sourceUrlOverrideRegistry.overrideForSource(urlTarget.id).orEmpty())
                    }
                    val trimmed = urlInput.trim()
                    val isValid = trimmed.isEmpty() || SourceUrlOverrideValidator.parseAndNormalize(trimmed) != null
                    AlertDialog(
                        onDismissRequest = { baseUrlOverrideTarget = null },
                        shape = RoundedCornerShape(28.dp),
                        title = { Text(stringResource(R.string.net_source_base_url_title)) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(R.string.net_source_base_url_summary, urlTarget.baseUrl),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedTextField(
                                    value = urlInput,
                                    onValueChange = { urlInput = it },
                                    placeholder = { Text(stringResource(R.string.net_source_base_url_hint)) },
                                    isError = !isValid,
                                    supportingText =
                                        if (!isValid) {
                                            { Text(stringResource(R.string.net_source_base_url_invalid)) }
                                        } else {
                                            null
                                        },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        },
                        confirmButton = {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    onClick = {
                                        saveSourceBaseUrlOverride(urlTarget, "")
                                        baseUrlOverrideTarget = null
                                    },
                                ) {
                                    Text(stringResource(R.string.reset))
                                }
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { baseUrlOverrideTarget = null }) {
                                    Text(stringResource(android.R.string.cancel))
                                }
                                Button(
                                    enabled = isValid,
                                    onClick = {
                                        saveSourceBaseUrlOverride(urlTarget, trimmed)
                                        baseUrlOverrideTarget = null
                                    },
                                ) {
                                    Text(stringResource(android.R.string.ok))
                                }
                            }
                        },
                    )
                }

                val proxyTarget = proxyOverrideTarget
                if (proxyTarget != null) {
                    val existing = proxyRuleResolver.overrideForSource(proxyTarget.id)
                    val credId = ProxyRuleResolver.sourceCredentialId(proxyTarget.id)
                    SourceProxyConfigDialog(
                        sourceName = proxyTarget.toString(),
                        initialMode = existing.mode,
                        initialEndpoint = existing.endpoint,
                        initialCredentials = proxyCredentialStore.get(credId),
                        onDismiss = { proxyOverrideTarget = null },
                        onSave = { mode, endpoint, creds ->
                            saveSourceProxyOverride(proxyTarget, mode, endpoint, creds)
                        },
                    )
                }

                val cookieTarget = cookieInspectorTarget
                if (cookieTarget != null) {
                    val effective = sourceUrlOverrideRegistry.overrideForSource(cookieTarget.id)
                    CookieInspectorDialog(
                        title = cookieTarget.toString(),
                        targetUrls =
                            candidateCookieUrls(
                                baseUrl = cookieTarget.baseUrl,
                                homeUrl = runCatching { cookieTarget.getHomeUrl() }.getOrNull(),
                                effectiveUrl = effective,
                            ),
                        requiredSourceUrl = primaryCookieUrl(effective, cookieTarget.baseUrl),
                        onDismiss = { cookieInspectorTarget = null },
                    )
                }
            }
        }
    }

    private class ExtensionHeaderAdapter(
        private val state: ExtensionDetailsHeaderUiState,
        private val onHeaderClick: () -> Unit,
        private val onUninstallClick: () -> Unit,
        private val onAppInfoClick: () -> Unit,
        private val onWebViewClick: () -> Unit,
    ) : RecyclerView.Adapter<ExtensionHeaderAdapter.ViewHolder>() {
        init {
            setHasStableIds(true)
        }

        override fun getItemId(position: Int): Long = 1L

        override fun getItemCount(): Int = 1

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int,
        ): ViewHolder {
            val composeView =
                ComposeView(parent.context).apply {
                    layoutParams =
                        RecyclerView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        )
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                }
            return ViewHolder(composeView)
        }

        override fun onBindViewHolder(
            holder: ViewHolder,
            position: Int,
        ) {
            holder.composeView.setContent {
                AppComposeTheme {
                    ExtensionDetailsHeader(
                        state = state,
                        onUninstallClick = onUninstallClick,
                        onAppInfoClick = onAppInfoClick,
                        onWebViewClick = onWebViewClick,
                        onHeaderClick = onHeaderClick,
                    )
                }
            }
        }

        class ViewHolder(
            val composeView: ComposeView,
        ) : RecyclerView.ViewHolder(composeView)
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

    private fun getFallbackIcon(context: Context) =
        try {
            context.packageManager.getApplicationIcon(context.packageName)
        } catch (e: Exception) {
            null
        }

    private fun onUninstallClick() {
        val extension = presenter.extension ?: return
        if (extension.isShared) {
            presenter.uninstallExtension()
        } else {
            showUninstallDialog = true
        }
    }

    private fun onUninstallConfirm() {
        showUninstallDialog = false
        presenter.uninstallExtension()
    }

    private fun openAppInfo() {
        val context = activity ?: return
        val intent =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", presenter.pkgName, null)
            }
        runCatching { context.startActivity(intent) }
            .onFailure { Timber.w(it, "Failed to open app details settings for %s", presenter.pkgName) }
    }

    private fun openWebView() {
        val source = webViewSource ?: return
        val context = activity ?: return
        context.startActivity(
            WebViewActivity.newIntent(
                context,
                source.getHomeUrl().ifBlank { source.baseUrl },
                source.id,
                source.name,
            ),
        )
    }

    override fun onDestroyView(view: View) {
        preferenceScreen = null
        prefsRecyclerView = null
        super.onDestroyView(view)
    }

    fun onExtensionUninstalled() {
        if (isAttached) {
            router.popController(this)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        lastOpenPreferencePosition?.let { outState.putInt(LASTOPENPREFERENCE_KEY, it) }
        super.onSaveInstanceState(outState)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        lastOpenPreferencePosition = savedInstanceState.get(LASTOPENPREFERENCE_KEY) as? Int
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.extension_details, menu)
        menu.findItem(R.id.action_open_repo)?.isVisible = presenter.extension?.repoUrl != null
        val showBulkToggle = sourceId == 0L && (presenter.extension?.sources?.size ?: 0) > 1
        menu.findItem(R.id.action_enable_all)?.isVisible = showBulkToggle
        menu.findItem(R.id.action_disable_all)?.isVisible = showBulkToggle
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_open_repo -> openRepo()
            R.id.action_enable_all -> presenter.toggleAllSources(true)
            R.id.action_disable_all -> presenter.toggleAllSources(false)
            R.id.action_clear_cookies -> clearCookies()
        }
        return super.onOptionsItemSelected(item)
    }

    private fun copyExtensionDebugInfo() {
        val extension = presenter.extension ?: return
        val debugInfo =
            buildString {
                appendLine("Extension name: ${extension.name} (lang: ${extension.lang}; package: ${extension.pkgName})")
                appendLine(
                    "Extension version: ${extension.versionName} (lib: ${extension.libVersion}; version code: ${extension.versionCode})",
                )
                appendLine("Content warning: ${extension.contentWarning}")
                appendLine("NSFW: ${extension.isNsfw}")
                appendLine("Update available: ${extension.hasUpdate}")
                appendLine("Orphaned: ${extension.isObsolete}")
                append("Shared: ${extension.isShared}")
                extension.repoUrl?.let { repoUrl ->
                    append("\nRepository: $repoUrl")
                }
            }
        copyToClipboard(
            content = debugInfo,
            label = resources?.getString(R.string.extension_debug_info),
            useToast = true,
        )
    }

    private fun clearCookies() {
        val urls =
            presenter.extension
                ?.sources
                ?.filterIsInstance<HttpSource>()
                ?.flatMap { listOf(it.baseUrl, it.getHomeUrl()) }
                ?.filter { it.isNotEmpty() }
                ?.distinct()
                .orEmpty()

        val cleared =
            urls.sumOf {
                try {
                    network.cookieJar.remove(it.toHttpUrl())
                } catch (e: Exception) {
                    Timber.e(e, "Failed to clear cookies for $it")
                    0
                }
            }

        Timber.d("Cleared $cleared cookies for: ${urls.joinToString()}")
        val context = view?.context ?: return
        binding.composeView.snack(context.getString(R.string.cookies_cleared))
    }

    private fun openRepo() {
        val regex = """https://(?:raw.githubusercontent.com|github.com)/(.+?)/(.+?)/.+""".toRegex()
        val url =
            regex
                .find(presenter.extension?.repoUrl.orEmpty())
                ?.let {
                    val (user, repo) = it.destructured
                    "https://github.com/$user/$repo"
                }
                ?: presenter.extension?.repoUrl ?: return
        openInBrowser(url)
    }

    private fun createUrl(
        url: String,
        pkgName: String,
        pkgFactory: String?,
        path: String = "",
    ): String =
        if (!pkgFactory.isNullOrEmpty()) {
            when (path.isEmpty()) {
                true -> "$url/multisrc/src/main/java/eu/kanade/tachiyomi/multisrc/$pkgFactory"
                else -> "$url/multisrc/overrides/$pkgFactory/" + (pkgName.split(".").lastOrNull() ?: "") + path
            }
        } else {
            url + "/src/" + pkgName.replace(".", "/") + path
        }

    /**
     * Adds a switch to pause reading history/tracking for every source in this extension,
     * mirroring the global incognito toggle but scoped to just this package.
     */
    private fun addIncognitoPreference(
        screen: PreferenceScreen,
        pkgName: String,
    ) {
        val context = screen.context
        screen.addThenConfigureSwitch {
            key = "${pkgName}_incognito"
            title = context.getString(R.string.incognito_mode)
            summary = context.getString(R.string.pref_incognito_mode_extension_summary)
            isIconSpaceReserved = true
            iconRes = R.drawable.ic_incognito_circle_24dp
            iconTint = context.getResourceColor(R.attr.colorPrimary)
            isPersistent = false
            isChecked = pkgName in preferences.incognitoExtensions().get()

            onChange { newValue ->
                val enable = newValue as Boolean
                if (enable) {
                    preferences.incognitoExtensions() += pkgName
                } else {
                    preferences.incognitoExtensions() -= pkgName
                }
                true
            }
        }
    }

    /**
     * Like [app.akaread.ui.setting.switchPreference], but adds the switch to the
     * screen *before* configuring it, instead of after.
     *
     * This screen's [PreferenceManager] has a manager-level [androidx.preference.PreferenceDataStore]
     * (see [onViewCreated]), and androidx's `Preference.dispatchSetInitialValue()` always reads
     * through that store at attach time regardless of `isPersistent` - which otherwise stomps
     * on an `isChecked` set before [PreferenceScreen.addPreference], causing the switch to
     * flash its default state before flipping to the real one on every open. Adding first means
     * that attach-time read happens while the key is still unset (a no-op), so the real value
     * set afterward is never overwritten.
     */
    private inline fun PreferenceScreen.addThenConfigureSwitch(block: (@DSL SwitchPreferenceCompat).() -> Unit): SwitchPreferenceCompat =
        SwitchPreferenceCompat(context)
            .apply {
                isIconSpaceReserved = false
                isSingleLineTitle = false
            }.also { addPreference(it) }
            .apply(block)

    private fun addPreferencesForSource(
        screen: PreferenceScreen,
        source: Source,
        isMultiSource: Boolean,
        isMultiLangSingleSource: Boolean,
        showSwitch: Boolean = true,
    ) {
        val context = screen.context

        val prefs = mutableListOf<Preference>()
        if (showSwitch) {
            val block: (@DSL SwitchPreferenceCompat).() -> Unit = {
                key = source.preferenceKey() + "_enabled"
                title =
                    when {
                        isMultiSource && !isMultiLangSingleSource -> source.toString()
                        else -> LocaleHelper.getSourceDisplayName(source.lang, context)
                    }
                isPersistent = false
                isChecked = source.isEnabled()

                onChange { newValue ->
                    if (source.isLangEnabled()) {
                        val checked = newValue as Boolean
                        toggleSource(source, checked)
                        prefs.forEach { setPreferenceTreeVisibility(it, checked) }
                        true
                    } else {
                        binding.composeView.snack(
                            context.getString(
                                R.string._must_be_enabled_first,
                                title,
                            ),
                            Snackbar.LENGTH_LONG,
                        ) {
                            setAction(R.string.enable) {
                                preferences.enabledLanguages() += source.lang
                                isChecked = true
                                toggleSource(source, true)
                                prefs.forEach { setPreferenceTreeVisibility(it, true) }
                            }
                        }
                        false
                    }
                }

                // React to enable/disable all changes
                preferences
                    .hiddenSources()
                    .asFlow()
                    .onEach {
                        val enabled = source.isEnabled()
                        isChecked = enabled
                        prefs.forEach { setPreferenceTreeVisibility(it, enabled) }
                    }.launchIn(viewScope)
            }

            screen.addThenConfigureSwitch(block)
        }
        if (source is ConfigurableSource) {
            val dataStore = SharedPreferencesDataStore(source.sourcePreferences())
            val screenManager =
                screen.preferenceManager
                    ?: PreferenceManager(context).apply {
                        onDisplayPreferenceDialogListener = this@ExtensionDetailsController
                    }
            val previousDataStore = screenManager.preferenceDataStore
            val previousPrefsName = screenManager.sharedPreferencesName
            // Share screen's PreferenceManager so nested PreferenceGroup children draw unique stable IDs from one sequence.
            screenManager.sharedPreferencesName = source.preferenceKey()
            screenManager.preferenceDataStore = dataStore
            val newScreen = screenManager.createPreferenceScreen(context)
            val setupSucceeded =
                try {
                    source.setupPreferenceScreen(newScreen)
                    true
                } catch (e: VirtualMachineError) {
                    if (e is StackOverflowError) {
                        Timber.e(e, "Failed to setup preference screen for source %s (%d)", source.name, source.id)
                        false
                    } else {
                        throw e
                    }
                } catch (t: Throwable) {
                    Timber.e(t, "Failed to setup preference screen for source %s (%d)", source.name, source.id)
                    false
                } finally {
                    screenManager.preferenceDataStore = previousDataStore
                    screenManager.sharedPreferencesName = previousPrefsName
                }
            if (!setupSucceeded) {
                return
            }

            val sourceEnabled = source.isEnabled()
            while (newScreen.preferenceCount != 0) {
                val pref = newScreen.getPreference(0)
                configureSourcePreferenceTree(
                    pref = pref,
                    source = source,
                    dataStore = dataStore,
                    isVisible = sourceEnabled,
                    isTopLevel = true,
                )
                prefs.add(pref)
                newScreen.removePreference(pref)
                screen.addPreference(pref)
            }
        }
        if (source is HttpSource) {
            val sourceEnabled = source.isEnabled()
            val baseUrlPref =
                Preference(context).apply {
                    key = "${source.preferenceKey()}_net_base_url"
                    title = context.getString(R.string.net_source_base_url_title)
                    summary = formatBaseUrlSummary(context, source)
                    isPersistent = false
                    isIconSpaceReserved = true
                    isVisible = sourceEnabled
                    setOnPreferenceClickListener {
                        baseUrlOverrideTarget = source
                        true
                    }
                }
            baseUrlPrefRefs[source.id] = baseUrlPref
            prefs.add(baseUrlPref)
            screen.addPreference(baseUrlPref)

            val proxyPref =
                Preference(context).apply {
                    key = "${source.preferenceKey()}_net_proxy"
                    title = context.getString(R.string.net_source_proxy_title)
                    summary = formatSourceProxySummary(context, source.id)
                    isPersistent = false
                    isIconSpaceReserved = true
                    isVisible = sourceEnabled
                    setOnPreferenceClickListener {
                        proxyOverrideTarget = source
                        true
                    }
                }
            proxyPrefRefs[source.id] = proxyPref
            prefs.add(proxyPref)
            screen.addPreference(proxyPref)

            val cookiePref =
                Preference(context).apply {
                    key = "${source.preferenceKey()}_net_cookies"
                    title = context.getString(R.string.net_cookies_title)
                    summary = context.getString(R.string.net_cookies_summary)
                    isPersistent = false
                    isIconSpaceReserved = true
                    isVisible = sourceEnabled
                    setOnPreferenceClickListener {
                        cookieInspectorTarget = source
                        true
                    }
                }
            prefs.add(cookiePref)
            screen.addPreference(cookiePref)
        }
    }

    private fun formatBaseUrlSummary(
        context: Context,
        source: HttpSource,
    ): String =
        sourceUrlOverrideRegistry.overrideForSource(source.id)
            ?: context.getString(R.string.net_source_base_url_summary, source.baseUrl)

    private fun formatSourceProxySummary(
        context: Context,
        sourceId: Long,
    ): String {
        val override = proxyRuleResolver.overrideForSource(sourceId)
        return when (override.mode) {
            SourceProxyMode.INHERIT_GLOBAL -> context.getString(R.string.net_proxy_type_inherit)
            SourceProxyMode.DIRECT -> context.getString(R.string.net_proxy_type_direct)
            SourceProxyMode.CUSTOM -> {
                val ep = override.endpoint
                if (ep != null && ep.isActive) {
                    "${ep.type.name} ${ep.host}:${ep.port}"
                } else {
                    context.getString(R.string.net_proxy_type_inherit)
                }
            }
        }
    }

    private fun saveSourceBaseUrlOverride(
        source: HttpSource,
        rawUrl: String,
    ) {
        val current = sourceUrlOverrideRegistry.decodeOverrides(networkPreferences.sourceBaseUrlOverrides().get()).toMutableMap()
        if (rawUrl.isBlank()) {
            current.remove(source.id)
        } else {
            val normalized = SourceUrlOverrideValidator.normalizeString(rawUrl) ?: return
            current[source.id] = normalized
        }
        val encoded = sourceUrlOverrideRegistry.encodeOverrides(current)
        if (encoded.isEmpty()) {
            networkPreferences.sourceBaseUrlOverrides().delete()
        } else {
            networkPreferences.sourceBaseUrlOverrides().set(encoded)
        }
        sourceUrlOverrideRegistry.updateOverrides(current)
        activity?.let { ctx ->
            baseUrlPrefRefs[source.id]?.summary = formatBaseUrlSummary(ctx, source)
        }
    }

    private fun saveSourceProxyOverride(
        source: HttpSource,
        mode: SourceProxyMode,
        endpoint: app.akaread.network.proxy.ProxyEndpoint?,
        credentials: app.akaread.network.proxy.ProxyCredentials?,
    ): Boolean {
        val credId = ProxyRuleResolver.sourceCredentialId(source.id)
        val finalEndpoint =
            if (mode == SourceProxyMode.CUSTOM && endpoint != null && endpoint.isActive) {
                val assignedCredId =
                    if (credentials != null && credentials.isPresent) {
                        if (!proxyCredentialStore.put(credId, credentials)) {
                            activity?.toast(R.string.net_proxy_keystore_error)
                            return false
                        }
                        credId
                    } else {
                        proxyCredentialStore.remove(credId)
                        null
                    }
                endpoint.copy(credentialId = assignedCredId)
            } else {
                proxyCredentialStore.remove(credId)
                null
            }
        val current = proxyRuleResolver.decodeSourceOverrides(networkPreferences.proxySourceOverrides().get()).toMutableMap()
        if (mode == SourceProxyMode.INHERIT_GLOBAL) {
            current.remove(source.id)
        } else {
            current[source.id] = SourceProxyOverride(mode = mode, endpoint = finalEndpoint)
        }
        val encoded = proxyRuleResolver.encodeSourceOverrides(current)
        if (encoded.isEmpty()) {
            networkPreferences.proxySourceOverrides().delete()
        } else {
            networkPreferences.proxySourceOverrides().set(encoded)
        }
        proxyRuleResolver.updateSourceOverrides(current)
        webViewProxyBridge.syncWithConfig()
        activity?.let { ctx ->
            proxyPrefRefs[source.id]?.summary = formatSourceProxySummary(ctx, source.id)
        }
        return true
    }

    private fun configureSourcePreferenceTree(
        pref: Preference,
        source: Source,
        dataStore: SharedPreferencesDataStore,
        isVisible: Boolean,
        isTopLevel: Boolean,
    ) {
        pref.isIconSpaceReserved = true
        pref.fragment = "source_${source.id}"
        if (isTopLevel) {
            pref.order = Int.MAX_VALUE
        }
        pref.preferenceDataStore = dataStore
        pref.isVisible = isVisible

        if (pref is EditTextPreference) {
            val existingListener = getExistingOnBindEditTextListener(pref)
            pref.setOnBindEditTextListener { editText ->
                existingListener?.onBindEditText(editText)
                editText.setIncognito(viewScope) { source.id }
            }
        }

        if (pref is PreferenceGroup) {
            for (i in 0 until pref.preferenceCount) {
                configureSourcePreferenceTree(
                    pref = pref.getPreference(i),
                    source = source,
                    dataStore = dataStore,
                    isVisible = isVisible,
                    isTopLevel = false,
                )
            }
        }
    }

    private fun setPreferenceTreeVisibility(
        pref: Preference,
        visible: Boolean,
    ) {
        pref.isVisible = visible
        if (pref is PreferenceGroup) {
            for (i in 0 until pref.preferenceCount) {
                setPreferenceTreeVisibility(pref.getPreference(i), visible)
            }
        }
    }

    private fun getExistingOnBindEditTextListener(
        pref: EditTextPreference,
    ): EditTextPreference.OnBindEditTextListener? =
        runCatching {
            editTextListenerMethod.invoke(pref) as? EditTextPreference.OnBindEditTextListener
        }.getOrNull()

    private fun flattenPreferences(group: PreferenceGroup): List<Preference> {
        val result = mutableListOf<Preference>()
        fun collect(parent: PreferenceGroup) {
            for (i in 0 until parent.preferenceCount) {
                val child = parent.getPreference(i)
                result.add(child)
                if (child is PreferenceGroup) {
                    collect(child)
                }
            }
        }
        collect(group)
        return result
    }

    private fun toggleSource(
        source: Source,
        enable: Boolean,
    ) {
        if (enable) {
            preferences.hiddenSources() -= source.id.toString()
        } else {
            preferences.hiddenSources() += source.id.toString()
        }
    }

    private fun getPreferenceThemeContext(): Context? {
        val currentActivity = activity ?: return null
        val tv = TypedValue()
        currentActivity.theme.resolveAttribute(R.attr.preferenceTheme, tv, true)
        return ContextThemeWrapper(currentActivity, tv.resourceId)
    }

    override fun onDisplayPreferenceDialog(preference: Preference) {
        if (!isAttached) return

        val rootScreen = preferenceScreen ?: return
        val flatIndex = flattenPreferences(rootScreen).indexOfFirst { it === preference }
        lastOpenPreferencePosition = flatIndex.takeIf { it >= 0 }

        val context = preferences.context
        val dialogContext = activity ?: context
        val matPref =
            when (preference) {
                is EditTextPreference ->
                    EditTextResetPreference(activity, dialogContext).apply {
                        isPersistent = false
                        defaultValue = preference.text
                        dialogSummary = preference.dialogMessage
                        onBindEditTextListener = getExistingOnBindEditTextListener(preference)
                        onChange {
                            if (preference.callChangeListener(it)) {
                                preference.text = it as? String
                                true
                            } else {
                                false
                            }
                        }
                    }

                is ListPreference -> {
                    val rawEntries = preference.entries?.map { it.toString() }.orEmpty()
                    val rawEntryValues = preference.entryValues?.map { it.toString() }.orEmpty()
                    val count = minOf(rawEntries.size, rawEntryValues.size)
                    ListMatPreference(activity, dialogContext).apply {
                        isPersistent = false
                        defaultValue = preference.value
                        entries = rawEntries.take(count)
                        entryValues = rawEntryValues.take(count)
                        onChange {
                            if (preference.callChangeListener(it)) {
                                preference.value = it as? String
                                true
                            } else {
                                false
                            }
                        }
                    }
                }

                is MultiSelectListPreference -> {
                    val rawEntries = preference.entries?.map { it.toString() }.orEmpty()
                    val rawEntryValues = preference.entryValues?.map { it.toString() }.orEmpty()
                    val count = minOf(rawEntries.size, rawEntryValues.size)
                    MultiListMatPreference(activity, dialogContext).apply {
                        isPersistent = false
                        defaultValue = preference.values
                        entries = rawEntries.take(count)
                        entryValues = rawEntryValues.take(count)
                        onChange { newValue ->
                            if (newValue is Set<*> && preference.callChangeListener(newValue)) {
                                preference.values = newValue.map { it.toString() }.toSet()
                                true
                            } else {
                                false
                            }
                        }
                    }
                }

                else -> {
                    Timber.w("Unsupported dialog preference type: %s", preference::class.java.name)
                    return
                }
            }
        matPref
            .apply {
                key = preference.key
                preferenceDataStore = preference.preferenceDataStore
                title = (preference as? DialogPreference)?.dialogTitle ?: preference.title
            }.performClick()
    }

    private fun Source.isEnabled(): Boolean = id.toString() !in preferences.hiddenSources().get() && isLangEnabled()

    private fun Source.isLangEnabled(langs: Set<String>? = null): Boolean = lang in (langs ?: preferences.enabledLanguages().get())

    private fun Extension.getPreferenceKey(): String = "extension_$pkgName"

    @Suppress("UNCHECKED_CAST")
    override fun <T : Preference> findPreference(key: CharSequence): T? {
        val screen = preferenceScreen ?: return null
        val flat = flattenPreferences(screen)
        val position = lastOpenPreferencePosition
        if (position != null && position in flat.indices) {
            return flat[position] as? T
        }
        return screen.findPreference(key)
    }

    private companion object {
        const val PKGNAME_KEY = "pkg_name"
        const val SOURCE_ID_KEY = "source_id"
        const val LASTOPENPREFERENCE_KEY = "last_open_preference"
        private const val URL_EXTENSION_BLOB =
            "https://github.com/mihonapp/mihon/blob/main"
        private const val URL_EXTENSION_COMMITS =
            "https://github.com/mihonapp/mihon/commits/main"

        // androidx.preference.EditTextPreference.getOnBindEditTextListener() is package-private.
        private val editTextListenerMethod by lazy {
            EditTextPreference::class.java
                .getDeclaredMethod("getOnBindEditTextListener")
                .apply { isAccessible = true }
        }
    }
}
