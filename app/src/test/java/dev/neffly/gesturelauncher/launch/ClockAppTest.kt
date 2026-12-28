package dev.neffly.gesturelauncher.launch

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.provider.AlarmClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClockAppTest {

    private val app = RuntimeEnvironment.getApplication()

    @Before
    fun missingActivitiesThrow() = shadowOf(app).checkActivities(true)

    @Test
    fun `opens the clock from its launcher icon, not its alarms entry point`() {
        val icon = install("org.clock", "Main", Intent.ACTION_MAIN, Intent.CATEGORY_LAUNCHER)
        install("org.clock", "HandleApiCalls", AlarmClock.ACTION_SHOW_ALARMS, Intent.CATEGORY_DEFAULT)

        assertTrue(ClockApp.open(app))

        assertEquals(icon, shadowOf(app).nextStartedActivity.component)
    }

    @Test
    fun `a known clock that does not answer the alarms intent still opens`() {
        val icon = install("com.miui.clock", "Main", Intent.ACTION_MAIN, Intent.CATEGORY_LAUNCHER)

        assertTrue(ClockApp.open(app))

        assertEquals(icon, shadowOf(app).nextStartedActivity.component)
    }

    @Test
    fun `reports when there is no clock app`() = assertFalse(ClockApp.open(app))

    private fun install(pkg: String, name: String, action: String, category: String): ComponentName {
        val component = ComponentName(pkg, "$pkg.$name")
        shadowOf(app.packageManager).addActivityIfNotPresent(component)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            component,
            IntentFilter(action).apply { addCategory(category) }
        )
        return component
    }
}
