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
    fun `learned names join the ones here, or replace them`() {
        val here = listOf(LearnedName("opinion", "pkg.a"), LearnedName("octane", "pkg.a"))
        val theirs = listOf(LearnedName("octane", "pkg.b"))
        LearnedNameStore.replaceAll(context, here)
        BackupManager.apply(context, backup.copy(learnedNames = theirs), replace = false)
        assertEquals(listOf(here[0], theirs[0]), LearnedNameStore.all(context))
        BackupManager.apply(context, backup.copy(learnedNames = theirs), replace = true)
        assertEquals(theirs, LearnedNameStore.all(context))
    }

    @Test
    fun `gestures and pie apps without their app are found, others aren't`() {
        fun gesture(id: String, pkg: String, action: GestureAction) =
            GestureMapping(id, pkg, "$pkg/$pkg.Main", id, listOf(listOf(SPoint(0f, 0f))), listOf(listOf(1)), action)
        val data = backup.copy(
            gestures = listOf(
                gesture("gone", "com.gone", GestureAction.LAUNCH_APP),
                gesture("here", context.packageName, GestureAction.LAUNCH_APP),
                gesture("drawer", "", GestureAction.OPEN_DRAWER)
            ),
            pieApps = listOf("com.gone/com.gone.Main")
        )
        val missing = BackupManager.missingApps(context, data)
        assertEquals(listOf("gone"), missing.gestures.map { it.id })
        assertEquals(data.pieApps, missing.pieApps)
        assertEquals("gone", PieStore.nameOfMissing(data.pieApps.single(), data.gestures))
        assertEquals("com.other", PieStore.nameOfMissing("com.other/.Main", data.gestures))
    }

    @Test
    fun `pie apps beyond the ring's size are counted`() {
        PieStore.replaceAll(context, List(10) { "mine$it/.Main" })
        val added = backup.copy(pieApps = listOf("mine0/.Main") + List(5) { "theirs$it/.Main" })
        assertEquals(3, BackupManager.apply(context, added, replace = false))
        assertEquals(PieStore.MAX_APPS, PieStore.all(context).size)
        assertEquals(0, BackupManager.apply(context, added, replace = true))
        assertEquals(added.pieApps, PieStore.all(context))
    }

    @Test
    fun `a command that is off has no row in search`() {
        assertEquals(1, SearchEngine.commands(context, "alarm 7am", emptyList()).size)
        Prefs.setCommands(context, CommandKind.ALL - CommandKind.ALARM)
        assertTrue(SearchEngine.commands(context, "alarm 7am", emptyList()).isEmpty())
        assertEquals(1, SearchEngine.commands(context, "timer 5", emptyList()).size)
    }
}
