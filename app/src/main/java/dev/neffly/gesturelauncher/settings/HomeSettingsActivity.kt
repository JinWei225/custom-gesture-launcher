package dev.neffly.gesturelauncher.settings

import android.os.Bundle
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.Prefs

/** The pages beside the home screen, and its vibration. */
class HomeSettingsActivity : SettingsPageActivity(R.layout.settings_home) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The home screen rebuilds itself with the new set of pages when it next comes back.
        bindToggle(R.id.widgetsPageRow, Prefs::widgetsPage, Prefs::setWidgetsPage)
        bindToggle(R.id.notesPageRow, Prefs::notesPage, Prefs::setNotesPage)
        bindToggle(R.id.hapticFeedbackRow, Prefs::hapticFeedback, Prefs::setHapticFeedback)
    }
}
