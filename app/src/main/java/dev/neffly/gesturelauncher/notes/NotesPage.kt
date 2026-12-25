package dev.neffly.gesturelauncher.notes

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.onboarding.Backdrop
import dev.neffly.gesturelauncher.onboarding.Hint
import dev.neffly.gesturelauncher.onboarding.Placement
import dev.neffly.gesturelauncher.onboarding.Tour
import dev.neffly.gesturelauncher.ui.GlassMenu

/**
 * The home screen's notes page: a box at the bottom, and everything ever sent from it stacked
 * above as messages, newest last.
 *
 * Sending is the whole interaction — there is no separate save. A long-press on a note offers to
 * copy it, pin it to the notification shade, edit it (it goes back into the box, and the send
 * button becomes a save) or delete it.
 *
 * The page only writes to [NoteStore] and redraws when the store changes, so a change made behind
 * its back, by a notification's Unpin or a backup import, shows too.
 */
class NotesPage(private val activity: AppCompatActivity, page: View) {

    private val list: RecyclerView = page.findViewById(R.id.noteList)
    private val empty: TextView = page.findViewById(R.id.notesEmpty)
    private val input: EditText = page.findViewById(R.id.noteInput)
    private val send: ImageButton = page.findViewById(R.id.noteSendButton)

    private var notes: List<Note> = NoteStore.load(activity)
    private val adapter = NoteAdapter { note, bubble -> showMenu(note, bubble) }

    /** The note in the box for editing, or null when the box is composing a new one. */
    private var editingId: Long? = null

    private val storeListener = NoteStore.observe(activity) { reload() }

    /** The note waiting on the notification permission to be pinned. */
    private var pinWhenAllowed: Long? = null

    private val requestNotifications =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            val id = pinWhenAllowed ?: return@registerForActivityResult
            pinWhenAllowed = null
            if (NotePins.canPost(activity)) {
                NoteStore.setPinned(activity, id, true)
                // Any pinned earlier, or imported from a backup, that could not be shown.
                NotePins.restore(activity)
            } else {
                explainNoNotifications()
            }
        }

    private val tour = Tour(activity, Hint.NOTES)

    /** The first time this page is turned to: how a note is made, and where its actions hide. */
    fun showTourIfDue() {
        if (!tour.isDue || tour.isShowing) return
        tour.start(listOf(
            Tour.Step(
                input, Placement.ABOVE, Backdrop.SPOT_ROUND_RECT,
                activity.getText(R.string.notes_tour_title), activity.getText(R.string.notes_tour_body),
                Tour.Choice(R.string.notes_tour_write, Tour.Move.Open(resume = false) {
                    input.requestFocus()
                    WindowInsetsControllerCompat(activity.window, input).show(WindowInsetsCompat.Type.ime())
                }),
                Tour.Choice(R.string.tour_got_it, Tour.Move.End),
            )
        ))
    }

    fun relayoutTour() = tour.relayout()

    init {
        // From the end, like a conversation: the newest note sits just above the box, and a short
        // list hugs the bottom rather than the top.
        list.layoutManager = LinearLayoutManager(activity).apply { stackFromEnd = true }
        list.adapter = adapter
        send.setOnClickListener { submit() }
        input.setOnEditorActionListener { _, actionId, event ->
            val isSend = actionId == EditorInfo.IME_ACTION_SEND ||
                (actionId == EditorInfo.IME_ACTION_UNSPECIFIED &&
                    event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isSend) submit()
            isSend
        }
        show(scrollToEnd = true)
    }

    /** Brings the day labels up to date, for a page left open across midnight. */
    fun refresh() = show(scrollToEnd = false)

    private fun reload() {
        val newest = notes.lastOrNull()?.id ?: 0
        notes = NoteStore.load(activity)
        if (editingId != null && notes.none { it.id == editingId }) {
            cancelEdit()
            input.text.clear()
        }
        show(scrollToEnd = (notes.lastOrNull()?.id ?: 0) > newest)
    }

    private fun show(scrollToEnd: Boolean) {
        empty.isVisible = notes.isEmpty()
        adapter.submitNotes(notes) {
            if (scrollToEnd && adapter.itemCount > 0) list.scrollToPosition(adapter.itemCount - 1)
        }
    }

    private fun submit() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        val editingId = editingId
        val now = System.currentTimeMillis()
        NoteStore.update(activity) { stored ->
            if (editingId == null) stored + Note(id = now, text = text)
            else stored.map { if (it.id == editingId) it.copy(text = text, editedAt = now) else it }
        }
        cancelEdit()
        input.text.clear()
    }

    private fun showMenu(note: Note, bubble: View) {
        GlassMenu.show(
            bubble,
            listOf(
                GlassMenu.item(bubble, R.string.note_copy, R.drawable.ic_copy) { copy(note) },
                GlassMenu.item(
                    bubble, if (note.pinned) R.string.note_unpin else R.string.note_pin, R.drawable.ic_pin
                ) { if (note.pinned) NoteStore.setPinned(activity, note.id, false) else pin(note) },
                GlassMenu.item(bubble, R.string.note_edit, R.drawable.ic_edit) { edit(note) },
                GlassMenu.item(bubble, R.string.note_delete, R.drawable.ic_delete, destructive = true) { delete(note) }
            ),
            overWallpaper = true,
            gravity = Gravity.END
        )
    }

    private fun copy(note: Note) {
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("note", note.text))
        // Android 13+ shows its own "copied" confirmation; a second one would be noise.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(activity, R.string.note_copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun pin(note: Note) {
        val permissionMissing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        when {
            NotePins.canPost(activity) -> NoteStore.setPinned(activity, note.id, true)
            permissionMissing -> {
                pinWhenAllowed = note.id
                requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            else -> explainNoNotifications()
        }
    }

    private fun explainNoNotifications() =
        Toast.makeText(activity, R.string.note_pin_no_notifications, Toast.LENGTH_LONG).show()

    private fun edit(note: Note) {
        editingId = note.id
        input.setText(note.text)
        input.setSelection(note.text.length)
        send.setImageResource(R.drawable.ic_check)
        send.contentDescription = activity.getString(R.string.note_save)
        input.requestFocus()
        WindowInsetsControllerCompat(activity.window, input).show(WindowInsetsCompat.Type.ime())
    }

    private fun cancelEdit() {
        editingId = null
        send.setImageResource(R.drawable.ic_send)
        send.contentDescription = activity.getString(R.string.note_send)
    }

    private fun delete(note: Note) =
        NoteStore.update(activity) { stored -> stored.filterNot { it.id == note.id } }
}
