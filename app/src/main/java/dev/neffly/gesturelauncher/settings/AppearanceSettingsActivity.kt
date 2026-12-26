package dev.neffly.gesturelauncher.settings

import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.lifecycleScope
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.FontStore
import dev.neffly.gesturelauncher.data.Prefs
import dev.neffly.gesturelauncher.ui.FontEngine
import dev.neffly.gesturelauncher.ui.GlassDialog
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Theme, font and font size. */
class AppearanceSettingsActivity : SettingsPageActivity(R.layout.settings_appearance) {

    private val themeRow by row(R.id.themeRow)
    private val fontRow by row(R.id.fontRow)
    private val fontScaleRow by row(R.id.fontScaleRow)

    private val fontLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importFont(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        themeRow.setOnClickListener { showThemeDialog() }
        fontRow.setOnClickListener { showFontDialog() }
        fontScaleRow.setOnClickListener { showFontScaleDialog() }
    }

    override fun refreshRows() {
        super.refreshRows()
        themeRow.subtitle.setText(themeLabelFor(Prefs.themeMode(this)))
        fontRow.subtitle.text = Prefs.fontName(this) ?: getString(R.string.font_system_default)
        fontScaleRow.subtitle.text = fontScaleLabel(Prefs.fontScale(this))
    }

    /** Label for a MODE_NIGHT_* constant. Anything unrecognised (an older build's value, or a
     *  mode we don't offer) falls back to "follow system", which is also the stored default. */
    @StringRes
    private fun themeLabelFor(mode: Int): Int = when (mode) {
        AppCompatDelegate.MODE_NIGHT_NO -> R.string.theme_light
        AppCompatDelegate.MODE_NIGHT_YES -> R.string.theme_dark
        else -> R.string.theme_system
    }

    private fun showThemeDialog() =
        chooseOne(R.string.menu_theme, Prefs.THEME_MODES.toList(), Prefs.themeMode(this), { getString(themeLabelFor(it)) }) {
            Prefs.setThemeMode(this, it)
            AppCompatDelegate.setDefaultNightMode(it)
        }

    private fun showFontDialog() {
        val options = arrayOf(
            getString(R.string.font_choose_file),
            getString(R.string.font_use_system)
        )
        GlassDialog(this)
            .setTitle(R.string.menu_font)
            .setItems(options) { _, which ->
                if (which == 0) launchPicker { fontLauncher.launch(FontStore.PICKER_MIME_TYPES) } else clearFont()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** Copies, validates and activates the picked font. The import touches the filesystem, so it
     *  runs off the main thread; everything after it is UI work and hops back. */
    private fun importFont(uri: Uri) {
        lifecycleScope.launch {
            val name = withContext(Dispatchers.IO) {
                FontStore.displayName(this@AppearanceSettingsActivity, uri)
            }
            val result = withContext(Dispatchers.IO) {
                FontStore.import(this@AppearanceSettingsActivity, uri)
            }
            result.fold(
                onSuccess = { typeface ->
                    // The name is only ever a label for the settings row, but it also doubles as
                    // the "a custom font is set" flag, so it must never end up blank.
                    Prefs.setFontName(
                        this@AppearanceSettingsActivity,
                        name?.takeIf { it.isNotBlank() } ?: getString(R.string.font_custom)
                    )
                    applyFont(typeface)
                },
                onFailure = { error ->
                    GlassDialog(this@AppearanceSettingsActivity)
                        .setTitle(R.string.font_import_failed)
                        .setMessage(
                            getString(
                                R.string.font_import_failed_message,
                                error.message.orEmpty()
                            )
                        )
                        .setPositiveButton(R.string.ok, null)
                        .show()
                }
            )
        }
    }

    private fun clearFont() {
        FontStore.clear(this)
        Prefs.setFontName(this, null)
        applyFont(null)
    }

    /** Swaps the process-wide typeface and rebuilds this screen against it. Everything below in
     *  the stack notices via the version check in [BaseActivity.onResume]. */
    private fun applyFont(typeface: Typeface?) {
        FontEngine.set(typeface)
        recreate()
    }

    /** "Default (100%)" for 1.0, a bare percentage otherwise — the default is worth naming so it's
     *  obvious which entry undoes any experimenting. */
    private fun fontScaleLabel(scale: Float): String =
        if (scale == 1f) {
            getString(R.string.font_size_default)
        } else {
            getString(R.string.font_size_percent, (scale * 100).roundToInt())
        }

    private fun showFontScaleDialog() =
        chooseOne(R.string.menu_font_size, Prefs.FONT_SCALES.toList(), Prefs.fontScale(this), ::fontScaleLabel) {
            Prefs.setFontScale(this, it)
            FontEngine.notifyScaleChanged()
            recreate()
        }
}
