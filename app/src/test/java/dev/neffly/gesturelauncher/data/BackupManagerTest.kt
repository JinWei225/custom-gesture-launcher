package dev.neffly.gesturelauncher.data

import android.content.Context
import dev.neffly.gesturelauncher.search.CommandKind
import dev.neffly.gesturelauncher.search.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupManagerTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private val backup = BackupData(
        matchThreshold = 0.9f,
        autoKeyboard = false,
        gestures = emptyList(),
        appTags = mapOf("pkg.a" to "theirs", "pkg.b" to "b"),
        fontScale = 1.25f,
        commandsOff = listOf("ALARM")
    )

    private fun setUpPhone() {
        AppTagStore.replaceAll(context, mapOf("pkg.a" to "mine", "pkg.c" to "c"))
        Prefs.setFontScale(context, 1.1f)
        Prefs.setCommands(context, CommandKind.ALL - CommandKind.ASK)
    }

    @Test
    fun `adding a backup keeps what is here and its settings`() {
        setUpPhone()
        BackupManager.apply(context, backup, replace = false)
        assertEquals(mapOf("pkg.a" to "theirs", "pkg.b" to "b", "pkg.c" to "c"), AppTagStore.allTags(context))
        assertEquals(1.1f, Prefs.fontScale(context))
        assertEquals(CommandKind.ALL - CommandKind.ASK, Prefs.commands(context))
    }

    @Test
    fun `replacing takes the backup's items and settings`() {
        setUpPhone()
        BackupManager.apply(context, backup, replace = true)
        assertEquals(backup.appTags, AppTagStore.allTags(context))
        assertEquals(1.25f, Prefs.fontScale(context))
        assertEquals(CommandKind.ALL - CommandKind.ALARM, Prefs.commands(context))
    }

    @Test
    fun `a command that is off has no row in search`() {
        assertEquals(1, SearchEngine.commands(context, "alarm 7am", emptyList()).size)
        Prefs.setCommands(context, CommandKind.ALL - CommandKind.ALARM)
        assertTrue(SearchEngine.commands(context, "alarm 7am", emptyList()).isEmpty())
        assertEquals(1, SearchEngine.commands(context, "timer 5", emptyList()).size)
    }
}
