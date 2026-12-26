package dev.neffly.gesturelauncher.drawer

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textfield.TextInputEditText
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.AppTagStore
import dev.neffly.gesturelauncher.ui.GlassDialog
import dev.neffly.gesturelauncher.ui.GlassMenu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What a long press on an app offers, in the drawer and in the floating search alike: its info
 * page, its alias, uninstalling it, and its own shortcuts.
 *
 * [onLeave] runs after a row has opened something outside [activity]. [endClearanceDp] is room to
 * leave free at the end of the screen — see [GlassMenu.show].
 */
class AppMenu(
    private val activity: ComponentActivity,
    private val endClearanceDp: Int = 0,
    private val onLeave: () -> Unit = {}
) {

    fun show(app: AppInfo, anchor: View) {
        // The press belongs to the menu now: moving the finger before lifting it must not go on
        // to scroll the list, or pull the drawer closed, underneath.
        anchor.parent.requestDisallowInterceptTouchEvent(true)
        activity.lifecycleScope.launch {
            // Binder calls and a shortcut-icon decode each: off the main thread, so the menu
            // doesn't stutter before it appears.
            val details = withContext(Dispatchers.IO) { details(app) }
            // The row may have scrolled away or the screen closed while they loaded.
            if (anchor.isAttachedToWindow) show(app, anchor, details)
        }
    }

    /** What the menu shows beyond the fixed rows: whether to offer Uninstall, and the app's
     *  shortcuts with their icons. */
    private class Details(val isSystemApp: Boolean, val shortcuts: List<Pair<ShortcutInfo, Drawable?>>)

    /** Blocking. */
    private fun details(app: AppInfo): Details {
        // Everything here goes through the entry's own profile: the same package can be installed
        // in both, and asking the personal profile about a work row answers for the wrong copy.
        val launcherApps = activity.getSystemService(LauncherApps::class.java)
        val isSystemApp = runCatching {
            launcherApps.getApplicationInfo(app.packageName, 0, app.user).flags and
                ApplicationInfo.FLAG_SYSTEM != 0
        }.getOrDefault(false)
        val shortcuts = AppShortcutHelper.queryShortcuts(activity, app.packageName, app.user)
            .map { it to AppShortcutHelper.icon(activity, it) }
        return Details(isSystemApp, shortcuts)
    }

    private fun show(app: AppInfo, anchor: View, details: Details) {
        val aliasLabel = if (app.tag == null) R.string.add_alias else R.string.edit_alias
        val items = buildList {
            add(GlassMenu.item(anchor, R.string.app_info, R.drawable.ic_info) { openAppInfo(app) })
            add(GlassMenu.item(anchor, aliasLabel, R.drawable.ic_label) { editAlias(app) })
            if (!details.isSystemApp) {
                add(GlassMenu.item(anchor, R.string.uninstall, R.drawable.ic_delete, destructive = true) {
                    uninstall(app)
                })
            }
            for ((shortcut, icon) in details.shortcuts) {
                // Both labels are nullable in the platform API, and a row with nothing to read is
                // worse than no row.
                val label = shortcut.longLabel ?: shortcut.shortLabel ?: continue
                // A shortcut's own icon is a picture and keeps its colours; one without gets the
                // same glyph treatment as the rows above.
                add(
                    GlassMenu.Item(
                        label,
                        icon ?: ContextCompat.getDrawable(activity, R.drawable.ic_arrow_forward),
                        tintIcon = icon == null
                    ) { leave { AppShortcutHelper.launch(activity, shortcut) } }
                )
            }
        }
        GlassMenu.show(anchor, items, xOffsetDp = MENU_INSET_DP, endClearanceDp = endClearanceDp)
    }

    private fun editAlias(app: AppInfo) {
        val view = activity.layoutInflater.inflate(R.layout.dialog_app_label, null)
        view.findViewById<TextView>(R.id.aliasExplainer).text =
            activity.getString(R.string.app_alias_explainer, app.label)
        val input = view.findViewById<TextInputEditText>(R.id.labelInput)
        input.setText(app.tag.orEmpty())
        input.setSelection(input.length())

        fun save(alias: String) {
            if (alias.isEmpty()) AppTagStore.clearTag(activity, app.packageName)
            else AppTagStore.setTag(activity, app.packageName, alias)
            AppRepository.retag(activity)
        }
        val dialog = GlassDialog(activity)
            .setTitle(R.string.app_alias_title)
            .setView(view)
            .setPositiveButton(R.string.save) { _, _ -> save(input.text?.toString()?.trim().orEmpty()) }
            .setNegativeButton(R.string.cancel, null)
        if (app.tag != null) dialog.setNeutralButton(R.string.remove_alias) { _, _ -> save("") }
        dialog.show()
    }

    private fun openAppInfo(app: AppInfo) = leave {
        activity.getSystemService(LauncherApps::class.java)
            .startAppDetailsActivity(app.componentName, app.user, null, null)
    }

    /** EXTRA_USER is what makes the uninstaller act on a work row's copy rather than this
     *  profile's; it accepts any of the caller's own profiles. */
    private fun uninstall(app: AppInfo) = leave {
        activity.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))
                .putExtra(Intent.EXTRA_USER, app.user)
        )
    }

    private fun leave(open: () -> Unit) {
        runCatching(open)
            .onSuccess { onLeave() }
            .onFailure { Toast.makeText(activity, it.message, Toast.LENGTH_SHORT).show() }
    }

    private companion object {
        /** The menu's start edge sits in from the row's, under the label rather than the icon. */
        const val MENU_INSET_DP = 20
    }
}
