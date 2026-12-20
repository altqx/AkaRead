package eu.kanade.tachiyomi.ui.setting.debug

import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.ui.base.controller.BaseController
import eu.kanade.tachiyomi.ui.main.compose.mainShellState
import eu.kanade.tachiyomi.ui.main.compose.rememberShellContentPadding
import eu.kanade.tachiyomi.ui.more.stats.compose.ComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.createComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.setOwnersFrom
import eu.kanade.tachiyomi.ui.setting.debug.compose.BackupSchemaScreen
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.view.copyToClipboard
import kotlinx.serialization.protobuf.schema.ProtoBufSchemaGenerator

class BackupSchemaController : BaseController<ComposeViewBinding>() {
    companion object {
        const val title = "Backup file schema"
    }

    private val schema = ProtoBufSchemaGenerator.generateSchemaText(Backup.serializer().descriptor)

    override fun getTitle() = title

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        binding.composeView.setContent {
            val contentPadding =
                rememberShellContentPadding(
                    shellState = mainShellState,
                    includeTop = true,
                    includeBottom = true,
                )
            AppComposeTheme {
                BackupSchemaScreen(
                    schema = schema,
                    contentPadding = contentPadding,
                )
            }
        }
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
