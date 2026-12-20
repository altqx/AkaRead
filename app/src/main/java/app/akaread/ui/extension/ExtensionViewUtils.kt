package app.akaread.ui.extension

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import app.akaread.extension.model.Extension

fun Extension.getApplicationIcon(context: Context): Drawable? =
    try {
        context.packageManager.getApplicationIcon(pkgName)
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }
