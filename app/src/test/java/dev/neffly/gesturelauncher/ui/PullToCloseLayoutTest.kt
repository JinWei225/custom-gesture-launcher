package dev.neffly.gesturelauncher.ui

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PullToCloseLayoutTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private var scrolled = false
    private var closed = 0
    private val layout = PullToCloseLayout(context)

    @Before
    fun setUp() {
        layout.orientation = LinearLayout.VERTICAL
        layout.addView(View(context), LinearLayout.LayoutParams(400, HEADER))
        val list = object : View(context) {
            override fun canScrollVertically(direction: Int) = scrolled
        }
        list.isClickable = true
        layout.addView(list, LinearLayout.LayoutParams(400, 900))
        layout.list = list
        layout.onClose = { closed++ }
        layout.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY)
        )
        layout.layout(0, 0, 400, 1000)
    }

    /** A slow drag, so only its distance can close the screen. */
    private fun drag(fromY: Float, dx: Float, dy: Float) {
        fun send(action: Int, step: Int) {
            val event = MotionEvent.obtain(0, step * 100L, action, 50f + dx * step / 10, fromY + dy * step / 10, 0)
            layout.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, 0)
        for (step in 1..10) send(MotionEvent.ACTION_MOVE, step)
        send(MotionEvent.ACTION_UP, 10)
    }

    @Test
    fun `pulling down a list at its top closes`() {
        drag(HEADER + 100f, dx = 0f, dy = 500f)
        assertEquals(1, closed)
    }

    @Test
    fun `a scrolled list keeps the drag, but the header still closes`() {
        scrolled = true
        drag(HEADER + 100f, dx = 0f, dy = 500f)
        assertEquals(0, closed)
        drag(10f, dx = 0f, dy = 500f)
        assertEquals(1, closed)
    }

    @Test
    fun `a short pull, a sideways swipe and an upward drag do not close`() {
        drag(HEADER + 100f, dx = 0f, dy = 60f)
        drag(HEADER + 100f, dx = 300f, dy = 200f)
        drag(HEADER + 600f, dx = 0f, dy = -500f)
        assertEquals(0, closed)
    }

    private companion object {
        const val HEADER = 100
    }
}
