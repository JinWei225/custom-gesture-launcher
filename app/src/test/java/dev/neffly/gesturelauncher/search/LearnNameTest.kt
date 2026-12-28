package dev.neffly.gesturelauncher.search

import android.content.ComponentName
import android.content.Context
import android.os.Process
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.textfield.TextInputEditText
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.LearnedName
import dev.neffly.gesturelauncher.data.LearnedNameStore
import dev.neffly.gesturelauncher.drawer.AppInfo
import dev.neffly.gesturelauncher.drawer.AppRepository
import dev.neffly.gesturelauncher.voice.VoiceQuery
import dev.neffly.gesturelauncher.voice.VoiceQuery.Resolution
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h800dp")
class LearnNameTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private fun app(label: String) = AppInfo(
        label, "pkg.${label.lowercase()}", ComponentName("pkg.${label.lowercase()}", "pkg.Main"), Process.myUserHandle()
    )

    @Test
    fun `picking the app a misheard name was for makes it open that app`() {
        val apps = listOf(app("Obtainium"), app("Spotify"))
        // As a finished scan leaves it; the test runtime has no launchable apps to scan.
        ReflectionHelpers.setField(AppRepository, "cache", apps)
        ReflectionHelpers.setField(AppRepository, "cacheFromDisk", false)
        val heard = VoiceQuery.resolve(listOf("open opinion"), apps) as Resolution.Search

        val window = Robolectric.buildActivity(QuickSearchActivity::class.java, QuickSearchActivity.intent(context, heard))
            .setup().get()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals("web opinion", window.findViewById<TextInputEditText>(R.id.searchInput).text.toString())
        val list = window.findViewById<RecyclerView>(R.id.resultList)
        fun row() = (0 until list.childCount).map(list::getChildAt)
            .find { it.findViewById<TextView>(R.id.appLabel)?.text?.toString() == "Obtainium" }
        // The list works out what changed on another thread before it shows the new rows.
        val deadline = System.currentTimeMillis() + 5_000
        while (row() == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        }
        row()!!.performClick()

        assertEquals(listOf(LearnedName("opinion", "pkg.obtainium")), LearnedNameStore.all(context))
        assertEquals(
            Resolution.Launch(apps.single { it.label == "Obtainium" }),
            VoiceQuery.resolve(listOf("open opinion"), apps, learned = LearnedNameStore.all(context))
        )
    }
}
