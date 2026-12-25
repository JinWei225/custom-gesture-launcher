package dev.neffly.gesturelauncher.notes

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The shade shows exactly the pinned notes, whatever way the list was changed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotePinsTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private fun shown(): List<String> =
        shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
            .map { it.extras.getCharSequence(Notification.EXTRA_TITLE).toString() }
            .sorted()

    @Before
    fun twoNotes() = NoteStore.save(context, listOf(Note(1, "milk"), Note(2, "eggs")))

    @Test
    fun `pinning shows a note and unpinning removes only that one`() {
        assertEquals(emptyList<String>(), shown())
        NoteStore.setPinned(context, 1, true)
        NoteStore.setPinned(context, 2, true)
        assertEquals(listOf("eggs", "milk"), shown())

        NoteStore.setPinned(context, 1, false)
        assertEquals(listOf("eggs"), shown())
    }

    @Test
    fun `an edit changes the notification and a delete removes it`() {
        NoteStore.setPinned(context, 1, true)

        NoteStore.update(context) { notes -> notes.map { if (it.id == 1L) it.copy(text = "oat milk") else it } }
        assertEquals(listOf("oat milk"), shown())

        NoteStore.update(context) { notes -> notes.filterNot { it.id == 1L } }
        assertEquals(emptyList<String>(), shown())
    }

    @Test
    fun `the notification's unpin unpins the note`() {
        NoteStore.setPinned(context, 1, true)

        NotePinReceiver().onReceive(
            context,
            Intent(NotePinReceiver.ACTION_UNPIN).putExtra(NotePinReceiver.EXTRA_NOTE_ID, 1L)
        )

        assertFalse(NoteStore.load(context).any { it.pinned })
        assertEquals(emptyList<String>(), shown())
    }

    @Test
    fun `restore posts the pinned notes again`() {
        NoteStore.setPinned(context, 2, true)
        context.getSystemService(NotificationManager::class.java).cancelAll()

        NotePins.restore(context)

        assertEquals(listOf("eggs"), shown())
    }
}
