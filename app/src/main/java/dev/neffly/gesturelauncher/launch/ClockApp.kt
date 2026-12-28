package dev.neffly.gesturelauncher.launch

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock

/**
 * Opens the phone's clock app, for a tap on the home screen's clock.
 *
 * ACTION_SHOW_ALARMS only says which app that is. Starting it directly goes through an entry
 * point that clock apps built on AOSP's DeskClock exclude from recents, so the clock could be left
 * without a card to close it from. Its launcher icon opens it as an ordinary app.
 */
object ClockApp {

    /** False when there is no clock app to open. */
    fun open(context: Context): Boolean {
        val packages = context.packageManager
        val showAlarms = Intent(AlarmClock.ACTION_SHOW_ALARMS)
        val clock = packages.resolveActivity(showAlarms, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
        if (clock != null && start(context, packages.getLaunchIntentForPackage(clock))) return true
        // Several clock apps and no default: this resolves to the system's chooser, which has no
        // icon to launch, so let it ask.
        if (start(context, showAlarms)) return true
        // A clock app that doesn't answer the intent at all.
        return KNOWN_PACKAGES.any { start(context, packages.getLaunchIntentForPackage(it)) }
    }

    private fun start(context: Context, intent: Intent?): Boolean {
        intent ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    private val KNOWN_PACKAGES = listOf(
        "com.android.deskclock",        // AOSP / Xiaomi HyperOS
        "com.google.android.deskclock", // Google Clock
        "com.sec.android.app.clockpackage", // Samsung
        "com.oneplus.deskclock",
        "com.coloros.alarmclock",       // Oppo/Realme
        "com.miui.clock"
    )
}
