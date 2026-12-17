package eu.kanade.tachiyomi.ui.setting.debug

import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.ui.base.controller.BaseController
import eu.kanade.tachiyomi.ui.more.stats.compose.ComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.createComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.setOwnersFrom
import eu.kanade.tachiyomi.ui.setting.debug.compose.BackupSchemaScreen
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.copyToClipboard
import eu.kanade.tachiyomi.util.view.fullAppBarHeight
import eu.kanade.tachiyomi.util.view.requestApplyInsetsWhenAttached
import kotlinx.serialization.protobuf.schema.ProtoBufSchemaGenerator

class BackupSchemaController : BaseController<ComposeViewBinding>() {
    companion object {
        const val title = "Backup file schema"
    }

    private val schema = ProtoBufSchemaGenerator.generateSchemaText(Backup.serializer().descriptor)
    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)

    override fun getTitle() = title

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        setupWindowInsets()
        binding.composeView.setContent {
            val density = LocalDensity.current
            AppComposeTheme {
                BackupSchemaScreen(
                    schema = schema,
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
            R.id.action_copy -> copyToClipboard(schema, "Backup file schema", true)
        }
        return super.onOptionsItemSelected(item)
    }
}
