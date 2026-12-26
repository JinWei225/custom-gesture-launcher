package dev.neffly.gesturelauncher.settings

import android.view.View
import android.view.ViewGroup
import com.google.android.material.appbar.MaterialToolbar
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.Prefs
import dev.neffly.gesturelauncher.ui.SettingsRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsPagesTest {

    private fun rows(activity: SettingsPageActivity): List<SettingsRow> {
        val list = activity.findViewById<ViewGroup>(R.id.settingsRows)
        return (0 until list.childCount).map(list::getChildAt).filterIsInstance<SettingsRow>()
    }

    @Test
    fun `every menu row opens the page it names, and every row there can be tapped`() {
        val hub = Robolectric.buildActivity(SettingsHubActivity::class.java).setup().get()
        val menu = rows(hub)
        assertEquals(7, menu.size)
        for (row in menu) {
            row.performClick()
            val intent = shadowOf(hub).nextStartedActivity
            @Suppress("UNCHECKED_CAST")
            val page = Class.forName(intent.component!!.className) as Class<out SettingsPageActivity>
            val opened = Robolectric.buildActivity(page).setup().get()
            assertEquals(row.title.text.toString(), opened.findViewById<MaterialToolbar>(R.id.toolbar).title.toString())
            assertTrue(rows(opened).isNotEmpty())
            rows(opened).filter { it.visibility == View.VISIBLE }.forEach {
                assertTrue("${it.title.text} does nothing", it.hasOnClickListeners())
                assertTrue("${it.title.text} says nothing", it.subtitle.text.isNotEmpty())
            }
        }
    }

    @Test
    fun `a switch saves its setting`() {
        val page = Robolectric.buildActivity(HomeSettingsActivity::class.java).setup().get()
        val row = page.findViewById<SettingsRow>(R.id.notesPageRow)
        val before = Prefs.notesPage(page)
        row.performClick()
        assertEquals(!before, Prefs.notesPage(page))
        assertEquals(!before, row.isChecked)
    }
}
