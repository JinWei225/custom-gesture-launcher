package dev.neffly.gesturelauncher.settings

import android.os.Bundle
import com.google.android.material.appbar.MaterialToolbar
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.Prefs
import dev.neffly.gesturelauncher.search.CommandKind
import dev.neffly.gesturelauncher.ui.BaseActivity
import dev.neffly.gesturelauncher.ui.SettingsRow

/** A switch for each command search answers to (see [CommandKind]). */
class CommandsActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_commands)
        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }
        for (kind in CommandKind.entries) {
            val row = findViewById<SettingsRow>(rowFor(kind))
            row.isChecked = kind in Prefs.commands(this)
            row.setOnClickListener {
                val on = Prefs.commands(this)
                Prefs.setCommands(this, if (kind in on) on - kind else on + kind)
                row.isChecked = kind !in on
            }
        }
    }

    private fun rowFor(kind: CommandKind): Int = when (kind) {
        CommandKind.EVENT -> R.id.eventRow
        CommandKind.TIMER -> R.id.timerRow
        CommandKind.ALARM -> R.id.alarmRow
        CommandKind.WEB -> R.id.webRow
        CommandKind.MAP -> R.id.mapRow
        CommandKind.ASK -> R.id.askRow
    }
}
