package app.akaread.widget

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MenuItem
import android.widget.FrameLayout
import androidx.appcompat.view.menu.MenuBuilder
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.content.withStyledAttributes
import androidx.core.graphics.ColorUtils
import androidx.core.view.forEach
import androidx.core.view.get
import androidx.core.view.size
import app.akaread.R
import app.akaread.databinding.MaterialSpinnerViewBinding
import app.akaread.util.lang.tintText
import app.akaread.util.system.getResourceColor

class MaterialSpinnerView(
    context: Context,
    attrs: AttributeSet?,
) : FrameLayout(context, attrs) {
    private var entries = emptyList<String>()
    var selectedPosition = 0
        private set
    private var popup: PopupMenu? = null
    var title: CharSequence
        get() {
            return binding.titleView.text
        }
        set(value) {
            binding.titleView.text = value
        }

    private val blendedAccent =
        ColorUtils.blendARGB(
            context.getResourceColor(R.attr.colorPrimary),
            context.getResourceColor(R.attr.colorOnBackground),
            0.5f,
        )

    var onItemSelectedListener: ((Int) -> Unit)? = null
        set(value) {
            field = value
            if (value != null) {
                popup = makeSettingsPopup()
                setOnTouchListener(popup?.dragToOpenListener)
                setOnClickListener {
                    popup?.show()
                }
            }
        }

    private val binding =
        MaterialSpinnerViewBinding.inflate(
            LayoutInflater.from(context),
            this,
            false,
        )

    init {
        addView(binding.root)
        context.withStyledAttributes(attrs, R.styleable.MaterialSpinnerView, 0, 0) {
            val str = getString(R.styleable.MaterialSpinnerView_title) ?: ""
            title = str

            val entries =
                (
                    getTextArray(R.styleable.MaterialSpinnerView_android_entries)
                        ?: emptyArray()
                ).map { it.toString() }
            this@MaterialSpinnerView.entries = entries

            val maxLines = getInt(R.styleable.MaterialSpinnerView_android_maxLines, Int.MAX_VALUE)
            binding.titleView.maxLines = maxLines

            binding.detailView.text = entries.firstOrNull().orEmpty()

            if (entries.isNotEmpty()) {
                popup = makeSettingsPopup()
                setOnTouchListener(popup?.dragToOpenListener)
                setOnClickListener {
                    popup?.show()
                }
            }
        }
    }

    fun setEntries(entries: List<String>) {
        this.entries = entries
        popup = makeSettingsPopup()
        setOnTouchListener(popup?.dragToOpenListener)
        setOnClickListener {
            popup?.show()
        }
    }

    fun setSelection(selection: Int) {
        if (selectedPosition >= 0 && selectedPosition < (popup?.menu?.size ?: 0)) {
            popup?.menu?.get(selectedPosition)?.let {
                it.icon = ContextCompat.getDrawable(context, R.drawable.ic_blank_24dp)
                it.title = entries[selectedPosition]
            }
        }
        selectedPosition = selection
        if (selectedPosition >= 0 && selectedPosition < (popup?.menu?.size ?: 0)) {
            popup?.menu?.get(selectedPosition)?.let {
                it.icon = tintedCheck()
                it.title = it.title?.tintText(blendedAccent)
            }
        }
        binding.detailView.text = entries.getOrNull(selection).orEmpty()
    }

    private fun makeSettingsPopup(): PopupMenu {
        val popup = popup()

        popup.setOnMenuItemClickListener { menuItem ->
            val pos = menuClicked(menuItem)
            onItemSelectedListener?.invoke(pos)
            true
        }
        return popup
    }

    fun menuClicked(menuItem: MenuItem): Int {
        val pos = menuItem.itemId
        setSelection(pos)
        return pos
    }

    @SuppressLint("RestrictedApi")
    fun popup(): PopupMenu {
        val popup = PopupMenu(context, this, Gravity.END)
        entries.forEachIndexed { index, entry ->
            popup.menu.add(0, index, 0, entry)
        }
        if (popup.menu is MenuBuilder) {
            val m = popup.menu as MenuBuilder
            m.setOptionalIconsVisible(true)
        }
        popup.menu.forEach {
            it.icon = ContextCompat.getDrawable(context, R.drawable.ic_blank_24dp)
        }
        if (selectedPosition >= 0 && selectedPosition < popup.menu.size) {
            val menuItem = popup.menu[selectedPosition]
            menuItem.icon = tintedCheck()
            menuItem.title = menuItem.title?.tintText(blendedAccent)
        }
        this.popup = popup
        return popup
    }

    private fun tintedCheck(): Drawable? =
        ContextCompat.getDrawable(context, R.drawable.ic_check_24dp)?.mutate()?.apply {
            setTint(blendedAccent)
        }
}
