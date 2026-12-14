package de.raphtor.browser

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/**
 * Kurze Animationen nur ueber Deckkraft, Verschiebung und Groesse der Darstellung: das Layout (und damit die
 * Webseite) wird dabei nie neu berechnet. Die System-Einstellung "Animationen aus" wird automatisch beachtet.
 */
object Motion {
    private val slow = DecelerateInterpolator(2f)
    private val quick = AccelerateInterpolator(1.4f)

    /** Rueckmeldung beim Antippen (Welle). round = runde Flaeche fuer Symbol-Knoepfe. */
    fun touch(v: View, radiusDp: Int = 10, round: Boolean = false) {
        val mask = GradientDrawable().apply {
            setColor(Color.WHITE)
            if (round) shape = GradientDrawable.OVAL else cornerRadius = radiusDp * v.resources.displayMetrics.density
        }
        v.foreground = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, mask)
    }

    fun appear(v: View, dy: Float = 0f, ms: Long = 200, delay: Long = 0) {
        v.animate().cancel()
        v.alpha = 0f; v.translationY = dy
        v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(ms).setInterpolator(slow).withLayer().withEndAction(null).start()
    }

    fun vanish(v: View, dy: Float = 0f, ms: Long = 140, end: () -> Unit) {
        v.animate().cancel()
        v.animate().alpha(0f).translationY(dy).setStartDelay(0).setDuration(ms).setInterpolator(quick).withLayer().withEndAction { end() }.start()
    }

    /** Kurzes "Aufspringen", z. B. wenn sich die Zahl der Tabs aendert. */
    fun pop(v: View) {
        v.animate().cancel()
        v.scaleX = 0.7f; v.scaleY = 0.7f
        v.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(220).setInterpolator(OvershootInterpolator(2.5f)).withEndAction(null).start()
    }

    /** Zur Seite wischen zum Schliessen; Antippen und langes Druecken bleiben erhalten. */
    fun swipeAway(v: View, onGone: () -> Unit): View.OnTouchListener {
        val slop = ViewConfiguration.get(v.context).scaledTouchSlop
        var x = 0f; var y = 0f; var dragging = false
        var speed: android.view.VelocityTracker? = null
        val listener = View.OnTouchListener { view, ev ->
            // Bildschirm-Koordinaten, sonst zittert die Geschwindigkeit, weil sich die Ansicht mitbewegt
            val moved = MotionEvent.obtain(ev).apply { setLocation(ev.rawX, ev.rawY) }
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x = ev.rawX; y = ev.rawY; dragging = false
                    speed?.recycle(); speed = android.view.VelocityTracker.obtain().apply { addMovement(moved) }
                    moved.recycle(); false
                }
                MotionEvent.ACTION_MOVE -> {
                    speed?.addMovement(moved); moved.recycle()
                    val dx = ev.rawX - x
                    if (!dragging && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(ev.rawY - y) * 1.5f) {
                        dragging = true
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                        view.cancelLongPress(); view.isPressed = false
                    }
                    if (dragging) {
                        view.translationX = dx
                        view.alpha = (1f - Math.abs(dx) / view.width).coerceIn(0.2f, 1f)
                    }
                    dragging
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    speed?.addMovement(moved); moved.recycle()
                    val was = dragging; dragging = false
                    if (was) {
                        speed?.computeCurrentVelocity(1000)
                        val vx = speed?.xVelocity ?: 0f
                        val dx = view.translationX
                        val fling = Math.abs(vx) > 1500 * view.resources.displayMetrics.density / 2 && vx * dx > 0
                        if (ev.actionMasked == MotionEvent.ACTION_UP && (Math.abs(dx) > view.width * 0.4f || fling)) {
                            view.animate().translationX(Math.signum(dx) * view.width * 1.3f).alpha(0f).setStartDelay(0).setDuration(150)
                                .setInterpolator(quick).withEndAction { onGone() }.start()
                        } else {
                            view.animate().translationX(0f).alpha(1f).setStartDelay(0).setDuration(200).setInterpolator(slow).withEndAction(null).start()
                        }
                    }
                    speed?.recycle(); speed = null
                    was
                }
                else -> { moved.recycle(); dragging }
            }
        }
        v.setOnTouchListener(listener)
        return listener
    }
}
