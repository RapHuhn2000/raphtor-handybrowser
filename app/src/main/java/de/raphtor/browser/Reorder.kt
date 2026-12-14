package de.raphtor.browser

import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView

/** Lange druecken, an eine andere Stelle ziehen, loslassen. base = weitere Beruehrungs-Logik (Wegwischen). */
object Reorder {
    fun attach(v: View, base: View.OnTouchListener?, targets: () -> List<View>, drop: (View) -> Unit) {
        var dragging = false
        var x = 0f; var y = 0f; var lastX = 0f; var lastY = 0f; var scrolled = 0
        var hover: View? = null
        val raised = ArrayList<View>()

        fun scroller(): ScrollView? { var p = v.parent; while (p != null && p !is ScrollView) p = p.parent; return p as? ScrollView }
        fun under(rx: Float, ry: Float): View? = targets().firstOrNull { t ->
            if (t === v || !t.isShown) return@firstOrNull false
            val at = IntArray(2); t.getLocationOnScreen(at)
            rx >= at[0] && rx <= at[0] + t.width && ry >= at[1] && ry <= at[1] + t.height
        }
        fun mark(t: View?) {
            if (t === hover) return
            hover?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(120)?.start()
            t?.animate()?.scaleX(0.92f)?.scaleY(0.92f)?.setDuration(120)?.start()
            hover = t
        }
        fun move() {
            v.translationX = lastX - x
            v.translationY = lastY - y + ((scroller()?.scrollY ?: 0) - scrolled)
        }
        val autoScroll = object : Runnable {
            override fun run() {
                if (!dragging || !v.isAttachedToWindow) return
                val s = scroller() ?: return
                val at = IntArray(2); s.getLocationOnScreen(at)
                val zone = 72 * v.resources.displayMetrics.density
                val step = when { lastY < at[1] + zone -> -18; lastY > at[1] + s.height - zone -> 18; else -> 0 }
                if (step != 0) { s.scrollBy(0, step); move(); mark(under(lastX, lastY)) }
                v.postOnAnimation(this)
            }
        }
        fun finish() {
            dragging = false
            mark(null)
            v.animate().cancel()
            v.translationX = 0f; v.translationY = 0f; v.scaleX = 1f; v.scaleY = 1f; v.alpha = 1f
            raised.forEach { it.translationZ = 0f }; raised.clear()
        }

        v.setOnLongClickListener {
            dragging = true
            scrolled = scroller()?.scrollY ?: 0
            v.parent?.requestDisallowInterceptTouchEvent(true)
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            var p: View = v // ueber Nachbarn zeichnen, auch ueber Zeilen darunter
            while (p !is ScrollView) {
                p.translationZ = 24f; raised.add(p)
                val parent = p.parent as? ViewGroup ?: break
                parent.clipChildren = false; p = parent
            }
            v.animate().scaleX(1.06f).scaleY(1.06f).alpha(0.9f).setDuration(120).start()
            v.postOnAnimation(autoScroll)
            true
        }
        v.setOnTouchListener { view, ev ->
            lastX = ev.rawX; lastY = ev.rawY
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) { x = lastX; y = lastY }
            if (!dragging) return@setOnTouchListener base?.onTouch(view, ev) ?: false
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> { move(); mark(under(lastX, lastY)) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val target = if (ev.actionMasked == MotionEvent.ACTION_UP) under(lastX, lastY) else null
                    finish()
                    view.isPressed = false
                    target?.let { drop(it) }
                }
            }
            true
        }
    }
}
