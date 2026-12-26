package dev.neffly.gesturelauncher.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dev.neffly.gesturelauncher.R
import kotlin.math.roundToInt

/**
 * Every dialog in the launcher: the quick-search card's frosted glass, in the user's font. The
 * type and buttons come from ThemeOverlay.GestureLauncher.Dialog.
 *
 * Closed with [activity], so a dialog still up when its screen goes away — a rotation, or the
 * floating search closing itself — doesn't leak its window.
 */
class GlassDialog(private val activity: ComponentActivity) : MaterialAlertDialogBuilder(activity) {

    private val card = GradientDrawable().apply {
        val density = activity.resources.displayMetrics.density
        cornerRadius = CORNER_DP * density
        setStroke(density.roundToInt(), ContextCompat.getColor(activity, R.color.glass_stroke))
        setColor(Color.TRANSPARENT)
    }

    init {
        background = card
    }

    override fun show(): AlertDialog {
        val dialog = super.show()
        val window = dialog.window ?: return dialog
        val decor = window.decorView
        Glass.frost(window, decor, flatVeil = R.color.glass_dialog_flat) { veil -> card.setColor(veil) }

        // The title, message and buttons are built by AlertController, out of reach of the
        // activity's own font pass. Applied on every layout rather than once, because a list
        // dialog fills its rows from an adapter during layout. Cheap and idempotent: setTypeface
        // no-ops when the typeface is already the one being set, so this can't drive a loop.
        if (FontEngine.isCustom()) {
            FontEngine.applyTo(decor)
            decor.viewTreeObserver.addOnGlobalLayoutListener(
                ViewTreeObserver.OnGlobalLayoutListener { FontEngine.applyTo(decor) }
            )
        }

        val closeWithScreen = object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = dialog.dismiss()
        }
        activity.lifecycle.addObserver(closeWithScreen)
        dialog.setOnDismissListener { activity.lifecycle.removeObserver(closeWithScreen) }
        return dialog
    }

    private companion object {
        /** The quick-search card's. */
        const val CORNER_DP = 28f
    }
}
