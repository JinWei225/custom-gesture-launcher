package dev.neffly.gesturelauncher.settings

import android.os.Bundle
import android.widget.Toast
import com.google.android.material.textfield.TextInputEditText
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.Prefs
import dev.neffly.gesturelauncher.ui.GlassDialog

/** Voice search: whether it is on, what starts it, and the words it should know. */
class VoiceSettingsActivity : SettingsPageActivity(R.layout.settings_voice) {

    private val voiceOnAssistRow by row(R.id.voiceOnAssistRow)
    private val voiceWordsRow by row(R.id.voiceWordsRow)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bindToggle(R.id.voiceRow, Prefs::voiceEnabled, Prefs::setVoiceEnabled) { updateVoice() }
        bindToggle(R.id.voiceOnAssistRow, Prefs::voiceOnAssist, Prefs::setVoiceOnAssist)
        voiceWordsRow.setOnClickListener { showVoiceWordsDialog() }
    }

    override fun refreshRows() {
        super.refreshRows()
        updateVoice()
        showVoiceWords()
    }

    /** The assistant-listening row greyed while voice search is off — with nothing to start, its
     *  choice means nothing. */
    private fun updateVoice() {
        voiceOnAssistRow.isEnabled = Prefs.voiceEnabled(this)
    }

    /** The words themselves, comma-separated, or what the row is for while there are none. */
    private fun showVoiceWords() {
        val words = Prefs.voiceWords(this)
        voiceWordsRow.subtitle.text =
            if (words.isEmpty()) getString(R.string.voice_words_none) else words.joinToString(", ")
    }

    private fun showVoiceWordsDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_voice_words, null)
        val input = view.findViewById<TextInputEditText>(R.id.voiceWordsInput)
        input.setText(Prefs.voiceWords(this).joinToString("\n"))
        input.setSelection(input.length())
        GlassDialog(this)
            .setTitle(R.string.voice_words)
            .setView(view)
            .setPositiveButton(R.string.save) { _, _ ->
                Prefs.setVoiceWords(this, input.text?.toString().orEmpty().lines())
                showVoiceWords()
                val count = Prefs.voiceWords(this).size
                val message = if (count == 0) getString(R.string.voice_words_cleared)
                else resources.getQuantityString(R.plurals.voice_words_saved, count, count)
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
