package dev.neffly.gesturelauncher.notes

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import dev.neffly.gesturelauncher.MainActivity
import dev.neffly.gesturelauncher.R

/**
 * The notifications of pinned notes, one each, told apart by a tag made from the note's id.
 *
 * Ongoing, so "clear all" leaves them alone. Android 14 and up still lets one be swiped away, and
 * that unpins its note, as the Unpin button does: what the notes page calls pinned is what is in
 * the shade.
 */
object NotePins {

    private const val CHANNEL = "pinned_notes"

    /** False while the user has this app's notifications, or this kind of them, turned off. */
    fun canPost(context: Context): Boolean {
        val manager = manager(context)
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Posts every pinned note: a restart of the phone or an update of the app clears them. */
    fun restore(context: Context) =
        NoteStore.load(context).filter { it.pinned }.forEach { post(context, it) }

    /** Brings the shade from the notes of [before] to those of [after]. */
    fun update(context: Context, before: List<Note>, after: List<Note>) {
        val shown = before.filter { it.pinned }
        val wanted = after.filter { it.pinned }
        val wantedIds = wanted.mapTo(HashSet()) { it.id }
        shown.filter { it.id !in wantedIds }.forEach { cancel(context, it.id) }
        wanted.filter { it !in shown }.forEach { post(context, it) }
    }

    fun cancel(context: Context, id: Long) = manager(context).cancel(id.toString(), 0)

    private fun post(context: Context, note: Note) {
        val manager = manager(context)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.note_pin_channel),
                // Shows in the shade without a sound or a pop-up: the user just wrote it.
                NotificationManager.IMPORTANCE_LOW
            )
        )
        // The data is never read; it makes each note's PendingIntents distinct from the others'.
        val data = Uri.parse("note:${note.id}")
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java)
                .setData(data)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_SHOW_NOTES, true),
            PendingIntent.FLAG_IMMUTABLE
        )
        val unpin = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, NotePinReceiver::class.java)
                .setAction(NotePinReceiver.ACTION_UNPIN)
                .setData(data)
                .putExtra(NotePinReceiver.EXTRA_NOTE_ID, note.id),
            PendingIntent.FLAG_IMMUTABLE
        )
        val icon = Icon.createWithResource(context, R.drawable.ic_pin)
        manager.notify(
            note.id.toString(), 0,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(icon)
                // As the title, the note takes the app name's place while collapsed. Expanded,
                // it wraps in full as the body instead, under a header Android always draws.
                .setContentTitle(note.text)
                .setStyle(Notification.BigTextStyle().setBigContentTitle("").bigText(note.text))
                .setWhen(note.id)
                .setShowWhen(true)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .setDeleteIntent(unpin)
                .addAction(
                    Notification.Action.Builder(icon, context.getString(R.string.note_unpin), unpin)
                        .build()
                )
                .build()
        )
    }

    private fun manager(context: Context) =
        context.getSystemService(NotificationManager::class.java)
}

/**
 * A pinned note's Unpin button and swipe. Also declared for an app update, which clears the
 * notifications: receiving it starts the process, and App.onCreate posts them again. A reboot
 * needs nothing here, as Android starts the default launcher by itself.
 */
class NotePinReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_UNPIN) return
        val id = intent.getLongExtra(EXTRA_NOTE_ID, 0)
        NoteStore.setPinned(context, id, false)
        // Also when the store no longer has the note, so no notification can get stuck.
        NotePins.cancel(context, id)
    }

    companion object {
        const val ACTION_UNPIN = "dev.neffly.gesturelauncher.UNPIN_NOTE"
        const val EXTRA_NOTE_ID = "note_id"
    }
}
