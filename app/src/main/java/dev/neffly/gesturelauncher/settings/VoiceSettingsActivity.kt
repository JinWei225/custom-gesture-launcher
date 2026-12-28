package dev.neffly.gesturelauncher.settings

import android.os.Bundle
import android.widget.Toast
import com.google.android.material.textfield.TextInputEditText
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.LearnedNameStore
import dev.neffly.gesturelauncher.data.Prefs
import dev.neffly.gesturelauncher.drawer.AppRepository
import dev.neffly.gesturelauncher.ui.GlassDialog

/** Voice search: whether it is on, what starts it, and the words it should know or has learned. */
class VoiceSettingsActivity : SettingsPageActivity(R.layout.settings_voice) {

    private val voiceOnAssistRow by row(R.id.voiceOnAssistRow)
    private val voiceWordsRow by row(R.id.voiceWordsRow)
    private val learnedNamesRow by row(R.id.learnedNamesRow)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bindToggle(R.id.voiceRow, Prefs::voiceEnabled, Prefs::setVoiceEnabled) { updateVoice() }
        bindToggle(R.id.voiceOnAssistRow, Prefs::voiceOnAssist, Prefs::setVoiceOnAssist)
        voiceWordsRow.setOnClickListener { showVoiceWordsDialog() }
        learnedNamesRow.setOnClickListener { showLearnedNamesDialog() }
    }

    override fun refreshRows() {
        super.refreshRows()
        updateVoice()
        showVoiceWords()
        showLearnedNames()
    }

    private fun showLearnedNames() {
        val names = LearnedNameStore.all(this)
        learnedNamesRow.isEnabled = names.isNotEmpty()
        learnedNamesRow.subtitle.text =
            if (names.isEmpty()) getString(R.string.learned_names_none) else names.joinToString(", ") { it.heard }
    }

    /** Every learned name, ticked; the ones unticked are forgotten on saving. */
    private fun showLearnedNamesDialog() {
        val names = LearnedNameStore.all(this)
        val labels = AppRepository.cachedOrPrime(this).associate { it.packageName to it.label }
        val rows = names.map {
            getString(R.string.learned_name_row, it.heard, labels[it.packageName] ?: it.packageName)
        }
        val kept = BooleanArray(names.size) { true }
        GlassDialog(this)
            .setTitle(R.string.learned_names_forget)
            .setMultiChoiceItems(rows.toTypedArray(), kept) { _, which, checked -> kept[which] = checked }
            .setPositiveButton(R.string.save) { _, _ ->
                LearnedNameStore.replaceAll(this, names.filterIndexed { i, _ -> kept[i] })
                showLearnedNames()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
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
