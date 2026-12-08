package de.raphtor.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.widget.ImageView
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.view.MotionEvent
import java.io.File
import javax.crypto.Cipher

private const val START = "file:///android_asset/start.html"
private const val BG = 0xFF14121F.toInt()
private const val BAR = 0xFF1B1830.toInt()
private const val ACCENT = 0xFF7C5CFF.toInt()
private const val TEXT = 0xFFF2F2F8.toInt()
private const val SUB = 0xFFB9B3D6.toInt()
private const val ACCENT_LIGHT = 0xFFA18BFF.toInt()

class Tab(val web: WebView) {
    var title: String = "Neuer Tab"
    var url: String = START
    var thumb: Bitmap? = null
}

/** Beendet den Hauptprozess und startet die App neu (noetig zum Profilwechsel, da WebView-Daten pro Prozess festliegen). */
class RestartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pid = intent.getIntExtra("pid", -1)
        if (pid > 0) android.os.Process.killProcess(pid)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
        android.os.Process.killProcess(android.os.Process.myPid())
    }
}

class MainActivity : Activity() {
    private var profile = "Standard"
    private val tabs = ArrayList<Tab>()
    private var current: Tab? = null
    private lateinit var content: FrameLayout
    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private lateinit var tabCount: TextView
    private lateinit var overlayHost: FrameLayout
    private var overlayView: View? = null
    private var swipeEdge = 0
    private var swipeX = 0f
    private var swipeY = 0f
    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        profile = globalPrefs().getString("profile", "Standard") ?: "Standard"
        if (profile != "Standard") try { WebView.setDataDirectorySuffix(profile.replace(' ', '_')) } catch (e: Exception) { /* WebView schon benutzt */ }
        buildUi()
        Blocker.enabled = prefs().getBoolean("adblock", true)
        Vault.init(if (profile == "Standard") filesDir else File(filesDir, "profile_" + profile.replace(' ', '_')).apply { mkdirs() })
        val saved = prefs().getString("tabs", null)
        val urls = saved?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
        if (urls.isEmpty()) newTab(START) else urls.forEach { newTab(it) }
        handleIntent(intent)
        val lastCheck = globalPrefs().getLong("lastUpdateCheck", 0L)
        if (System.currentTimeMillis() - lastCheck > 12L * 3600 * 1000) {
            globalPrefs().edit().putLong("lastUpdateCheck", System.currentTimeMillis()).apply()
            checkUpdate(false)
        }
        val f = android.content.IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(dlReceiver, f, Context.RECEIVER_EXPORTED) else registerReceiver(dlReceiver, f)
    }

    override fun onDestroy() {
        try { unregisterReceiver(dlReceiver) } catch (e: Exception) { /* egal */ }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        val d = i?.data ?: return
        if (i.action == Intent.ACTION_VIEW) newTab(d.toString())
    }

    override fun onPause() {
        super.onPause()
        saveTabs(false)
    }

    private fun saveTabs(commit: Boolean) {
        val e = prefs().edit().putString("tabs", tabs.joinToString("\n") { it.web.url ?: it.url })
        if (commit) e.commit() else e.apply()
        CookieManager.getInstance().flush()
    }

    private fun globalPrefs() = getSharedPreferences("raphtor_global", MODE_PRIVATE)

    // ---------- Oberflaeche ----------
    private fun flat(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun iconButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; setTextColor(TEXT); textSize = 18f; isAllCaps = false
        background = null; minWidth = 0; minimumWidth = 0
        layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
        setOnClickListener { onClick() }
    }

    private fun roundBtn(label: String, size: Int = 18, onClick: () -> Unit) = TextView(this).apply {
        text = label; setTextColor(TEXT); textSize = size.toFloat(); gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)); setOnClickListener { onClick() }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(BAR); setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        top.addView(roundBtn("\u2302", 22) { current?.web?.loadUrl(START) })
        address = EditText(this).apply {
            setSingleLine(); hint = "Mit Google suchen oder Adresse eingeben"
            setHintTextColor(SUB); setTextColor(TEXT); textSize = 15f
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            background = flat(0x22FFFFFF, 22); setPadding(dp(16), 0, dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
            setSelectAllOnFocus(true)
            setOnEditorActionListener { v, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_GO || (event?.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    go(v.text.toString()); hideKeyboard(); v.clearFocus(); true
                } else false
            }
        }
        top.addView(address)
        tabCount = roundBtn("1", 13) { showTabs() }.apply {
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply { setColor(Color.TRANSPARENT); setStroke(dp(2), TEXT); cornerRadius = dp(8).toFloat() }
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { setMargins(dp(9), dp(7), dp(9), dp(7)) }
        }
        top.addView(tabCount)
        top.addView(roundBtn("\u22EE", 22) { showMenu() })
        root.addView(top, LinearLayout.LayoutParams(-1, -2))

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; visibility = View.INVISIBLE
            progressDrawable.setTint(ACCENT)
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, dp(3)))

        content = FrameLayout(this).apply { setBackgroundColor(BG) }
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        overlayHost = FrameLayout(this)
        val frame = FrameLayout(this)
        frame.addView(root, FrameLayout.LayoutParams(-1, -1))
        frame.addView(overlayHost, FrameLayout.LayoutParams(-1, -1))
        setContentView(frame)
    }

    // ---------- Vollbild-Fenster (Tabs, Downloads) ----------
    private fun showOverlay(title: String, body: View, actions: List<Pair<String, () -> Unit>> = emptyList()) {
        closeOverlay(); hideKeyboard()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG); isClickable = true }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(BAR); setPadding(dp(16), dp(6), dp(4), dp(6)) }
        head.addView(TextView(this).apply {
            text = title; setTextColor(TEXT); textSize = 18f; setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
        })
        for ((label, fn) in actions) head.addView(TextView(this).apply {
            text = label; setTextColor(ACCENT_LIGHT); textSize = 14f; gravity = Gravity.CENTER; setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(-2, dp(44)); setOnClickListener { fn() }
        })
        head.addView(roundBtn("\u2715") { closeOverlay() })
        box.addView(head, LinearLayout.LayoutParams(-1, -2))
        box.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        overlayHost.addView(box, FrameLayout.LayoutParams(-1, -1))
        overlayView = box
    }

    private fun closeOverlay() { overlayView?.let { overlayHost.removeView(it) }; overlayView = null }

    // ---------- Tab-Vorschau ----------
    private fun capture(t: Tab) {
        val w = t.web
        if (w.width <= 0 || w.height <= 0 || w.parent == null) return
        try {
            val tw = 360; val th = 450
            val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp); c.drawColor(BG)
            val sc = tw.toFloat() / w.width
            c.scale(sc, sc); w.draw(c)
            t.thumb = bmp
        } catch (e: Throwable) { /* keine Vorschau */ }
    }

    private fun tabTitle(t: Tab) = if (t.url == START) "Startseite" else t.title.ifBlank { t.url }

    private fun thumbView(t: Tab): ImageView = ImageView(this).apply {
        setBackgroundColor(BG); scaleType = ImageView.ScaleType.MATRIX
        val b = t.thumb
        if (b != null) {
            setImageBitmap(b)
            addOnLayoutChangeListener { v, l, _, r, _, _, _, _, _ ->
                if (r - l > 0) { val sc = (r - l).toFloat() / b.width; (v as ImageView).imageMatrix = Matrix().apply { setScale(sc, sc) } }
            }
        }
    }

    private fun tabCard(t: Tab, thumbH: Int): FrameLayout {
        val card = FrameLayout(this).apply {
            background = flat(BAR, 14).also { if (t === current) it.setStroke(dp(2), ACCENT) }
            clipToOutline = true
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), 0, 0, 0) }
        head.addView(TextView(this).apply {
            text = tabTitle(t); setTextColor(TEXT); textSize = 13f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        head.addView(roundBtn("\u2715", 14) { closeTab(t); showTabs() }.apply { layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)) })
        col.addView(head, LinearLayout.LayoutParams(-1, dp(36)))
        col.addView(thumbView(t), LinearLayout.LayoutParams(-1, thumbH))
        card.addView(col)
        card.setOnClickListener { selectTab(t); closeOverlay() }
        return card
    }

    private fun tabsBody(): View {
        val mode = globalPrefs().getString("tabview", "raster")
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(10), dp(10), dp(24)) }
        when (mode) {
            "raster" -> tabs.chunked(2).forEach { pair ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                pair.forEach { t -> row.addView(tabCard(t, dp(200)), LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) }) }
                if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                box.addView(row, LinearLayout.LayoutParams(-1, -2))
            }
            "karten" -> tabs.forEachIndexed { i, t ->
                val h = dp(270)
                box.addView(tabCard(t, h - dp(36)), LinearLayout.LayoutParams(-1, h).apply { if (i > 0) topMargin = -dp(195) })
            }
            else -> tabs.forEach { t ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(8), dp(4), dp(8))
                    background = flat(BAR, 12).also { if (t === current) it.setStroke(dp(2), ACCENT) } }
                row.addView(thumbView(t), LinearLayout.LayoutParams(dp(64), dp(80)))
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(4), 0); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
                col.addView(TextView(this).apply { text = tabTitle(t); setTextColor(TEXT); textSize = 15f; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
                col.addView(TextView(this).apply { text = if (t.url == START) "" else t.url; setTextColor(SUB); textSize = 12f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                row.addView(col)
                row.addView(roundBtn("\u2715", 16) { closeTab(t); showTabs() })
                row.setOnClickListener { selectTab(t); closeOverlay() }
                box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            }
        }
        return ScrollView(this).apply { addView(box) }
    }

    private fun showTabs() {
        current?.let { capture(it) }
        showOverlay("Tabs (${tabs.size})", tabsBody(), listOf("+ Neuer Tab" to { closeOverlay(); newTab(START) }))
    }

    private fun tabViewLabel() = when (globalPrefs().getString("tabview", "raster")) { "karten" -> "Karten"; "raster" -> "Raster"; else -> "Liste" }

    private fun chooseTabView() {
        val keys = arrayOf("liste", "karten", "raster")
        var sel = keys.indexOf(globalPrefs().getString("tabview", "raster")).coerceAtLeast(0)
        darkDialog().setTitle("Anzeige der offenen Tabs")
            .setSingleChoiceItems(arrayOf("Liste", "Karten", "Raster"), sel) { _, i -> sel = i }
            .setPositiveButton("OK") { _, _ -> globalPrefs().edit().putString("tabview", keys[sel]).apply() }
            .setNegativeButton("Abbrechen", null).show()
    }

    // ---------- Updates (GitHub-Releases; installiert wird erst nach deiner Bestaetigung durch Android) ----------
    private val UPDATE_API = "https://api.github.com/repos/RapHuhn2000/raphtor-handybrowser/releases/latest"
    private val UPDATE_PREFIX = "https://github.com/RapHuhn2000/raphtor-handybrowser/"
    private var updateDlId = -1L

    private fun verNum(v: String) = v.trim().removePrefix("v").removePrefix("V").split(".").map { it.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: 0 }
    private fun isNewer(a: String, b: String): Boolean {
        val x = verNum(a); val y = verNum(b)
        for (i in 0 until maxOf(x.size, y.size)) { val p = x.getOrElse(i) { 0 }; val q = y.getOrElse(i) { 0 }; if (p != q) return p > q }
        return false
    }
    private fun installedVersion() = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "0" } catch (e: Exception) { "0" }

    private fun checkUpdate(manual: Boolean) {
        Thread {
            try {
                val c = java.net.URL(UPDATE_API).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 8000; c.setRequestProperty("Accept", "application/vnd.github+json")
                if (c.responseCode != 200) throw Exception("HTTP " + c.responseCode)
                val j = org.json.JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                val tag = j.optString("tag_name"); val notes = j.optString("body"); val page = j.optString("html_url")
                var apk = ""
                val assets = j.optJSONArray("assets")
                if (assets != null) for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk", true)) { apk = a.optString("browser_download_url"); break }
                }
                runOnUiThread {
                    val now = installedVersion()
                    if (tag.isNotEmpty() && isNewer(tag, now)) {
                        darkDialog().setTitle("Update verfügbar")
                            .setMessage("Version ${tag.removePrefix("v")} ist verfügbar (installiert: $now).\n\n" + notes.take(500))
                            .setPositiveButton("Herunterladen") { _, _ ->
                                if (apk.startsWith(UPDATE_PREFIX)) startUpdateDownload(apk, tag)
                                else if (page.startsWith(UPDATE_PREFIX)) newTab(page)
                            }.setNegativeButton("Später", null).show()
                    } else if (manual) toast("Du hast die aktuelle Version ($now).")
                }
            } catch (e: Exception) {
                if (manual) runOnUiThread { toast("Update-Prüfung fehlgeschlagen: " + (e.message ?: "")) }
            }
        }.start()
    }

    private fun startUpdateDownload(url: String, tag: String) {
        try {
            val name = "Raphtor-" + tag.removePrefix("v").replace(Regex("[^0-9A-Za-z.\\-]"), "") + ".apk"
            val r = DownloadManager.Request(Uri.parse(url)).setTitle(name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            updateDlId = (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(r)
            toast("Update wird geladen … Danach fragt Android, ob es installiert werden soll.")
        } catch (e: Exception) { toast("Download fehlgeschlagen") }
    }

    private fun installUpdate(id: Long) {
        try {
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val uri = dm.getUriForDownloadedFile(id) ?: return
            if (!packageManager.canRequestPackageInstalls()) {
                toast("Bitte erlaube Raphtor einmalig, Apps zu installieren, und tippe danach die Download-Benachrichtigung an.")
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                return
            }
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { toast("Installation konnte nicht gestartet werden") }
    }

    // ---------- Wischen vom Rand: links = zurueck, rechts = vor ----------
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (overlayView == null) when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val w = resources.displayMetrics.widthPixels
                swipeEdge = when { ev.rawX < dp(28) -> 1; ev.rawX > w - dp(28) -> 2; else -> 0 }
                swipeX = ev.rawX; swipeY = ev.rawY
            }
            MotionEvent.ACTION_UP -> {
                if (swipeEdge != 0) {
                    val dx = ev.rawX - swipeX; val dy = ev.rawY - swipeY
                    if (Math.abs(dx) > dp(90) && Math.abs(dy) < Math.abs(dx) / 2) {
                        val w = current?.web
                        if (swipeEdge == 1 && dx > 0 && w != null && w.canGoBack()) w.goBack()
                        else if (swipeEdge == 2 && dx < 0 && w != null && w.canGoForward()) w.goForward()
                    }
                }
                swipeEdge = 0
            }
            MotionEvent.ACTION_CANCEL -> swipeEdge = 0
        }
        return super.dispatchTouchEvent(ev)
    }

    // ---------- Downloads als eigenes Fenster ----------
    private class DlRow(val id: Long, val name: String, val status: Int, val total: Long, val done: Long, val mime: String, val time: Long)

    private fun showDownloads() {
        val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val rows = ArrayList<DlRow>()
        try {
            dm.query(DownloadManager.Query()).use { c ->
                while (c.moveToNext()) rows.add(DlRow(
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)),
                    c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)) ?: "Datei",
                    c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                    c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE)) ?: "",
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP))))
            }
        } catch (e: Exception) { /* leer */ }
        rows.sortByDescending { it.time }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(10), dp(10), dp(24)) }
        if (rows.isEmpty()) box.addView(TextView(this).apply { text = "Noch keine Downloads."; setTextColor(SUB); setPadding(dp(8), dp(16), dp(8), dp(8)) })
        for (r in rows) {
            val state = when (r.status) {
                DownloadManager.STATUS_SUCCESSFUL -> "Fertig \u00B7 " + android.text.format.Formatter.formatShortFileSize(this, r.total)
                DownloadManager.STATUS_FAILED -> "Fehlgeschlagen"
                DownloadManager.STATUS_PAUSED, DownloadManager.STATUS_PENDING -> "Wartet \u2026"
                else -> "L\u00e4dt \u2026 " + (if (r.total > 0) (r.done * 100 / r.total).toString() + " %" else "")
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)); background = flat(BAR, 12) }
            row.addView(TextView(this).apply { text = r.name; setTextColor(TEXT); textSize = 15f; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
            row.addView(TextView(this).apply { text = state; setTextColor(SUB); textSize = 12f })
            row.setOnClickListener { downloadActions(dm, r) }
            box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        showOverlay("Downloads", ScrollView(this).apply { addView(box) },
            listOf("Ordner" to { try { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) } catch (e: Exception) { /* egal */ } }))
    }

    private fun downloadActions(dm: DownloadManager, r: DlRow) {
        val items = ArrayList<Pair<String, () -> Unit>>()
        if (r.status == DownloadManager.STATUS_SUCCESSFUL) {
            items.add("\u00D6ffnen" to {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(dm.getUriForDownloadedFile(r.id), r.mime.ifBlank { "*/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } catch (e: Exception) { toast("Keine App zum \u00D6ffnen gefunden") }
            })
            items.add("Im Browser anzeigen" to {
                val u = dm.getUriForDownloadedFile(r.id)
                if (u != null && (r.mime.startsWith("image/") || r.mime.startsWith("text/") || r.mime.startsWith("video/") || r.mime.startsWith("audio/"))) {
                    closeOverlay(); newTab(u.toString())
                } else toast("Dieser Dateityp l\u00e4sst sich hier nicht anzeigen \u2013 bitte \u00F6ffnen")
            })
        }
        items.add((if (r.status == DownloadManager.STATUS_SUCCESSFUL) "L\u00f6schen" else "Abbrechen / entfernen") to { dm.remove(r.id); showDownloads() })
        menu(r.name, items)
    }

    private fun menu(title: String?, items: List<Pair<String, () -> Unit>>) {
        val b = darkDialog()
        if (title != null) b.setTitle(title)
        b.setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }.show()
    }

    private fun hideKeyboard() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(address.windowToken, 0)
    }

    // ---------- Tabs ----------
    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        val w = WebView(this)
        w.setBackgroundColor(BG)
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportMultipleWindows(true)
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setSupportZoom(true); builtInZoomControls = true; displayZoomControls = false
            allowFileAccess = false
            // Dunkelmodus erzwingen
            if (Build.VERSION.SDK_INT >= 33) {
                isAlgorithmicDarkeningAllowed = true
            } else if (Build.VERSION.SDK_INT >= 29) {
                @Suppress("DEPRECATION")
                forceDark = WebSettings.FORCE_DARK_ON
            }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false)
        w.setDownloadListener { url, ua, cd, mime, _ -> download(url, ua, cd, mime) }
        return w
    }

    private fun newTab(url: String, select: Boolean = true): Tab {
        val w = createWebView()
        val tab = Tab(w)
        tab.url = url
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url
                val s = u.scheme ?: return false
                if ((s == "http" || s == "https") && phishGuard(u.toString())) return true
                if (s == "http" || s == "https" || s == "file" || s == "content" || s == "about" || s == "data" || s == "blob") return false
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (e: Exception) { /* keine passende App */ }
                return true
            }
            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): android.webkit.WebResourceResponse? {
                val host = req.url.host
                if (!req.isForMainFrame && host != null && Blocker.isBlocked(host)) {
                    return android.webkit.WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
                }
                return null
            }
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                tab.url = url
                if (tab === current) updateAddress(tab)
            }
            override fun onPageFinished(view: WebView, url: String) {
                tab.url = url
                addHistory(view.title ?: tab.title, url)
                if (tab === current) { updateAddress(tab); progress.visibility = View.INVISIBLE }
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                if (tab === current) { progress.progress = p; progress.visibility = if (p in 1..99) View.VISIBLE else View.INVISIBLE }
            }
            override fun onReceivedTitle(view: WebView, t: String?) { tab.title = t ?: tab.title }
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message): Boolean {
                val t = newTab("about:blank")
                (resultMsg.obj as WebView.WebViewTransport).webView = t.web
                resultMsg.sendToTarget()
                return true
            }
            override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
                val host = request.origin.host ?: request.origin.toString()
                val grant = ArrayList<String>(); val androidPerms = ArrayList<String>(); val labels = ArrayList<String>()
                for (r in request.resources) when (r) {
                    android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE -> { grant.add(r); androidPerms.add(android.Manifest.permission.CAMERA); labels.add("Kamera") }
                    android.webkit.PermissionRequest.RESOURCE_AUDIO_CAPTURE -> { grant.add(r); androidPerms.add(android.Manifest.permission.RECORD_AUDIO); labels.add("Mikrofon") }
                    android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID -> grant.add(r)
                }
                if (labels.isEmpty()) { if (grant.isEmpty()) request.deny() else request.grant(grant.toTypedArray()); return }
                askSite(host, labels.joinToString(" und "), labels.joinToString("+").lowercase()) { allowed ->
                    if (!allowed) request.deny()
                    else withAndroidPerm(androidPerms) { ok -> if (ok) request.grant(grant.toTypedArray()) else request.deny() }
                }
            }
            override fun onGeolocationPermissionsShowPrompt(origin: String, cb: android.webkit.GeolocationPermissions.Callback) {
                val host = Uri.parse(origin).host ?: origin
                askSite(host, "Standort", "standort") { allowed ->
                    if (!allowed) cb.invoke(origin, false, false)
                    else withAndroidPerm(listOf(android.Manifest.permission.ACCESS_FINE_LOCATION)) { ok -> cb.invoke(origin, ok, false) }
                }
            }
            override fun onShowFileChooser(view: WebView, cb: android.webkit.ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = cb
                return try { startActivityForResult(params.createIntent(), REQ_FILE); true } catch (e: Exception) { fileCallback = null; false }
            }
            override fun onCloseWindow(window: WebView) { tabs.firstOrNull { it.web === window }?.let { closeTab(it) } }
            override fun onShowCustomView(view: View, cb: CustomViewCallback) {
                customView = view; customCallback = cb
                (window.decorView as ViewGroup).addView(view, ViewGroup.LayoutParams(-1, -1))
                view.setBackgroundColor(Color.BLACK)
            }
            override fun onHideCustomView() {
                customView?.let { (window.decorView as ViewGroup).removeView(it) }
                customView = null; customCallback?.onCustomViewHidden(); customCallback = null
            }
        }
        tabs.add(tab)
        if (url != "about:blank") w.loadUrl(url)
        if (select) selectTab(tab) else updateCount()
        return tab
    }

    private fun selectTab(tab: Tab) {
        current?.let { if (it !== tab) capture(it) }
        current = tab
        content.removeAllViews()
        (tab.web.parent as? ViewGroup)?.removeView(tab.web)
        content.addView(tab.web, FrameLayout.LayoutParams(-1, -1))
        progress.visibility = View.INVISIBLE
        updateAddress(tab); updateCount()
    }

    private fun closeTab(tab: Tab) {
        val i = tabs.indexOf(tab)
        if (i < 0) return
        tabs.removeAt(i)
        (tab.web.parent as? ViewGroup)?.removeView(tab.web)
        tab.web.destroy()
        if (tabs.isEmpty()) { newTab(START); return }
        if (current === tab) selectTab(tabs[minOf(i, tabs.size - 1)]) else updateCount()
    }

    private fun updateCount() { tabCount.text = tabs.size.toString() }

    private fun updateAddress(tab: Tab) {
        if (address.hasFocus()) return
        address.setText(if (tab.url == START || tab.url == "about:blank") "" else tab.url)
    }

    // ---------- Adresse / Google-Suche ----------
    private fun go(input: String) {
        val v = input.trim()
        if (v.isEmpty()) return
        val url = when {
            Regex("^(https?|file)://\\S+$", RegexOption.IGNORE_CASE).matches(v) -> v
            Regex("^(localhost|\\d{1,3}(\\.\\d{1,3}){3})(:\\d+)?(/\\S*)?$").matches(v) -> "http://$v"
            Regex("^([\\w-]+\\.)+[a-zA-Z]{2,}(:\\d+)?(/\\S*)?$").matches(v) -> "https://$v"
            else -> "https://www.google.com/search?q=" + Uri.encode(v)
        }
        if (phishGuard(url)) return
        current?.web?.loadUrl(url)
    }

    // ---------- Phishing-Schutz ----------
    private val allowedHosts = HashSet<String>()

    /** true = Adresse sieht nach Nachahmung aus; Warnung wird gezeigt und die Seite NICHT geladen. */
    private fun phishGuard(url: String): Boolean {
        val host = try { Uri.parse(url).host?.lowercase() } catch (e: Exception) { null } ?: return false
        if (host in allowedHosts) return false
        val brand = Phish.lookalike(host) ?: return false
        runOnUiThread {
            darkDialog().setTitle("⚠ Verdächtige Adresse")
                .setMessage("$host sieht aus wie eine Nachahmung von „$brand“. Gib hier keine Passwörter oder Zahlungsdaten ein.")
                .setPositiveButton("Zurück", null)
                .setNegativeButton("Trotzdem öffnen") { _, _ -> allowedHosts.add(host); current?.web?.loadUrl(url) }
                .show()
        }
        return true
    }

    // ---------- Downloads ----------
    // Download-Waechter: Name vor dem Laden pruefen, Dateianfang (echter Typ) nach dem Laden
    private val EXT_SAFE = "jpg jpeg png gif webp bmp ico svg pdf txt rtf csv doc docx xls xlsx ppt pptx odt ods mp3 mp4 wav avi mkv mov flac ogg webm m4a zip rar 7z".split(" ").toSet()
    private val EXT_RUN = "exe msi bat cmd com scr pif ps1 psm1 vbs vbe js jse wsf wsh hta jar lnk reg cpl dll apk sh".split(" ").toSet()
    private val DOUBLE_EXT = Regex(".*\\.(jpe?g|png|gif|webp|pdf|docx?|xlsx?|pptx?|txt|mp3|mp4|zip|rar|7z)\\.(exe|scr|bat|cmd|com|js|vbs|ps1|msi|lnk|hta|jar|apk)$", RegexOption.IGNORE_CASE)
    private val myDownloads = HashSet<Long>()
    private val dlReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val id = i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
            if (id == updateDlId) installUpdate(id)
            if (myDownloads.remove(id)) guardDownload(id)
        }
    }

    private fun nameWarning(name: String): Pair<Boolean, String>? {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (DOUBLE_EXT.matches(name)) return true to "Doppelte Endung: Die Datei tarnt sich als harmlose Datei, ist aber ein Programm."
        if (ext in EXT_RUN) return false to "Ausführbare Datei (.$ext) – nur laden, wenn du der Quelle vertraust."
        return null
    }

    private fun sniffType(b: ByteArray, n: Int): String {
        fun h(k: Int) = b.take(minOf(k, n)).joinToString("") { "%02x".format(it) }
        return when {
            h(2) == "4d5a" || h(4) == "7f454c46" -> "Programm"
            h(4) == "4c000000" -> "Verknüpfung"
            h(2) == "2321" -> "Skript"
            else -> ""
        }
    }

    private fun guardDownload(id: Long) {
        try {
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            var name = ""
            dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
                if (!c.moveToFirst() || c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) != DownloadManager.STATUS_SUCCESSFUL) return
                name = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)) ?: ""
            }
            val buf = ByteArray(16)
            val n = dm.openDownloadedFile(id).use { pfd -> java.io.FileInputStream(pfd.fileDescriptor).use { it.read(buf) } }
            val ext = name.substringAfterLast('.', "").lowercase()
            val real = sniffType(buf, maxOf(n, 0))
            val text = when {
                DOUBLE_EXT.matches(name) -> "Doppelte Endung: Die Datei tarnt sich als harmlose Datei, ist aber ein Programm."
                ext in EXT_SAFE && real.isNotEmpty() -> "Die Datei heißt .$ext, ist aber in Wahrheit ein $real."
                else -> return
            }
            darkDialog().setTitle("Download-Wächter").setMessage("Diese Datei ist verdächtig: $name\n\n$text\n\nEmpfehlung: Datei löschen.")
                .setPositiveButton("Datei löschen") { _, _ -> dm.remove(id); toast("Datei gelöscht") }
                .setNegativeButton("Behalten", null).show()
        } catch (e: Exception) { /* egal */ }
    }

    private fun download(url: String, ua: String?, cd: String?, mime: String?) {
        val name = URLUtil.guessFileName(url, cd, mime)
        val w = nameWarning(name)
        if (w == null) { startDownload(url, ua, mime, name); return }
        darkDialog().setTitle(if (w.first) "⚠ Download-Wächter" else "Download-Wächter")
            .setMessage("$name\n\n${w.second}")
            .setPositiveButton("Trotzdem laden") { _, _ -> startDownload(url, ua, mime, name) }
            .setNegativeButton("Abbrechen", null).show()
    }

    private fun startDownload(url: String, ua: String?, mime: String?, name: String) {
        try {
            val r = DownloadManager.Request(Uri.parse(url))
                .setMimeType(mime)
                .addRequestHeader("User-Agent", ua ?: "")
                .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url) ?: "")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            myDownloads.add((getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(r))
            Toast.makeText(this, "Download: $name", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Download fehlgeschlagen", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- Lesezeichen / Verlauf (JSON in SharedPreferences: [{"t":Titel,"u":Adresse,"d":Zeit}]) ----------
    private fun prefs() = getSharedPreferences(if (profile == "Standard") "raphtor" else "raphtor_" + profile.replace(' ', '_'), MODE_PRIVATE)

    private fun loadList(key: String): MutableList<Triple<String, String, Long>> {
        val out = ArrayList<Triple<String, String, Long>>()
        try {
            val a = org.json.JSONArray(prefs().getString(key, "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Triple(o.optString("t"), o.getString("u"), o.optLong("d")))
            }
        } catch (e: Exception) { /* leer */ }
        return out
    }

    private fun saveList(key: String, l: List<Triple<String, String, Long>>) {
        val a = org.json.JSONArray()
        l.forEach { a.put(org.json.JSONObject().put("t", it.first).put("u", it.second).put("d", it.third)) }
        prefs().edit().putString(key, a.toString()).apply()
    }

    private fun isReal(u: String) = u.startsWith("http://") || u.startsWith("https://")

    private fun addHistory(title: String, url: String) {
        if (!isReal(url)) return
        val l = loadList("history")
        if (l.isNotEmpty() && l[0].second == url) l.removeAt(0)
        l.add(0, Triple(title.ifBlank { url }, url, System.currentTimeMillis()))
        saveList("history", l.take(500))
    }

    private fun toggleBookmark() {
        val t = current ?: return
        val u = t.web.url ?: return
        if (!isReal(u)) { Toast.makeText(this, "Diese Seite kann nicht gemerkt werden", Toast.LENGTH_SHORT).show(); return }
        val l = loadList("bookmarks")
        val i = l.indexOfFirst { it.second == u }
        if (i >= 0) { l.removeAt(i); Toast.makeText(this, "Lesezeichen entfernt", Toast.LENGTH_SHORT).show() }
        else { l.add(0, Triple(t.title.ifBlank { u }, u, System.currentTimeMillis())); Toast.makeText(this, "Lesezeichen gespeichert", Toast.LENGTH_SHORT).show() }
        saveList("bookmarks", l)
    }

    private fun isBookmarked(): Boolean {
        val u = current?.web?.url ?: return false
        return loadList("bookmarks").any { it.second == u }
    }

    // Liste mit Antippen = oeffnen, Langdruecken = Eintrag loeschen
    private fun showList(title: String, key: String, clearLabel: String) {
        val l = loadList(key)
        if (l.isEmpty()) { Toast.makeText(this, "$title: noch nichts vorhanden", Toast.LENGTH_SHORT).show(); return }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        lateinit var dlg: AlertDialog
        for (e in l) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(10)) }
            row.addView(TextView(this).apply { text = e.first; setTextColor(TEXT); textSize = 15f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            row.addView(TextView(this).apply { text = e.second; setTextColor(SUB); textSize = 12f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            row.setOnClickListener { current?.web?.loadUrl(e.second); dlg.dismiss() }
            row.setOnLongClickListener {
                val n = loadList(key); n.removeAll { it.second == e.second }; saveList(key, n)
                dlg.dismiss(); showList(title, key, clearLabel); true
            }
            box.addView(row)
        }
        dlg = darkDialog().setTitle("$title (Lang drücken = löschen)").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Schließen", null)
            .setNegativeButton(clearLabel) { _, _ -> saveList(key, emptyList()) }.create()
        dlg.show()
    }

    // ---------- Fingerabdruck fuer den Tresor (Master-Passwort mit Keystore-Schluessel verschluesselt, je Profil) ----------
    private fun bioAlias() = "raphtor_bio_" + profile.replace(' ', '_')
    private fun bioKey(): String? = prefs().getString("bio", null)
    private fun bioAvailable() = Build.VERSION.SDK_INT >= 28 &&
        (getSystemService(Context.FINGERPRINT_SERVICE) as? android.hardware.fingerprint.FingerprintManager)?.let { it.isHardwareDetected && it.hasEnrolledFingerprints() } == true

    private fun bioCipher(mode: Int, iv: ByteArray?): Cipher {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (mode == Cipher.ENCRYPT_MODE) {
            ks.deleteEntry(bioAlias())
            val g = javax.crypto.KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            g.init(android.security.keystore.KeyGenParameterSpec.Builder(bioAlias(),
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true).build())
            g.generateKey()
        }
        val key = ks.getKey(bioAlias(), null) as javax.crypto.SecretKey
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        if (mode == Cipher.ENCRYPT_MODE) c.init(mode, key) else c.init(mode, key, javax.crypto.spec.GCMParameterSpec(128, iv))
        return c
    }

    private fun bioPrompt(title: String, cipher: Cipher, onOk: (Cipher) -> Unit) {
        val prompt = android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle(title)
            .setNegativeButton("Abbrechen", mainExecutor) { _, _ -> }.build()
        prompt.authenticate(android.hardware.biometrics.BiometricPrompt.CryptoObject(cipher), android.os.CancellationSignal(), mainExecutor,
            object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: android.hardware.biometrics.BiometricPrompt.AuthenticationResult) {
                    r.cryptoObject?.cipher?.let(onOk)
                }
                override fun onAuthenticationError(code: Int, msg: CharSequence?) { if (code != 10 && code != 13) toast(msg?.toString() ?: "Fehlgeschlagen") }
            })
    }

    private fun bioToggle() {
        if (!Vault.exists()) { toast("Erst einen Tresor anlegen"); return }
        if (bioKey() != null) {
            darkDialog().setMessage("Fingerabdruck für den Tresor ausschalten?").setPositiveButton("Ausschalten") { _, _ -> prefs().edit().remove("bio").apply(); toast("Ausgeschaltet") }
                .setNegativeButton("Abbrechen", null).show()
            return
        }
        if (!bioAvailable()) { toast("Kein Fingerabdruck auf diesem Gerät eingerichtet"); return }
        val pw = field("Master-Passwort", true)
        darkDialog().setTitle("Fingerabdruck aktivieren").setMessage("Das Master-Passwort wird verschlüsselt im Schlüsselspeicher des Handys abgelegt und nur per Fingerabdruck freigegeben.")
            .setView(form(pw)).setPositiveButton("Weiter") { _, _ ->
                val p = pw.text.toString()
                work("Passwort wird geprüft …", { Vault.lock(); Vault.unlock(p) }) {
                    try {
                        bioPrompt("Fingerabdruck bestätigen", bioCipher(Cipher.ENCRYPT_MODE, null)) { c ->
                            val ct = c.doFinal(p.toByteArray(Charsets.UTF_8))
                            prefs().edit().putString("bio", android.util.Base64.encodeToString(c.iv, 2) + ":" + android.util.Base64.encodeToString(ct, 2)).apply()
                            toast("Fingerabdruck aktiviert")
                        }
                    } catch (e: Exception) { toast("Aktivieren nicht möglich: " + (e.message ?: "")) }
                }
            }.setNegativeButton("Abbrechen", null).show()
    }

    private fun bioUnlock() {
        val parts = bioKey()?.split(":") ?: return
        try {
            val iv = android.util.Base64.decode(parts[0], 2)
            val ct = android.util.Base64.decode(parts[1], 2)
            bioPrompt("Tresor entsperren", bioCipher(Cipher.DECRYPT_MODE, iv)) { c ->
                val pw = String(c.doFinal(ct), Charsets.UTF_8)
                work("Tresor wird geöffnet …", { Vault.unlock(pw) }) { showEntries() }
            }
        } catch (e: Exception) {
            prefs().edit().remove("bio").apply()
            toast("Fingerabdruck ungültig (neuer Finger eingerichtet?). Bitte mit Master-Passwort entsperren und neu aktivieren.")
        }
    }

    // ---------- Berechtigungen pro Seite (JSON: {"host":{"kamera":true,"standort":false}}) ----------
    private val pendingPerm = HashMap<Int, (Boolean) -> Unit>()
    private var permCode = 100

    private fun permData(): org.json.JSONObject = try { org.json.JSONObject(prefs().getString("perms", "{}")) } catch (e: Exception) { org.json.JSONObject() }

    private fun askSite(host: String, what: String, key: String, result: (Boolean) -> Unit) {
        val data = permData()
        val known = data.optJSONObject(host)
        if (known != null && known.has(key)) { result(known.getBoolean(key)); return }
        var answered = false
        val answer = { v: Boolean ->
            if (!answered) {
                answered = true
                val o = data.optJSONObject(host) ?: org.json.JSONObject()
                data.put(host, o.put(key, v))
                prefs().edit().putString("perms", data.toString()).apply()
                result(v)
            }
        }
        darkDialog().setTitle("Berechtigung")
            .setMessage("$host möchte auf $what zugreifen.\nDie Entscheidung wird für diese Seite gemerkt (Menü → Seiten-Berechtigungen).")
            .setPositiveButton("Erlauben") { _, _ -> answer(true) }
            .setNegativeButton("Blockieren") { _, _ -> answer(false) }
            .setOnCancelListener { if (!answered) { answered = true; result(false) } }
            .show()
    }

    private fun withAndroidPerm(perms: List<String>, ok: (Boolean) -> Unit) {
        val missing = perms.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) { ok(true); return }
        val code = permCode++
        pendingPerm[code] = ok
        requestPermissions(missing.toTypedArray(), code)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        pendingPerm.remove(requestCode)?.invoke(grantResults.isNotEmpty() && grantResults.all { it == android.content.pm.PackageManager.PERMISSION_GRANTED })
    }

    private fun showSitePerms() {
        val data = permData()
        val rows = ArrayList<Triple<String, String, Boolean>>()
        data.keys().forEach { h -> val o = data.getJSONObject(h); o.keys().forEach { k -> rows.add(Triple(h, k, o.getBoolean(k))) } }
        if (rows.isEmpty()) { toast("Noch keine gemerkten Berechtigungen"); return }
        val labels = rows.map { "${it.first}: ${it.second} – ${if (it.third) "erlaubt" else "blockiert"}" }.toTypedArray()
        darkDialog().setTitle("Seiten-Berechtigungen (antippen = zurücksetzen)").setItems(labels) { _, i ->
            val (h, k, _) = rows[i]
            val o = data.getJSONObject(h); o.remove(k); if (o.length() == 0) data.remove(h)
            prefs().edit().putString("perms", data.toString()).apply()
            toast("Zurückgesetzt: $h / $k")
        }.setNegativeButton("Schließen", null).show()
    }

    // ---------- Profile (getrennte Cookies, Verlauf, Lesezeichen, Tresor, Berechtigungen) ----------
    private fun profileList(): List<String> =
        (listOf("Standard") + (globalPrefs().getString("profiles", "") ?: "").split(",").filter { it.isNotBlank() }).distinct()

    private fun showProfiles() {
        val list = profileList()
        val items = (list.map { (if (it == profile) "●  " else "") + it } + "+ Neues Profil").toTypedArray()
        darkDialog().setTitle("Profil wechseln").setItems(items) { _, i ->
            if (i == list.size) {
                val name = field("Name (Buchstaben, Zahlen, Leerzeichen)")
                darkDialog().setTitle("Neues Profil").setView(form(name))
                    .setPositiveButton("Anlegen") { _, _ ->
                        val n = name.text.toString().replace(Regex("[^A-Za-z0-9äöüÄÖÜß _-]"), "").trim().take(20)
                        if (n.isEmpty() || list.any { it.equals(n, true) }) { toast("Ungültiger oder vorhandener Name"); return@setPositiveButton }
                        globalPrefs().edit().putString("profiles", (list.drop(1) + n).joinToString(",")).commit()
                        switchProfile(n)
                    }.setNegativeButton("Abbrechen", null).show()
            } else if (list[i] != profile) switchProfile(list[i])
        }.setNegativeButton("Schließen", null).show()
    }

    private fun switchProfile(name: String) {
        saveTabs(true)
        Vault.lock()
        globalPrefs().edit().putString("profile", name).commit()
        startActivity(Intent(this, RestartActivity::class.java).putExtra("pid", android.os.Process.myPid()))
    }

    // ---------- Passwortmanager ----------
    private fun field(hint: String, secret: Boolean = false, value: String = "") = EditText(this).apply {
        this.hint = hint; setText(value); setTextColor(TEXT); setHintTextColor(SUB); setSingleLine()
        inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT
    }

    private fun form(vararg f: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)); f.forEach { addView(it) }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    /** Schwere Arbeit (scrypt, ca. 128 MB) im Hintergrund, mit Wartedialog. */
    private fun work(msg: String, job: () -> Unit, done: () -> Unit) {
        val wait = darkDialog().setMessage(msg).setCancelable(false).show()
        Thread {
            var err: String? = null
            try { job() } catch (e: Throwable) { err = e.message ?: "Fehler" }
            runOnUiThread { wait.dismiss(); if (err != null) toast(err) else done() }
        }.start()
    }

    private fun showVault() {
        if (!Vault.exists()) {
            val pw = field("Master-Passwort (mind. 10 Zeichen)", true)
            val pw2 = field("Master-Passwort wiederholen", true)
            val hint = field("Hinweis (unverschlüsselt, optional)")
            darkDialog().setTitle("Tresor anlegen").setMessage("Das Master-Passwort kann nicht zurückgesetzt werden. Merke es dir gut.")
                .setView(form(pw, pw2, hint))
                .setPositiveButton("Anlegen") { _, _ ->
                    if (pw.text.toString() != pw2.text.toString()) { toast("Die Passwörter sind verschieden"); return@setPositiveButton }
                    work("Tresor wird angelegt …", { Vault.create(pw.text.toString(), hint.text.toString()) }) { showEntries() }
                }.setNegativeButton("Abbrechen", null).show()
            return
        }
        if (!Vault.isUnlocked()) {
            val pw = field("Master-Passwort", true)
            val h = Vault.getHint()
            darkDialog().setTitle("Tresor entsperren").setMessage(if (h.isNotEmpty()) "Hinweis: $h" else null).setView(form(pw))
                .setPositiveButton("Entsperren") { _, _ -> work("Tresor wird geöffnet …", { Vault.unlock(pw.text.toString()) }) { showEntries() } }
                .setNegativeButton("Abbrechen", null).apply { if (bioKey() != null) setNeutralButton("Fingerabdruck") { _, _ -> bioUnlock() } }.show()
            return
        }
        showEntries()
    }

    private fun showEntries() {
        val list = try { Vault.list() } catch (e: Exception) { showVault(); return }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        lateinit var dlg: AlertDialog
        val syncRow = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)); background = flat(0x337C5CFF, 12) }
        syncRow.addView(TextView(this).apply { text = "📶 Mit PC abgleichen"; setTextColor(TEXT); textSize = 15f; setTypeface(typeface, Typeface.BOLD) })
        syncRow.addView(TextView(this).apply { text = syncStatus(); setTextColor(SUB); textSize = 12f })
        syncRow.addView(TextView(this).apply { text = "Am PC den Passwortmanager entsperren, beide im selben WLAN."; setTextColor(SUB); textSize = 11f })
        syncRow.setOnClickListener { dlg.dismiss(); showSync() }
        box.addView(syncRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        if (list.isEmpty()) box.addView(TextView(this).apply { text = "Noch keine Einträge."; setTextColor(SUB); setPadding(dp(12), dp(12), dp(12), dp(12)) })
        for (e in list) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(10)) }
            row.addView(TextView(this).apply { text = e.site; setTextColor(TEXT); textSize = 15f })
            row.addView(TextView(this).apply { text = e.user; setTextColor(SUB); textSize = 12f })
            row.setOnClickListener { dlg.dismiss(); entryActions(e) }
            box.addView(row)
        }
        dlg = darkDialog().setTitle("Passwörter (${list.size})").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("+ Neu") { _, _ -> editEntry(null) }
            .setNeutralButton("Sperren") { _, _ -> Vault.lock() }
            .setNegativeButton("Schließen", null).show()
    }

    // ---------- Abgleich mit Raphtor am PC (WLAN) ----------
    private val SYNC_HELP = "So geht's:\n1. Am PC Raphtor \u00f6ffnen und den Passwortmanager entsperren.\n2. Dort \u201EHandy\u201C \u2192 \u201EHandy koppeln\u201C w\u00e4hlen.\n3. Handy und PC m\u00fcssen im selben WLAN sein.\n4. Adresse, Port und den 12-stelligen Code hier eingeben."

    private fun syncStatus(): String {
        val cfg = try { Vault.syncInfo() } catch (e: Exception) { null } ?: return "Nicht gekoppelt \u2013 tippen zum Koppeln"
        val last = cfg.optLong("last")
        val df = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
        return "Gekoppelt mit " + cfg.optString("pcName", "PC") + " \u00b7 " + (if (last > 0) "zuletzt " + df.format(java.util.Date(last)) else "noch nicht abgeglichen")
    }

    private fun showSync() {
        if (!Vault.isUnlocked()) { showVault(); return }
        if (Vault.syncInfo() == null) { showPair(); return }
        menu(syncStatus(), listOf(
            "Jetzt abgleichen" to { runSync() },
            "Neu koppeln" to { showPair() },
            "Kopplung aufheben (nur am Handy)" to { Vault.saveSync(null); toast("Kopplung aufgehoben"); showEntries() },
            "So funktioniert's" to { darkDialog().setTitle("PC-Abgleich").setMessage(SYNC_HELP + "\n\nAbgeglichen wird nur, wenn du \u201EJetzt abgleichen\u201C tippst.").setPositiveButton("OK", null).show() }
        ))
    }

    private fun runSync() {
        var msg = ""
        work("Abgleich mit dem PC \u2026", { msg = Sync.sync() }) { toast(msg); showEntries() }
    }

    /** Code-Eingabe in 3 Bloecken zu je 4 Feldern; Bindestriche erscheinen automatisch, Gross-/Kleinschreibung und Einfuegen werden bereinigt. */
    private fun codeInput(): Pair<View, () -> String> {
        val boxes = ArrayList<TextView>()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        for (g in 0 until 3) {
            for (k in 0 until 4) {
                val tv = TextView(this).apply {
                    gravity = Gravity.CENTER; setTextColor(TEXT); textSize = 20f; typeface = Typeface.MONOSPACE
                    layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(2), 0, dp(2), 0) }
                }
                boxes.add(tv); row.addView(tv)
            }
            if (g < 2) row.addView(TextView(this).apply {
                text = "–"; setTextColor(SUB); textSize = 18f; gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(12), dp(44))
            })
        }
        val et = EditText(this).apply {
            setBackgroundColor(Color.TRANSPARENT); setTextColor(Color.TRANSPARENT); isCursorVisible = false
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        fun refresh() {
            val n = et.text.toString()
            boxes.forEachIndexed { i, b ->
                b.text = n.getOrNull(i)?.toString() ?: ""
                val active = et.hasFocus() && i == minOf(n.length, 11)
                b.background = GradientDrawable().apply {
                    setColor(0x22FFFFFF); cornerRadius = dp(8).toFloat()
                    setStroke(if (active) dp(2) else dp(1), if (active) ACCENT_LIGHT else 0x44FFFFFF)
                }
            }
        }
        var busy = false
        et.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable) {
                if (busy) return
                val n = Sync.normCode(s.toString()).take(12)
                if (n != s.toString()) { busy = true; s.replace(0, s.length, n); busy = false }
                et.setSelection(et.text.length)
                refresh()
            }
        })
        et.setOnFocusChangeListener { _, _ -> refresh() }
        refresh()
        val frame = FrameLayout(this)
        frame.addView(row, FrameLayout.LayoutParams(-1, -2))
        frame.addView(et, FrameLayout.LayoutParams(-1, dp(44)))
        return frame to { Sync.normCode(et.text.toString()) }
    }

    private fun showPair() {
        val old = try { Vault.syncInfo() } catch (e: Exception) { null }
        val info = TextView(this).apply { text = SYNC_HELP; setTextColor(SUB); textSize = 13f; setPadding(0, 0, 0, dp(8)) }
        val host = field("Adresse des PCs (z. B. 192.168.178.20)", false, old?.optString("host") ?: "")
        val port = field("Port", false, (old?.optInt("port") ?: Sync.DEFAULT_PORT).toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        val (codeView, codeText) = codeInput()
        val codeLabel = TextView(this).apply { text = "Code vom PC (12 Zeichen)"; setTextColor(SUB); textSize = 12f; setPadding(0, dp(12), 0, dp(6)) }
        darkDialog().setTitle("Mit PC koppeln").setView(ScrollView(this).apply { addView(form(info, host, port, codeLabel, codeView)) })
            .setPositiveButton("Koppeln") { _, _ ->
                val p = port.text.toString().toIntOrNull()
                if (p == null || p !in 1..65535) { toast("Ung\u00fcltiger Port"); return@setPositiveButton }
                var name = ""
                work("Koppeln \u2026", { name = Sync.pair(host.text.toString(), p, codeText(), Build.MODEL ?: "Handy") }) {
                    toast("Gekoppelt mit $name"); runSync()
                }
            }.setNegativeButton("Abbrechen") { _, _ -> showEntries() }.show()
    }

    private fun entryActions(e: Entry) {
        darkDialog().setTitle(e.site).setItems(arrayOf("Passwort kopieren (30 s)", "Benutzername kopieren", "Seite öffnen", "Bearbeiten", "Löschen")) { _, i ->
            when (i) {
                0 -> copySecret("Passwort", e.pass, true)
                1 -> copySecret("Benutzer", e.user, false)
                2 -> newTab("https://" + e.site)
                3 -> editEntry(e)
                4 -> darkDialog().setMessage("${e.site} wirklich löschen?").setPositiveButton("Löschen") { _, _ -> Vault.remove(e.id); showEntries() }
                    .setNegativeButton("Abbrechen", null).show()
            }
        }.setOnDismissListener { }.show()
    }

    private fun copySecret(label: String, value: String, clear: Boolean) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val clip = android.content.ClipData.newPlainText(label, value)
        if (Build.VERSION.SDK_INT >= 33) clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        cm.setPrimaryClip(clip)
        toast("$label kopiert")
        if (clear) android.os.Handler(mainLooper).postDelayed({
            try { if (cm.primaryClip?.getItemAt(0)?.text?.toString() == value) cm.setPrimaryClip(android.content.ClipData.newPlainText("", "")) } catch (x: Exception) { /* egal */ }
        }, 30000)
    }

    private fun editEntry(e: Entry?) {
        val site = field("Seite (z. B. beispiel.de)", false, e?.site ?: "")
        val user = field("Benutzername / E-Mail", false, e?.user ?: "")
        val pass = field(if (e != null) "Passwort (leer = unverändert)" else "Passwort", true)
        val notes = field("Notizen", false, e?.notes ?: "")
        darkDialog().setTitle(if (e == null) "Neuer Eintrag" else "Eintrag bearbeiten").setView(form(site, user, pass, notes))
            .setPositiveButton("Speichern") { _, _ ->
                if (site.text.isBlank() || (e == null && pass.text.isEmpty())) { toast("Seite und Passwort nötig"); return@setPositiveButton }
                try { Vault.save(e?.id, site.text.toString(), user.text.toString(), pass.text.toString(), notes.text.toString()) } catch (x: Exception) { toast(x.message ?: "Fehler") }
                showEntries()
            }.setNegativeButton("Abbrechen") { _, _ -> showEntries() }.show()
    }

    /** Anmeldedaten fuer die aktuelle Seite einsetzen (nur ueber https). */
    private fun autofill() {
        if (!Vault.isUnlocked()) { toast("Tresor erst entsperren"); showVault(); return }
        val u = Uri.parse(current?.web?.url ?: return)
        val host = u.host
        if (host == null || u.scheme != "https") { toast("Nur auf https-Seiten möglich"); return }
        val hits = Vault.findForHost(host)
        if (hits.isEmpty()) { toast("Kein Eintrag für $host"); return }
        val fill = { e: Entry ->
            val js = "(function(u,p){var pw=document.querySelector('input[type=password]');if(!pw)return 'none';" +
                "var ins=[].slice.call(document.querySelectorAll('input'));var ix=ins.indexOf(pw);var us=null;" +
                "for(var i=ix-1;i>=0;i--){var t=(ins[i].type||'text').toLowerCase();if(t=='text'||t=='email'||t=='tel'){us=ins[i];break;}}" +
                "function set(el,v){Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(el,v);" +
                "el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));}" +
                "if(us&&u)set(us,u);set(pw,p);return 'ok';})(" + org.json.JSONObject.quote(e.user) + "," + org.json.JSONObject.quote(e.pass) + ")"
            current?.web?.evaluateJavascript(js) { r -> if (r?.contains("none") == true) toast("Kein Passwortfeld gefunden") }
        }
        if (hits.size == 1) fill(hits[0])
        else darkDialog().setTitle("Konto wählen").setItems(hits.map { it.user.ifBlank { it.site } }.toTypedArray()) { _, i -> fill(hits[i]) }.show()
    }

    private val REQ_IMPORT = 77
    private val REQ_FILE = 78
    private var fileCallback: android.webkit.ValueCallback<Array<Uri>>? = null
    private fun importVault() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        startActivityForResult(i, REQ_IMPORT)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_FILE) {
            fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            fileCallback = null
            return
        }
        if (requestCode != REQ_IMPORT || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            val bytes = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            if (bytes.size > 20_000_000) { toast("Datei zu groß"); return }
            if (Vault.exists() && Vault.isUnlocked()) Vault.lock()
            darkDialog().setTitle("Tresor ersetzen?")
                .setMessage(if (Vault.exists()) "Der vorhandene Tresor wird gesichert und durch die gewählte Datei ersetzt." else "Die gewählte Tresor-Datei (vault.bin vom PC) wird übernommen.")
                .setPositiveButton("Übernehmen") { _, _ -> toast(if (Vault.importFile(bytes)) "Tresor übernommen. Jetzt mit dem Master-Passwort entsperren." else "Das ist keine gültige Tresor-Datei") }
                .setNegativeButton("Abbrechen", null).show()
        } catch (e: Exception) { toast("Datei konnte nicht gelesen werden") }
    }

    // ---------- Dialoge ----------
    private fun darkDialog() = AlertDialog.Builder(this, R.style.RaphtorDialog)

    private fun showMenu() = menu(null, listOf(
        "Neuer Tab" to { newTab(START) },
        (if (isBookmarked()) "\u2605 Lesezeichen entfernen" else "\u2606 Lesezeichen hinzuf\u00fcgen") to { toggleBookmark() },
        "Lesezeichen" to { showList("Lesezeichen", "bookmarks", "Alle l\u00f6schen") },
        "Verlauf" to { showList("Verlauf", "history", "Verlauf l\u00f6schen") },
        "Downloads" to { showDownloads() },
        "\uD83D\uDD11 Passw\u00f6rter" to { showVault() },
        "Anmeldedaten einf\u00fcgen" to { autofill() },
        "Vorw\u00e4rts" to { current?.web?.let { if (it.canGoForward()) it.goForward() } },
        "Neu laden" to { current?.web?.reload() },
        "Seite teilen" to {
            current?.web?.url?.let { u -> startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, u), "Teilen")) }
        },
        "Einstellungen" to { showSettings() },
        "Alle Tabs schlie\u00dfen" to { tabs.toList().forEach { closeTab(it) } }
    ))

    private fun showSettings() = menu("Einstellungen", listOf(
        "Tab-Ansicht: " + tabViewLabel() to { chooseTabView() },
        "Werbeblocker: " + (if (Blocker.enabled) "an" else "aus") + " (" + Blocker.blockedCount + " gesperrt)" to {
            Blocker.enabled = !Blocker.enabled; prefs().edit().putBoolean("adblock", Blocker.enabled).apply(); current?.web?.reload()
        },
        "Seiten-Berechtigungen" to { showSitePerms() },
        "Profil: $profile" to { showProfiles() },
        "Tresor-Fingerabdruck: " + (if (bioKey() != null) "an" else "aus") to { bioToggle() },
        "Tresor vom PC importieren" to { importVault() },
        "Nach Updates suchen (Version " + installedVersion() + ")" to { checkUpdate(true) }
    ))

    // ---------- Zurueck-Taste ----------
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (customView != null) { (customCallback)?.onCustomViewHidden(); (window.decorView as ViewGroup).removeView(customView); customView = null; return }
        if (overlayView != null) { closeOverlay(); return }
        if (address.hasFocus()) { address.clearFocus(); hideKeyboard(); return }
        val t = current
        when {
            t != null && t.web.canGoBack() -> t.web.goBack()
            tabs.size > 1 && t != null -> closeTab(t)
            else -> super.onBackPressed()
        }
    }
}
