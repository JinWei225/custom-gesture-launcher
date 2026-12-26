package dev.neffly.gesturelauncher.settings

import android.os.Bundle
import android.view.View
import dev.neffly.gesturelauncher.MainActivity
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.Prefs

/** The launcher's standing with the system, and its tours. */
class SystemSettingsActivity : SettingsPageActivity(R.layout.settings_system) {

    private val batteryRow by row(R.id.batteryRow)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        findViewById<View>(R.id.defaultLauncherRow).setOnClickListener { openDefaultLauncherSettings() }
        batteryRow.setOnClickListener { openBatteryOptimizationSettings() }

        // Every tour is due again: home's on the next resume, and the others the next time their
        // screen or page comes up. Home is singleTask, so bringing it forward closes this screen
        // and whatever is between.
        findViewById<View>(R.id.tourReplayRow).setOnClickListener {
            Prefs.clearHintsSeen(this)
            startActivity(MainActivity.homeIntent(this))
        }
    }

    override fun refreshRows() {
        super.refreshRows()
        // Re-read on every resume, not just at create: the usual flow is tapping the row, changing
        // it in system settings, and coming straight back here.
        batteryRow.subtitle.setText(
            if (isBatteryOptimizationExempt()) R.string.battery_exempt else R.string.battery_optimized
        )
    }
}
