package dev.neffly.gesturelauncher.settings

import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.BundleCompat
import androidx.lifecycle.lifecycleScope
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.BackupData
import dev.neffly.gesturelauncher.data.BackupManager
import dev.neffly.gesturelauncher.data.PieStore
import dev.neffly.gesturelauncher.data.Prefs
import dev.neffly.gesturelauncher.drawer.AppRepository
import dev.neffly.gesturelauncher.ui.FontEngine
import dev.neffly.gesturelauncher.ui.GlassDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Saves everything to a file and brings it back (see [BackupManager]). */
class BackupSettingsActivity : SettingsPageActivity(R.layout.settings_backup) {

    /** The font scale in force when an import started, so [applyImportedAppearance] can tell
     *  whether the imported one is actually different before rebuilding the screen. */
    private var importedFromScale = 1f

    /** The backup whose confirm dialog is up, and the summary of the import whose result dialog
     *  is up. Kept across a recreation so neither is lost to a rotation: the confirm is asked
     *  again, and the result is shown again so that dismissing it still applies the imported
     *  theme and font size. */
    private var pendingImport: Uri? = null
    private var pendingSummary: String? = null

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) doExport(uri)
        }
    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) doImport(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        findViewById<View>(R.id.exportRow).setOnClickListener {
            launchPicker { exportLauncher.launch("gesture-launcher-backup.json") }
        }
        findViewById<View>(R.id.importRow).setOnClickListener {
            launchPicker { importLauncher.launch(arrayOf("application/json")) }
        }

        // An import dialog that was up when the screen was recreated — see pendingImport.
        savedInstanceState?.let { state ->
            importedFromScale = state.getFloat(STATE_IMPORT_SCALE, 1f)
            state.getString(STATE_IMPORT_SUMMARY)?.let(::showImportResult)
            BundleCompat.getParcelable(state, STATE_IMPORT_URI, Uri::class.java)?.let(::doImport)
        }
    }

    /** The file goes through a document provider, which can be a cloud one — so the work runs
     *  off the main thread, and only the toast comes back. */
    private fun doExport(uri: Uri) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                BackupManager.writeTo(applicationContext, uri, BackupManager.buildBackup(applicationContext))
            }
            val message = if (result.isSuccess) R.string.export_success else R.string.export_failed
            Toast.makeText(this@BackupSettingsActivity, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun doImport(uri: Uri) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { BackupManager.readFrom(applicationContext, uri) }.fold(
                onSuccess = { data -> showImportConfirmDialog(uri, data) },
                onFailure = {
                    GlassDialog(this@BackupSettingsActivity)
                        .setTitle(R.string.import_failed)
                        .setMessage(R.string.import_invalid_file)
                        .setPositiveButton(R.string.ok, null)
                        .show()
                }
            )
        }
    }

    /** The choice is made on the two rows, each saying what it does to what is already here. */
    private fun showImportConfirmDialog(uri: Uri, data: BackupData) {
        pendingImport = uri
        val view = layoutInflater.inflate(R.layout.dialog_import_backup, null)
        view.findViewById<TextView>(R.id.importContents).text =
            getString(R.string.import_contents, DateFormat.getMediumDateFormat(this).format(data.exportedAt), contentsOf(data))
        val dialog = GlassDialog(this)
            .setTitle(R.string.import_confirm_title)
            .setView(view)
            .setNegativeButton(R.string.cancel) { _, _ -> pendingImport = null }
            .setOnCancelListener { pendingImport = null }
            .show()
        fun choose(id: Int, replace: Boolean) = view.findViewById<View>(id).setOnClickListener {
            dialog.dismiss()
            chooseMissingApps(data, replace)
        }
        choose(R.id.importMerge, replace = false)
        choose(R.id.importReplace, replace = true)
    }

    /** Asks which gestures and pie apps to keep when their app isn't installed, if there are any.
     *  [pendingImport] stays set until then, so a rotation starts the import's questions over. */
    private fun chooseMissingApps(data: BackupData, replace: Boolean) {
        lifecycleScope.launch {
            val missing = withContext(Dispatchers.IO) { BackupManager.missingApps(applicationContext, data) }
            if (missing.isEmpty()) return@launch applyImport(data, replace)
            showMissingAppsDialog(
                this@BackupSettingsActivity, data, missing,
                onImport = { applyImport(it, replace) },
                onCancel = { pendingImport = null }
            )
        }
    }

    /** "12 gestures, 3 app aliases, 5 notes" — whatever the backup has any of. */
    private fun contentsOf(data: BackupData): String = listOf(
        R.plurals.import_gestures to data.gestures.size,
        R.plurals.import_pie_apps to data.pieApps.size,
        R.plurals.import_aliases to data.appTags.size,
        R.plurals.import_notes to data.notes.size,
        R.plurals.import_quicklinks to data.quicklinks.size,
        R.plurals.import_voice_words to data.voiceWords.size,
        R.plurals.import_learned_names to data.learnedNames.size,
    ).filter { (_, count) -> count > 0 }
        .joinToString(", ") { (name, count) -> resources.getQuantityString(name, count, count) }
        .ifEmpty { getString(R.string.import_only_settings) }

    /** Applied off the main thread: a backup is several file writes. */
    private fun applyImport(data: BackupData, replace: Boolean) {
        pendingImport = null
        importedFromScale = Prefs.fontScale(this)
        lifecycleScope.launch {
            val pieOverflow = withContext(Dispatchers.IO) { BackupManager.apply(applicationContext, data, replace) }
            AppRepository.invalidate()

            var summary = getString(if (replace) R.string.import_replaced else R.string.import_merged)
            if (pieOverflow > 0) {
                summary += "\n\n" + resources.getQuantityString(
                    R.plurals.import_pie_overflow, pieOverflow, PieStore.MAX_APPS, pieOverflow
                )
            }
            showImportResult(summary)
        }
    }

    /** Theme and font size land last, once the summary has been read: applying either recreates
     *  this activity, which would tear the dialog down with it (the same leak
     *  [chooseOne] dismisses its dialog to avoid). Cancel is covered as well as the
     *  button; dismissing isn't, as that is also how a rotation closes it. */
    private fun showImportResult(summary: String) {
        pendingSummary = summary
        GlassDialog(this)
            .setTitle(R.string.import_result_title)
            .setMessage(summary)
            .setPositiveButton(R.string.ok) { _, _ -> pendingSummary = null; applyImportedAppearance() }
            .setOnCancelListener { pendingSummary = null; applyImportedAppearance() }
            .show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(STATE_IMPORT_URI, pendingImport)
        outState.putString(STATE_IMPORT_SUMMARY, pendingSummary)
        outState.putFloat(STATE_IMPORT_SCALE, importedFromScale)
    }

    /**
     * Makes an imported theme and font size visible.
     *
     * setDefaultNightMode recreates this activity by itself, but only when the mode actually
     * changed — so the font-size branch has to ask for its own recreate, and does it only when the
     * scale really moved, to avoid a pointless rebuild on every import.
     */
    private fun applyImportedAppearance() {
        val scaleChanged = Prefs.fontScale(this) != importedFromScale
        if (scaleChanged) FontEngine.notifyScaleChanged()
        AppCompatDelegate.setDefaultNightMode(Prefs.themeMode(this))
        if (scaleChanged) recreate()
    }

    private companion object {
        private const val STATE_IMPORT_URI = "import_uri"
        private const val STATE_IMPORT_SUMMARY = "import_summary"
        private const val STATE_IMPORT_SCALE = "import_scale"
    }
}
