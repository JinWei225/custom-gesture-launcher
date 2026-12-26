package dev.neffly.gesturelauncher.ui

import android.annotation.SuppressLint
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.viewpager2.widget.ViewPager2
import kotlin.math.abs

/**
 * The home screen's dock: the blank space under the gesture canvas. A tap on it is [onTap], a swipe
 * up from it is [onSwipeUp], a sideways drag pulls the pages along with the finger and lets go of
 * them as a launcher does, and touching and holding it is push-to-talk: [onHold] when the hold is
 * recognised, [onRelease] when that finger comes up.
 *
 * The pages are moved through the pager's fake drag rather than by letting the pager take the
 * touch: the dock lies over the pager, not inside it, so the pager never sees these touches.
 *
 * A tap goes through the strip's own click, which is also what TalkBack's double-tap and a
 * keyboard reach. (Lint can't see that from the touch listener, hence the suppression.)
 */
@SuppressLint("ClickableViewAccessibility")
class DockStrip(
    private val strip: View,
    private val pager: ViewPager2,
    /** Whether a hold means anything right now. When it doesn't, the strip takes no long press
     *  at all — no buzz for nothing, and the touch can still turn the page, which a long press
     *  would otherwise end. */
    private val canHold: () -> Boolean,
    /** Whether a tap or a swipe up means anything on the page in front. */
    private val canOpen: () -> Boolean,
    private val onTap: () -> Unit,
    private val onSwipeUp: () -> Unit,
    private val onHold: () -> Unit,
    private val onRelease: () -> Unit
) {

    private val swipeUpPx = SWIPE_UP_DP * strip.resources.displayMetrics.density

    private var downY = 0f

    private var dragging = false

    /** Set once a touch has shown itself to be vertical: it is left alone for its whole life
     *  rather than being picked up as a page drag when it later wanders sideways. */
    private var vertical = false

    /** The current touch became a hold. GestureDetector ignores movement from then on, so a hold
     *  that drifts sideways while the user talks never turns into a page drag. */
    private var holding = false

    private val detector = GestureDetector(strip.context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            vertical = false
            downY = e.y
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (canOpen()) strip.performClick()
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (vertical) return false
            // onScroll only starts past the touch slop, so a tap never nudges the pages. A touch
            // that is heading up or down when it first moves isn't a page turn.
            if (!dragging) {
                if (e1 != null && abs(e2.y - e1.y) > abs(e2.x - e1.x)) {
                    vertical = true
                    return false
                }
                dragging = pager.beginFakeDrag()
            }
            // distanceX is last-minus-current: a finger moving right gives a negative value, and
            // a positive fake drag moves the content right, toward the previous page.
            if (dragging) pager.fakeDragBy(-distanceX)
            return dragging
        }

        override fun onLongPress(e: MotionEvent) {
            holding = true
            strip.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onHold()
        }
    })

    init {
        strip.setOnClickListener { onTap() }
        strip.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) detector.setIsLongpressEnabled(canHold())
            detector.onTouchEvent(event)
            // Decided as the finger lifts, not on the way: the system takes a swipe up from the
            // navigation bar away from this window with a cancel, and that one is its Home.
            if (event.actionMasked == MotionEvent.ACTION_UP && vertical &&
                downY - event.y >= swipeUpPx && canOpen()
            ) onSwipeUp()
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                if (dragging) pager.endFakeDrag()
                dragging = false
                if (holding) {
                    holding = false
                    onRelease()
                }
            }
            true
        }
    }

    private companion object {
        /** How far up a swipe has to end from where it began, so a tap that slips isn't one. */
        const val SWIPE_UP_DP = 32f
    }
}
