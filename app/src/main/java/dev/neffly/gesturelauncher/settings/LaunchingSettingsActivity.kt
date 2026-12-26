package dev.neffly.gesturelauncher.settings

import android.content.Intent
import android.os.Bundle
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.GestureStore
import dev.neffly.gesturelauncher.data.LaunchStyle
import dev.neffly.gesturelauncher.data.PieStore
import dev.neffly.gesturelauncher.data.Prefs

/** How apps are opened from the home screen: gestures or the pie, and the chosen one's settings. */
class LaunchingSettingsActivity : SettingsPageActivity(R.layout.settings_launching) {

    private val launchStyleRow by row(R.id.launchStyleRow)
    private val pieAppsRow by row(R.id.pieAppsRow)
    private val gesturesRow by row(R.id.gesturesRow)
    private val sensitivityRow by row(R.id.sensitivityRow)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        launchStyleRow.setOnClickListener { showLaunchStyleDialog() }
        pieAppsRow.setOnClickListener { startActivity(Intent(this, PieAppsActivity::class.java)) }
        gesturesRow.setOnClickListener { startActivity(Intent(this, GestureSettingsActivity::class.java)) }
        sensitivityRow.setOnClickListener { startActivity(Intent(this, GestureSensitivityActivity::class.java)) }
    }

    override fun refreshRows() {
        super.refreshRows()
        gesturesRow.subtitle.text = getString(R.string.gestures_row_subtitle, GestureStore.all(this).size)
        pieAppsRow.subtitle.text = getString(R.string.pie_apps_row_subtitle, PieStore.all(this).size, PieStore.MAX_APPS)
        updateLaunchStyle()
    }

    /** Only the rows that belong to the chosen style are shown — the gesture list means nothing
     *  while the pie is in use, and the other way round. */
    private fun updateLaunchStyle() {
        val style = Prefs.launchStyle(this)
        launchStyleRow.subtitle.setText(launchStyleLabel(style))
        val pie = style == LaunchStyle.PIE
        gesturesRow.isVisible = !pie
        sensitivityRow.isVisible = !pie
        pieAppsRow.isVisible = pie
    }

    @StringRes
    private fun launchStyleLabel(style: LaunchStyle): Int = when (style) {
        LaunchStyle.GESTURES -> R.string.launch_style_gestures
        LaunchStyle.PIE -> R.string.launch_style_pie
    }

    /** The home screen switches surfaces on its next resume, which is the moment this panel closes. */
    private fun showLaunchStyleDialog() =
        chooseOne(R.string.launch_style_title, LaunchStyle.entries, Prefs.launchStyle(this), { getString(launchStyleLabel(it)) }) {
            Prefs.setLaunchStyle(this, it)
            updateLaunchStyle()
        }
}
