package dev.neffly.gesturelauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import kotlin.math.abs

/**
 * A screen that is put away by pulling it down: it follows the finger, and calls [onClose] when it
 * is let go far enough down or with a downward flick. Anything less and it settles back.
 *
 * A pull starts anywhere above [list], or on the list itself while that is already at its top —
 * otherwise the same movement is the user scrolling back up. Which of the two it is gets decided
 * where the finger lands, so a scroll that reaches the top doesn't carry on into closing.
 */
class PullToCloseLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    /** The scrolling content, a descendant of this view. */
    lateinit var list: View
    lateinit var onClose: () -> Unit

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val density = resources.displayMetrics.density
    private var velocity: VelocityTracker? = null

    // Screen coordinates: this view moves under the finger, taking its own with it.
    private var downX = 0f
    private var downY = 0f
    private var canPull = false
    private var pulling = false

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        track(event)
        return pulling
    }

    /** Reached once a pull has been taken from the views below, and for a touch none of them wanted. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        track(event)
        return true
    }

    private fun track(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                canPull = event.y < listTop() || !list.canScrollVertically(-1)
                pulling = false
                velocity?.recycle()
                velocity = VelocityTracker.obtain()
                recordVelocity(event)
            }
            MotionEvent.ACTION_MOVE -> {
                recordVelocity(event)
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (canPull && !pulling) {
                    if (dy > touchSlop && dy > abs(dx)) {
                        pulling = true
                        animate().cancel()
                    } else if (abs(dx) > touchSlop || dy < -touchSlop) {
                        // A swipe across a row, or a scroll down the list: theirs to the end.
                        canPull = false
                    }
                }
                if (pulling) translationY = (dy - touchSlop).coerceAtLeast(0f)
            }
            // A second finger makes it something other than a pull.
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> release(mayClose = false)
            MotionEvent.ACTION_UP -> release(mayClose = true)
        }
    }

    private fun release(mayClose: Boolean) {
        velocity?.computeCurrentVelocity(1000)
        val speed = velocity?.yVelocity ?: 0f
        velocity?.recycle()
        velocity = null
        canPull = false
        if (!pulling) return
        pulling = false
        val flickedDown = speed > FLICK_DP_PER_SECOND * density
        val farEnough = translationY > height * CLOSE_FRACTION && speed > -FLICK_DP_PER_SECOND * density
        if (mayClose && (flickedDown || farEnough)) {
            onClose()
        } else {
            animate().translationY(0f).setDuration(SETTLE_MILLIS).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private fun recordVelocity(event: MotionEvent) {
        val onScreen = MotionEvent.obtain(event)
        onScreen.setLocation(event.rawX, event.rawY)
        velocity?.addMovement(onScreen)
        onScreen.recycle()
    }

    private fun listTop(): Int = Rect().also { offsetDescendantRectToMyCoords(list, it) }.top

    private companion object {
        /** How far down, as a share of the screen's height, closes it without a flick. */
        const val CLOSE_FRACTION = 0.2f
        const val FLICK_DP_PER_SECOND = 600f
        const val SETTLE_MILLIS = 200L
    }
}
