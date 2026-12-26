package dev.neffly.gesturelauncher.settings

import android.graphics.PointF
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.BackupData
import dev.neffly.gesturelauncher.data.GestureMapping
import dev.neffly.gesturelauncher.data.MissingApps
import dev.neffly.gesturelauncher.data.PieStore
import dev.neffly.gesturelauncher.ui.GlassDialog
import dev.neffly.gesturelauncher.ui.StrokePreviewView

/**
 * Lists the gestures and pie apps in [data] whose app isn't installed, all ticked, and hands
 * [onImport] the backup without the ones the user leaves out. Nothing is written before that.
 */
fun showMissingAppsDialog(
    activity: ComponentActivity,
    data: BackupData,
    missing: MissingApps,
    onImport: (BackupData) -> Unit,
    onCancel: () -> Unit
) {
    val view = activity.layoutInflater.inflate(R.layout.dialog_missing_apps, null)
    val list = view.findViewById<ViewGroup>(R.id.missingList)

    fun heading(@StringRes title: Int) {
        val heading = activity.layoutInflater.inflate(R.layout.item_missing_heading, list, false) as TextView
        heading.setText(title)
        list.addView(heading)
    }

    fun row(name: String, gesture: GestureMapping? = null): CheckBox {
        val row = activity.layoutInflater.inflate(R.layout.item_missing_app, list, false)
        val preview = row.findViewById<StrokePreviewView>(R.id.strokePreview)
        preview.isVisible = gesture != null
        if (gesture != null) {
            preview.setStroke(gesture.templates.first().map { PointF(it.x, it.y) }, gesture.subStrokeLengths.first())
        }
        list.addView(row)
        return row.findViewById<CheckBox>(R.id.keep).apply { text = name }
    }

    if (missing.gestures.isNotEmpty()) heading(R.string.missing_apps_gestures)
    val gestureBoxes = missing.gestures.associate { it.id to row(it.label, it) }
    if (missing.pieApps.isNotEmpty()) heading(R.string.pie_apps_title)
    val pieBoxes = missing.pieApps.associateWith { row(PieStore.nameOfMissing(it, data.gestures)) }

    fun import(keep: (CheckBox) -> Boolean) = onImport(
        data.copy(
            gestures = data.gestures.filter { gestureBoxes[it.id]?.let(keep) ?: true },
            pieApps = data.pieApps.filter { pieBoxes[it]?.let(keep) ?: true }
        )
    )

    GlassDialog(activity)
        .setTitle(R.string.missing_apps_title)
        .setView(view)
        .setPositiveButton(R.string.missing_apps_import) { _, _ -> import { it.isChecked } }
        .setNeutralButton(R.string.missing_apps_none) { _, _ -> import { false } }
        .setNegativeButton(R.string.cancel) { _, _ -> onCancel() }
        .setOnCancelListener { onCancel() }
        .show()
}
