package dev.neffly.gesturelauncher.data

import android.content.ComponentName
import android.content.Context
import android.os.Process
import dev.neffly.gesturelauncher.drawer.AppInfo
import kotlinx.serialization.builtins.serializer

/**
 * The apps on the home screen's pie, in ring order (the first sits at the top, the rest follow
 * clockwise), as flattened component names — personal-profile apps only, like gesture mappings.
 * Persisted as `pie_apps.json` (see [JsonListFile]).
 */
object PieStore {

    /** Beyond this the ring's icons get too small, or the ring too wide, to aim at reliably. */
    const val MAX_APPS = 12

    private val file = JsonListFile("pie_apps.json", String.serializer())

    fun all(context: Context): List<String> = file.read(context)

    /** Every writer goes through here, so the pie never holds a repeat or more than [MAX_APPS]. */
    fun replaceAll(context: Context, components: List<String>) =
        file.write(context, components.distinct().take(MAX_APPS))

    /** One place on the pie: [app] is null while the app it points to isn't installed. */
    data class Entry(val component: String, val app: AppInfo?)

    /**
     * What each of [components] points to in [apps], in order, each app at most once. A component
     * an app has since swapped for another launcher alias (seasonal icons do this) falls back to
     * that package's entry — only when the package has just the one, since otherwise there is no
     * telling which was meant.
     */
    fun entries(components: List<String>, apps: List<AppInfo>): List<Entry> {
        val personal = apps.filter { it.user == Process.myUserHandle() }
        val byComponent = personal.associateBy { it.componentName.flattenToString() }
        val byPackage = personal.groupBy { it.packageName }
        return components.map { flat ->
            val app = byComponent[flat] ?: byPackage[packageOf(flat)]?.singleOrNull()
            Entry(app?.componentName?.flattenToString() ?: flat, app)
        }.distinctBy { it.component }
    }

    /** The installed apps behind [components]: the ring as the home screen can show it. */
    fun resolve(components: List<String>, apps: List<AppInfo>): List<AppInfo> =
        entries(components, apps).mapNotNull { it.app }

    /** What to call a component whose app isn't here to ask: the name one of [gestures] knows the
     *  app by, else its package name. */
    fun nameOfMissing(component: String, gestures: List<GestureMapping>): String {
        val pkg = packageOf(component) ?: return component
        return gestures.firstOrNull { it.action == GestureAction.LAUNCH_APP && it.packageName == pkg }?.label ?: pkg
    }

    private fun packageOf(component: String): String? =
        ComponentName.unflattenFromString(component)?.packageName
}
