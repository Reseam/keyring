// SPDX-FileCopyrightText: 2026 Reseam contributors <https://reseam.app>
// SPDX-License-Identifier: AGPL-3.0-or-later

package app.reseam.keyring

import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process

private const val METHOD_SHOW = "show"
private const val EXTRA_SHOWN = "shown"

/**
 * Keyring's icon in the launcher. The manifest declares it off, as since Android 10 launchers keep showing
 * an icon that was declared on, so it starts to show when Keyring first runs.
 */
internal class LauncherIcon(private val context: Context) {
    private val component = ComponentName(context, "app.reseam.keyring.Launcher")

    fun showUnlessHidden() {
        if (context.packageManager.getComponentEnabledSetting(component) == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) show(true)
    }

    fun show(shown: Boolean) {
        val state = if (shown) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        context.packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
    }
}

/** Lets Reseam Manager, which is signed with the same key, show or hide the [LauncherIcon]. */
class LauncherIconProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = context!!
        if (context.packageManager.checkSignatures(Binder.getCallingUid(), Process.myUid()) != PackageManager.SIGNATURE_MATCH) {
            throw SecurityException("Only Reseam Manager can change the launcher icon")
        }
        require(method == METHOD_SHOW) { "Unknown method $method" }
        LauncherIcon(context).show(extras!!.getBoolean(EXTRA_SHOWN))
        return null
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
