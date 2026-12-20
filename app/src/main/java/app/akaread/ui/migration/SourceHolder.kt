package app.akaread.ui.migration

import android.view.View
import androidx.core.text.buildSpannedString
import androidx.core.text.color
import app.akaread.R
import app.akaread.databinding.MigrationCardItemBinding
import app.akaread.source.icon
import app.akaread.ui.base.holder.BaseFlexibleViewHolder
import app.akaread.util.lang.withColor
import app.akaread.util.system.LocaleHelper
import app.akaread.util.system.getResourceColor
import java.util.Locale

class SourceHolder(
    view: View,
    val adapter: SourceAdapter,
) : BaseFlexibleViewHolder(view, adapter) {
    private val binding = MigrationCardItemBinding.bind(view)

    init {
        binding.migrationAll.setOnClickListener {
            adapter.allClickListener.onAllClick(flexibleAdapterPosition)
        }
    }

    fun bind(item: SourceItem) {
        val source = item.source

        // Set source name
        val sourceName = source.name.replaceFirstChar { it.titlecase(Locale.getDefault()) } + " (${item.numberOfItems})"
        binding.title.text = sourceName
        binding.lang.text =
            when {
                item.isUninstalled ->
                    itemView.context
                        .getString(R.string.source_not_installed)
                        .withColor(itemView.context.getResourceColor(R.attr.colorError))
                item.isObsolete ->
                    buildSpannedString {
                        append(LocaleHelper.getSourceDisplayName(source.lang, itemView.context))
                        append("  ")
                        color(itemView.context.getResourceColor(R.attr.colorError)) {
                            append(itemView.context.getString(R.string.orphaned).uppercase())
                        }
                    }
                else -> LocaleHelper.getSourceDisplayName(source.lang, itemView.context)
            }

        // Set circle letter image.
        itemView.post {
            binding.sourceImage.setImageDrawable(source.icon())
        }
    }
}
