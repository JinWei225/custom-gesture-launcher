package dev.neffly.gesturelauncher.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.LayoutRes
import androidx.annotation.StringRes
import com.google.android.material.appbar.MaterialToolbar
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.ui.GlassDialog
import dev.neffly.gesturelauncher.ui.SettingsRow
import dev.neffly.gesturelauncher.ui.SlidePanelActivity
import dev.neffly.gesturelauncher.ui.overrideNextTransition
import dev.neffly.gesturelauncher.ui.overrideOwnTransitions

/**
 * A page of settings: a title and a scrolling list of [rows], a <merge> of [SettingsRow]s. Holds
 * what the pages share, the switch rows and the pick-one dialog. The title is the activity's label.
 *
 * Slides in from the right over the screen it was opened from and back out on close.
 */
abstract class SettingsPageActivity(@LayoutRes private val rows: Int) : SlidePanelActivity() {

    /** Every switch row with the setting it shows — see [bindToggle]. */
    private val toggles = ArrayList<Pair<SettingsRow, () -> Boolean>>()

    protected fun row(id: Int) = lazy { findViewById<SettingsRow>(id) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overrideOwnTransitions()
        val page = layoutInflater.inflate(R.layout.activity_settings_page, null)
        layoutInflater.inflate(rows, page.findViewById<ViewGroup>(R.id.settingsRows))
        page.findViewById<MaterialToolbar>(R.id.toolbar).apply {
            title = this@SettingsPageActivity.title
            setNavigationOnClickListener { finish() }
        }
        setContentView(page)
        slideIn(page, savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        refreshRows()
    }

    /** Every row's switch and subtitle from what is stored now, which another screen may have
     *  changed since this one was last in front. */
    protected open fun refreshRows() {
        toggles.forEach { (row, isOn) -> row.isChecked = isOn() }
    }

    /** Opens another page over this one, leaving the slide to the page itself. */
    protected fun openPage(page: Class<out SettingsPageActivity>) {
        startActivity(Intent(this, page))
        overrideNextTransition()
    }

    /**
     * Wires the switch row [id] to a stored setting: a tap flips it and saves it, [after] runs with
     * the new value, and [refreshRows] reads it back with the rest.
     */
    protected fun bindToggle(
        id: Int,
        isOn: (Context) -> Boolean,
        setOn: (Context, Boolean) -> Unit,
        after: (Boolean) -> Unit = {}
    ) {
        val row = findViewById<SettingsRow>(id)
        row.setOnClickListener {
            val on = !isOn(this)
            setOn(this, on)
            row.isChecked = on
            after(on)
        }
        toggles += row to { isOn(this) }
    }

    /** A pick-one dialog over [options], with [current] ticked. It closes before [onPick] runs:
     *  the theme and the font size recreate this screen, and a dialog still attached when its
     *  window is torn down leaks. */
    protected fun <T> chooseOne(@StringRes title: Int, options: List<T>, current: T, label: (T) -> String, onPick: (T) -> Unit) {
        GlassDialog(this)
            .setTitle(title)
            .setSingleChoiceItems(options.map(label).toTypedArray(), options.indexOf(current)) { dialog, which ->
                dialog.dismiss()
                onPick(options[which])
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** ActivityResultLauncher.launch throws when no app handles the document intent — DocumentsUI
     *  can be disabled on managed and Go devices. */
    protected fun launchPicker(launch: () -> Unit) {
        if (runCatching(launch).isFailure) {
            Toast.makeText(this, R.string.could_not_open_settings, Toast.LENGTH_SHORT).show()
        }
    }
}
