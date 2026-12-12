package de.raphtor.browser

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Suchleiste fuer den Homescreen: Tippen = Suche, Mikrofon = Sprachsuche, Kamera = Bildersuche. Stil (hell/dunkel) und Transparenz je Widget. */
class SearchWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(ctx, mgr, id)
    }

    override fun onDeleted(ctx: Context, ids: IntArray) {
        val e = ctx.getSharedPreferences("raphtor_widget", Context.MODE_PRIVATE).edit()
        for (id in ids) { e.remove("style_$id"); e.remove("alpha_$id") }
        e.apply()
    }

    companion object {
        fun render(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val p = ctx.getSharedPreferences("raphtor_widget", Context.MODE_PRIVATE)
            val dark = p.getInt("style_$id", 0) == 1
            val pct = p.getInt("alpha_$id", 100).coerceIn(10, 100)
            val v = RemoteViews(ctx.packageName, R.layout.widget_search)
            v.setImageViewResource(R.id.w_bg, if (dark) R.drawable.widget_bg_dark else R.drawable.widget_bg)
            v.setInt(R.id.w_bg, "setImageAlpha", pct * 255 / 100)
            v.setTextColor(R.id.w_search, if (dark) 0xFFB9B3D6.toInt() else 0xFF5F6368.toInt())
            fun pi(action: String, code: Int) = PendingIntent.getActivity(
                ctx, code,
                Intent(ctx, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val search = pi(ACT_SEARCH, 1)
            v.setOnClickPendingIntent(R.id.w_root, search)
            v.setOnClickPendingIntent(R.id.w_pill, search)
            v.setOnClickPendingIntent(R.id.w_logo, search)
            v.setOnClickPendingIntent(R.id.w_search, search)
            v.setOnClickPendingIntent(R.id.w_mic, pi(ACT_VOICE, 2))
            v.setOnClickPendingIntent(R.id.w_lens, pi(ACT_LENS, 3))
            mgr.updateAppWidget(id, v)
        }
    }
}
