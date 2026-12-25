package dev.neffly.gesturelauncher.notes

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** One note on the notes page. [id] is the moment it was sent, which is also its place in the
 *  list; [editedAt] is set once it has been changed since. A [pinned] note is also shown as a
 *  notification, see [NotePins]. */
@Serializable
data class Note(
    val id: Long,
    val text: String,
    val editedAt: Long? = null,
    val pinned: Boolean = false
)

/**
 * The notes page's list, oldest first.
 *
 * A JSON list in preferences, like the widgets: the whole list is small, is read once when the
 * home screen is built, and is written back as a unit on every send, edit and delete. Notes are
 * the user's own words, so unlike widgets they travel in the launcher backup.
 *
 * Every write goes through [save], which is what keeps the pinned notes' notifications in step.
 */
object NoteStore {

    private const val FILE = "notes"
    private const val KEY_NOTES_CORRUPT = "notes.corrupt"
    private const val KEY_NOTES = "notes"

    private val json = Json { ignoreUnknownKeys = true }

    fun load(context: Context): List<Note> {
        val raw = prefs(context).getString(KEY_NOTES, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<Note>>(raw) }.getOrElse { e ->
            // Kept rather than dropped: the next save would otherwise make the loss permanent.
            // The same rule as JsonListFile's ".corrupt" copy.
            Log.e("NoteStore", "unreadable list; kept under $KEY_NOTES_CORRUPT", e)
            prefs(context).edit().putString(KEY_NOTES_CORRUPT, raw).remove(KEY_NOTES).apply()
            emptyList()
        }
    }

    fun save(context: Context, notes: List<Note>) {
        val before = load(context)
        prefs(context).edit().putString(KEY_NOTES, json.encodeToString(notes)).apply()
        NotePins.update(context, before, notes)
    }

    /** Saves what [transform] makes of the stored list. */
    fun update(context: Context, transform: (List<Note>) -> List<Note>) =
        save(context, transform(load(context)))

    fun setPinned(context: Context, id: Long, pinned: Boolean) = update(context) { notes ->
        notes.map { if (it.id == id) it.copy(pinned = pinned) else it }
    }

    /**
     * Calls [onChange] after each change to the list, until [owner] is destroyed.
     *
     * The preferences keep only a weak reference to a listener, so something has to hold it. Here
     * that is [owner]'s lifecycle, through the observer that unregisters it. A field that is never
     * read would not do: R8 drops it from the release build, and the listener is then collected.
     */
    fun observe(context: Context, owner: LifecycleOwner, onChange: () -> Unit) {
        val prefs = prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) =
                prefs.unregisterOnSharedPreferenceChangeListener(listener)
        })
    }

    /** Overlays [notes] on what is stored, by id, keeping the list in time order. */
    fun merge(context: Context, notes: List<Note>) {
        val byId = load(context).associateBy { it.id }.toMutableMap()
        notes.forEach { byId[it.id] = it }
        save(context, byId.values.sortedBy { it.id })
    }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
