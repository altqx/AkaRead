package app.akaread.widget.preference

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.core.view.isVisible
import androidx.preference.EditTextPreference
import androidx.preference.Preference.SummaryProvider
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import app.akaread.R

class EditTextResetPreference
    @JvmOverloads
    constructor(
        activity: Activity?,
        context: Context,
        attrs: AttributeSet? = null,
    ) : MatPreference(activity, context, attrs) {
        private var defValue: String = ""
        var dialogSummary: CharSequence? = null
        var onBindEditTextListener: EditTextPreference.OnBindEditTextListener? = null

        override fun onSetInitialValue(defaultValue: Any?) {
            super.onSetInitialValue(defaultValue)
            defValue = defaultValue as? String ?: defValue
        }

        override fun didShow(dialog: DialogInterface) {
            val textView = (dialog as? AlertDialog)?.findViewById<EditText>(android.R.id.edit) ?: return
            textView.requestFocus()
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        }

        override fun setDefaultValue(defaultValue: Any?) {
            super.setDefaultValue(defaultValue)
            defValue = defaultValue as? String ?: defValue
        }

        override var customSummaryProvider: SummaryProvider<MatPreference>? =
            SummaryProvider<MatPreference> {
                sharedPreferences?.getString(key, defValue)
            }

        override fun dialog(): MaterialAlertDialogBuilder =
            super.dialog().apply {
                val attrs = intArrayOf(android.R.attr.dialogLayout)
                val a = context.obtainStyledAttributes(R.style.Preference_DialogPreference_EditTextPreference_Material, attrs)
                val resourceId =
                    try {
                        a.getResourceId(0, 0)
                    } finally {
                        a.recycle()
                    }
                val view = LayoutInflater.from(context).inflate(resourceId, null)
                val textView = view.findViewById<EditText>(android.R.id.edit)
                val message = view.findViewById<TextView>(android.R.id.message)
                message?.isVisible = dialogSummary != null
                message?.text = dialogSummary
                val initialValue =
                    (preferenceDataStore?.getString(key, defValue)
                        ?: sharedPreferences?.getString(key, defValue)
                        ?: defValue).orEmpty()
                textView?.append(initialValue)
                if (textView != null) {
                    onBindEditTextListener?.onBindEditText(textView)
                    val inputMethodManager: InputMethodManager =
                        context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    inputMethodManager.showSoftInput(textView, WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
                    textView.setSelection(textView.text.length)
                }
                this.setView(view)
                this.setNeutralButton(R.string.reset) { _, _ ->
                    if (callChangeListener(defValue)) {
                        if (isPersistent) {
                            if (preferenceDataStore != null) {
                                preferenceDataStore?.putString(key, null)
                            } else {
                                sharedPreferences?.edit { remove(key) }
                            }
                        }
                        notifyChanged()
                    }
                }
                this.setPositiveButton(android.R.string.ok) { _, _ ->
                    val newValue = textView?.text?.toString().orEmpty()
                    if (callChangeListener(newValue)) {
                        if (isPersistent) {
                            if (preferenceDataStore != null) {
                                if (newValue.isBlank()) {
                                    preferenceDataStore?.putString(key, null)
                                } else {
                                    preferenceDataStore?.putString(key, newValue)
                                }
                            } else {
                                sharedPreferences?.edit {
                                    if (newValue.isBlank()) {
                                        remove(key)
                                    } else {
                                        putString(key, newValue)
                                    }
                                }
                            }
                        }
                        notifyChanged()
                    }
                }
            }
    }
