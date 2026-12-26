package dev.neffly.gesturelauncher.ui

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.viewpager2.widget.ViewPager2
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/**
 * One blank strip tells four touches apart, with nothing on screen to aim at, so each must do its
 * own thing and nothing else — above all, a swipe the system takes for Home must open nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DockStripTest {

    private val swipeUp = arrayOf(100f to 40f, 100f to 20f, 101f to -10f, 102f to -40f)

    /** What the strip reports for a finger that lands on the first point, stays [restMillis], moves
     *  through the others, and ends in [end]. */
    private fun touch(
        vararg points: Pair<Float, Float>,
        onHomePage: Boolean = true,
        voiceOn: Boolean = true,
        restMillis: Long = 20,
        end: Int = MotionEvent.ACTION_UP,
    ): List<String> {
        val events = mutableListOf<String>()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val strip = View(activity)
        activity.setContentView(strip)
        DockStrip(
            strip, ViewPager2(activity),
            canHold = { voiceOn },
            canOpen = { onHomePage },
            onTap = { events += "tap" },
            onSwipeUp = { events += "swipe up" },
            onHold = { events += "hold" },
            onRelease = { events += "release" },
        )
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        val downTime = SystemClock.uptimeMillis()
        fun send(action: Int, point: Pair<Float, Float>) {
            val event = MotionEvent.obtain(
                downTime, SystemClock.uptimeMillis(), action, point.first, point.second, 0
            )
            strip.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, points.first())
        looper.idleFor(restMillis, TimeUnit.MILLISECONDS)
        for (point in points.drop(1)) {
            send(MotionEvent.ACTION_MOVE, point)
            looper.idleFor(16, TimeUnit.MILLISECONDS)
        }
        send(end, points.last())
        looper.idle()
        return events
    }

    @Test fun `a tap searches`() =
        assertEquals(listOf("tap"), touch(100f to 40f))

    @Test fun `a tap searches with voice off`() =
        assertEquals(listOf("tap"), touch(100f to 40f, voiceOn = false))

    @Test fun `a swipe up opens the drawer`() =
        assertEquals(listOf("swipe up"), touch(*swipeUp))

    @Test fun `a swipe up the system takes opens nothing`() =
        assertEquals(emptyList<String>(), touch(*swipeUp, end = MotionEvent.ACTION_CANCEL))

    @Test fun `a swipe up brought back down opens nothing`() =
        assertEquals(emptyList<String>(), touch(*swipeUp, 100f to 38f))

    @Test fun `a touch that slips a little opens nothing`() =
        assertEquals(emptyList<String>(), touch(100f to 40f, 100f to 20f))

    @Test fun `a swipe down opens nothing`() =
        assertEquals(emptyList<String>(), touch(100f to 0f, 100f to 60f))

    @Test fun `a sideways drag that ends higher opens nothing`() =
        assertEquals(emptyList<String>(), touch(100f to 40f, 200f to 38f, 300f to -40f))

    @Test fun `a hold talks until it is lifted, wherever it drifts`() =
        assertEquals(listOf("hold", "release"), touch(*swipeUp, restMillis = 900))

    @Test fun `on a side page only a hold does anything`() {
        assertEquals(emptyList<String>(), touch(100f to 40f, onHomePage = false))
        assertEquals(emptyList<String>(), touch(*swipeUp, onHomePage = false))
        assertEquals(listOf("hold", "release"), touch(100f to 40f, onHomePage = false, restMillis = 900))
    }
}
