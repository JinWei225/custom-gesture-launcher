package dev.neffly.gesturelauncher.search

import androidx.annotation.DrawableRes
import dev.neffly.gesturelauncher.R

/** The commands the search bar answers to, by the [keyword] that starts each one. The user can
 *  turn any of them off (see [dev.neffly.gesturelauncher.data.Prefs.commands]); stored by name. */
enum class CommandKind(val keyword: String, @param:DrawableRes val icon: Int) {
    EVENT("event", R.drawable.ic_event),
    TIMER("timer", R.drawable.ic_timer),
    ALARM("alarm", R.drawable.ic_alarm),
    WEB("web", R.drawable.ic_web),
    MAP("map", R.drawable.ic_place),
    ASK("ask", R.drawable.ic_assistant);

    companion object {
        val ALL: Set<CommandKind> = entries.toSet()
    }
}
