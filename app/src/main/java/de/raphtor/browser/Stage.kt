package de.raphtor.browser

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.view.View
import android.view.Window
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * Buehne fuer Uebergaenge: animiert wird immer ein Foto der Seite, nie der WebView selbst. Der laedt und zeichnet
 * darunter in Ruhe, deshalb bleiben die Bewegungen auch bei 120 Hz fluessig.
 */
class Stage(private val window: Window, private val host: FrameLayout, private val bg: Int) {
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val curve = PathInterpolator(0.2f, 0f, 0f, 1f) // schnell los, weich ankommen

    /** Lage einer Ansicht in Koordinaten der Buehne. */
    fun rectOf(v: View): Rect {
        val a = IntArray(2); val b = IntArray(2)
        v.getLocationInWindow(a); host.getLocationInWindow(b)
        return Rect(a[0] - b[0], a[1] - b[1], a[0] - b[0] + v.width, a[1] - b[1] + v.height)
    }

    /** Foto einer sichtbaren Ansicht (scale < 1: kleiner, dafuer viel schneller); done(null), wenn das nicht geht. */
    fun shoot(v: View, scale: Float = 1f, done: (Bitmap?) -> Unit) {
        if (v.width <= 0 || v.height <= 0 || !v.isAttachedToWindow) { done(null); return }
        try {
            val at = IntArray(2); v.getLocationInWindow(at)
            val bmp = Bitmap.createBitmap((v.width * scale).toInt(), (v.height * scale).toInt(), Bitmap.Config.ARGB_8888)
            android.view.PixelCopy.request(window, Rect(at[0], at[1], at[0] + v.width, at[1] + v.height), bmp,
                { r -> done(if (r == android.view.PixelCopy.SUCCESS) bmp else null) }, handler)
        } catch (e: Throwable) { done(null) }
    }

    /** Bild als eigene Ebene in der Groesse von area; es fuellt die Breite und beginnt oben. */
    fun layer(bmp: Bitmap, area: Rect): ImageView {
        val img = ImageView(host.context).apply {
            setImageBitmap(bmp); setBackgroundColor(bg)
            scaleType = ImageView.ScaleType.MATRIX
            imageMatrix = Matrix().apply { val s = area.width().toFloat() / bmp.width; setScale(s, s) }
            pivotX = 0f; pivotY = 0f
            translationX = area.left.toFloat(); translationY = area.top.toFloat()
        }
        host.addView(img, FrameLayout.LayoutParams(area.width(), area.height()))
        return img
    }

    /** Laesst das Bild von einer Flaeche zur anderen wachsen oder schrumpfen. full = Groesse der Ebene. */
    fun fly(img: ImageView, full: Rect, from: Rect, to: Rect, ms: Long = 280, end: () -> Unit) {
        val clip = Rect()
        fun frame(t: Float) {
            fun mix(a: Int, b: Int) = a + (b - a) * t
            val w = mix(from.width(), to.width())
            val s = w / full.width()
            img.scaleX = s; img.scaleY = s
            img.translationX = mix(from.left, to.left); img.translationY = mix(from.top, to.top)
            clip.set(0, 0, full.width(), (mix(from.height(), to.height()) / s).toInt())
            img.clipBounds = clip
        }
        frame(0f)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms; interpolator = curve
            addUpdateListener { frame(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(a: Animator) = end() })
            start()
        }
    }

    fun slide(v: View, toX: Float, ms: Long = 260, end: () -> Unit = {}) {
        v.animate().cancel()
        v.animate().translationX(toX).setStartDelay(0).setDuration(ms).setInterpolator(curve).withEndAction { end() }.start()
    }

    fun drop(v: View, fadeMs: Long = 90) {
        v.animate().alpha(0f).setStartDelay(0).setDuration(fadeMs).withLayer().withEndAction { host.removeView(v) }.start()
    }

    fun remove(v: View) = host.removeView(v)
    val busy get() = host.childCount > 0
    fun clear() = host.removeAllViews()
}
