package app.akaread.ui.setting.debug

import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import app.akaread.R
import app.akaread.data.backup.models.Backup
import app.akaread.ui.base.controller.BaseController
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.base.controller.compose.ComposeViewBinding
import app.akaread.ui.base.controller.compose.createComposeViewBinding
import app.akaread.ui.base.controller.compose.setOwnersFrom
import app.akaread.ui.setting.debug.compose.BackupSchemaScreen
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.view.copyToClipboard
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
