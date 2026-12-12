package de.raphtor.browser

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** Einstellungen fuer das Suchfeld-Widget: hell oder dunkel, dazu Transparenz, mit Vorschau. */
class WidgetConfigActivity : Activity() {
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        val p = getSharedPreferences("raphtor_widget", MODE_PRIVATE)
        var dark = p.getInt("style_$id", 0) == 1
        var pct = p.getInt("alpha_$id", 100).coerceIn(10, 100)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF14121F.toInt()); setPadding(dp(20), dp(28), dp(20), dp(20)) }
        root.addView(TextView(this).apply { text = "Widget-Stil"; setTextColor(0xFFF2F2F8.toInt()); textSize = 22f; setTypeface(typeface, android.graphics.Typeface.BOLD) })

        // Vorschau auf farbigem Grund, damit die Transparenz sichtbar wird
        val stage = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF7C5CFF.toInt(), 0xFF1B8A6B.toInt(), 0xFFE06A3C.toInt())).apply { cornerRadius = dp(16).toFloat() }
        }
        val pill = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), 0, dp(6), 0) }
        val pillBg = GradientDrawable().apply { cornerRadius = dp(24).toFloat() }
        pill.background = pillBg
        pill.addView(ImageView(this).apply { setImageResource(R.mipmap.ic_launcher); layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)) })
        val hint = TextView(this).apply { text = "Suchen"; textSize = 14f; setPadding(dp(10), 0, 0, 0); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        pill.addView(hint)
        pill.addView(ImageView(this).apply { setImageResource(R.drawable.ic_mic); setPadding(dp(9), dp(9), dp(9), dp(9)); layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)) })
        pill.addView(ImageView(this).apply { setImageResource(R.drawable.ic_lens); setPadding(dp(9), dp(9), dp(9), dp(9)); layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)) })
        stage.addView(pill, FrameLayout.LayoutParams(-1, dp(48)).apply { gravity = Gravity.CENTER_VERTICAL; setMargins(dp(14), dp(34), dp(14), dp(34)) })
        root.addView(stage, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })

        val pctLabel = TextView(this).apply { setTextColor(0xFFB9B3D6.toInt()); textSize = 14f }
        fun refresh() {
            pillBg.setColor(if (dark) 0xFF1B1830.toInt() else Color.WHITE)
            pillBg.setStroke(dp(1), if (dark) 0x33FFFFFF else 0x1F000000)
            pillBg.alpha = pct * 255 / 100
            hint.setTextColor(if (dark) 0xFFB9B3D6.toInt() else 0xFF5F6368.toInt())
            pctLabel.text = "Deckkraft: $pct %" + if (pct < 100) "  (durchsichtiger)" else ""
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lateinit var bLight: TextView
        lateinit var bDark: TextView
        fun styleBtns() {
            for ((b, sel) in listOf(bLight to !dark, bDark to dark)) {
                b.background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(if (sel) 0xFF7C5CFF.toInt() else 0x22FFFFFF) }
            }
        }
        fun btn(t: String, d: Boolean) = TextView(this).apply {
            text = t; setTextColor(0xFFF2F2F8.toInt()); textSize = 16f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(4), 0, dp(4), 0) }
            setOnClickListener { dark = d; styleBtns(); refresh() }
        }
        bLight = btn("Hell", false); bDark = btn("Dunkel", true)
        row.addView(bLight); row.addView(bDark)
        root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })

        root.addView(pctLabel, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })
        root.addView(SeekBar(this).apply {
            max = 90; progress = pct - 10
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) { pct = v + 10; refresh() }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }, LinearLayout.LayoutParams(-1, -2))

        root.addView(TextView(this).apply {
            text = "Fertig"; setTextColor(Color.WHITE); textSize = 17f; gravity = Gravity.CENTER
            background = GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(0xFF7C5CFF.toInt()) }
            setOnClickListener {
                p.edit().putInt("style_$id", if (dark) 1 else 0).putInt("alpha_$id", pct).apply()
                SearchWidget.render(this@WidgetConfigActivity, AppWidgetManager.getInstance(this@WidgetConfigActivity), id)
                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                finish()
            }
        }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(28) })
        styleBtns(); refresh()
        setContentView(root)
    }
}
