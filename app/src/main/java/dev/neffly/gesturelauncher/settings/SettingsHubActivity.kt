package dev.neffly.gesturelauncher.settings

import android.os.Bundle
import android.view.View
import android.widget.TextView
import dev.neffly.gesturelauncher.R

/** Settings entry point: one row per page. Reached from the ⚙ in the app list and from search. */
class SettingsHubActivity : SettingsPageActivity(R.layout.settings_hub) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fun open(row: Int, page: Class<out SettingsPageActivity>) =
            findViewById<View>(row).setOnClickListener { openPage(page) }
        open(R.id.launchingPage, LaunchingSettingsActivity::class.java)
        open(R.id.homePage, HomeSettingsActivity::class.java)
        open(R.id.searchPage, SearchSettingsActivity::class.java)
        open(R.id.voicePage, VoiceSettingsActivity::class.java)
        open(R.id.appearancePage, AppearanceSettingsActivity::class.java)
        open(R.id.backupPage, BackupSettingsActivity::class.java)
        open(R.id.systemPage, SystemSettingsActivity::class.java)

        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull().orEmpty()
        findViewById<TextView>(R.id.aboutRow).text = getString(R.string.about_version, version)
    }
}
