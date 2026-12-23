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
private const val SETTINGS = "file:///android_asset/settings.html"
// Designs (wie am PC): Farben fuer Hintergrund, Leisten, Akzent, Text und den Verlauf der Startseite
private class Design(val id: String, val name: String, val bg: Int, val bar: Int, val accent: Int, val accentLight: Int, val text: Int, val sub: Int, val c1: String, val c2: String)
private val DESIGNS = listOf(
    Design("violet", "Raphtor Violett (bisher)", 0xFF14121F.toInt(), 0xFF1B1830.toInt(), 0xFF7C5CFF.toInt(), 0xFFA18BFF.toInt(), 0xFFF2F2F8.toInt(), 0xFFB9B3D6.toInt(), "#3b2a7a", "#1a1530"),
    Design("kamin", "Kaminfeuer – Glut und Orange", 0xFF1E100C.toInt(), 0xFF2E1A14.toInt(), 0xFFFF9A3C.toInt(), 0xFFFFB870.toInt(), 0xFFFFEBD2.toInt(), 0xFFD2A98A.toInt(), "#7a3418", "#2a1410"),
    Design("tee", "Teestube – Honig und Moosgrün", 0xFF1B1610.toInt(), 0xFF2A2218.toInt(), 0xFF8FBF7A.toInt(), 0xFFB2D6A0.toInt(), 0xFFF7EBCF.toInt(), 0xFFC8B88F.toInt(), "#4a5a2c", "#231c12"),
    Design("sofa", "Weinrotes Sofa – Beere und Gold", 0xFF1F0C14.toInt(), 0xFF321520.toInt(), 0xFFF2B45A.toInt(), 0xFFF7CC88.toInt(), 0xFFFBE9DA.toInt(), 0xFFD4A5A8.toInt(), "#7a2a3e", "#240f18"),
    Design("huette", "Waldhütte – Tannengrün und Lampenlicht", 0xFF101A15.toInt(), 0xFF1B2A22.toInt(), 0xFFF0A04B.toInt(), 0xFFF7BE80.toInt(), 0xFFF2EBD6.toInt(), 0xFFA9BDAA.toInt(), "#2c5a3c", "#0f1c15"),
    Design("kupfer", "Kupferlampe – Terrakotta und Glanz", 0xFF1E120B.toInt(), 0xFF2B1B12.toInt(), 0xFFE9855A.toInt(), 0xFFF2A684.toInt(), 0xFFFCE8D6.toInt(), 0xFFCDA88E.toInt(), "#8a4a26", "#2a170e"),
    Design("pflaume", "Pflaume und Honig – Abendstimmung", 0xFF17101E.toInt(), 0xFF261A2E.toInt(), 0xFFFFC857.toInt(), 0xFFFFD98A.toInt(), 0xFFF8E9D8.toInt(), 0xFFC7A9C9.toInt(), "#5a3a6e", "#1c1226"),
)
private var BG = DESIGNS[0].bg
private var BAR = DESIGNS[0].bar
private var ACCENT = DESIGNS[0].accent
private var TEXT = DESIGNS[0].text
private var SUB = DESIGNS[0].sub
private var ACCENT_LIGHT = DESIGNS[0].accentLight
private var DESIGN: Design = DESIGNS[0]
private fun applyDesign(id: String?) {
    val d = DESIGNS.firstOrNull { it.id == id } ?: DESIGNS[0]
    DESIGN = d; BG = d.bg; BAR = d.bar; ACCENT = d.accent; TEXT = d.text; SUB = d.sub; ACCENT_LIGHT = d.accentLight
}
private const val PRIV_BG = 0xFF2A1445.toInt()
private const val PRIV_LINE = 0xFFB98CFF.toInt()
private const val PRIV_PROFILE = "RaphtorPrivat"
const val ACT_SEARCH = "de.raphtor.browser.SEARCH"
const val ACT_VOICE = "de.raphtor.browser.VOICE"
const val ACT_LENS = "de.raphtor.browser.LENS"
private val TRACK_PARAMS = setOf("fbclid", "gclid", "gclsrc", "dclid", "msclkid", "mc_eid", "mc_cid", "igshid", "yclid", "twclid", "_hsenc", "_hsmi", "mkt_tok", "vero_id", "wickedid", "oly_enc_id", "oly_anon_id", "ttclid", "li_fat_id")
private const val ERR_TITLE = "Seite nicht erreichbar"
private val MEDIA_PATH = Regex("\\.(mp4|webm|mov|mkv|m3u8|mp3|m4a)$", RegexOption.IGNORE_CASE)

class Tab(val web: WebView, val private: Boolean = false) {
    var holder: androidx.swiperefreshlayout.widget.SwipeRefreshLayout? = null
    var title: String = "Neuer Tab"
    var url: String = START
    var thumb: Bitmap? = null
    var pending: String? = null   // wiederhergestellter Tab: erst laden, wenn er angezeigt wird
    var navUrl: String? = null    // Adresse, zu der gerade gewechselt wird (fuer die Zertifikats-Nachfrage)
    var failed: String? = null    // Adresse, die nicht geladen werden konnte (Fehlerseite zeigt sie an)
    var saved: Bundle? = null    // entladener Tab: Zurueck-Verlauf bis zum naechsten Anzeigen
    var lastUsed = 0L
    var onVisible: (() -> Unit)? = null
    val media: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet<String>())  // Video-/Ton-Adressen dieser Seite
    var lens = false   // Kamerasuche: Zwischenseite nach dem Ergebnis aus dem Zurueck-Verlauf nehmen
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
    private lateinit var menuBtn: TextView
    private lateinit var secureIcon: TextView
    private var lensFile: File? = null
    companion object { @JvmStatic var stopMedia: (() -> Unit)? = null }
    private lateinit var topBar: LinearLayout
    private lateinit var findBar: LinearLayout
    private lateinit var findInput: EditText
    private lateinit var findCount: TextView
    @Volatile private var autoSyncing = false
    private lateinit var sugBox: LinearLayout
    private lateinit var sugScroll: ScrollView
    private var sugGen = 0
    private val privHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val sugHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var lastAutoTry = 0L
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
        applyDesign(globalPrefs().getString("design", "violet")); topColor = BAR
        window.statusBarColor = BG; window.navigationBarColor = BG; window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(BG))
        if (profile != "Standard" && Build.VERSION.SDK_INT >= 28) try { WebView.setDataDirectorySuffix(profile.replace(' ', '_')) } catch (e: Exception) { /* WebView schon benutzt */ }
        // Fehlersuche: nur wenn die Marker-Datei existiert (per adb anlegbar), sonst aus
        if (File(filesDir, "debug.flag").exists()) WebView.setWebContentsDebuggingEnabled(true)
        buildUi()
        registerBackCallback()
        sweepPrivate()
        Downloads.init(this)
        Downloads.onCheck = { i -> runOnUiThread { checkDialog(i) } }
        stopMedia = { runOnUiThread { tabs.forEach { it.web.evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(m){m.pause()})", null) } } }
        Blocker.enabled = prefs().getBoolean("adblock", true)
        Vault.init(if (profile == "Standard") filesDir else File(filesDir, "profile_" + profile.replace(' ', '_')).apply { mkdirs() })
        val saved = prefs().getString("tabs", null)
        val urls = saved?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
        // "Beim Start" wie am PC (0 = nur Startseite, 2 = Tabs zurueck, aber auf der Startseite beginnen, 1 = dort weitermachen).
        // Gilt nur bei einem echten Neustart, nicht wenn Android die App bloss neu aufbaut.
        val mode = if (savedInstanceState == null) startMode() else 1
        // Alte Startseiten-Tabs bei 2 weglassen, sonst kaeme bei jedem Start einer dazu
        val restore = when (mode) { 0 -> emptyList(); 2 -> urls.filter { it != START }; else -> urls }
        // Nur den sichtbaren Tab sofort laden, die anderen erst beim Antippen (schneller Start, weniger Speicher)
        restore.forEach { newTab(it, select = false, lazy = true) }
        // Oeffnet ein Link oder geteilter Text die App, braucht es keine zusaetzliche Startseite (ausser es gaebe sonst keinen Tab)
        val external = intent?.action in listOf(Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_PROCESS_TEXT)
        when {
            restore.isEmpty() || (mode == 2 && !external) -> newTab(START)
            else -> selectTab(tabs.getOrNull(prefs().getInt("tabsel", -1)) ?: tabs.last())
        }
        handleIntent(intent)
        val lastCheck = globalPrefs().getLong("lastUpdateCheck", 0L)
        if (BuildConfig.SELF_UPDATE && System.currentTimeMillis() - lastCheck > 12L * 3600 * 1000) {
            globalPrefs().edit().putLong("lastUpdateCheck", System.currentTimeMillis()).apply()
            checkUpdate(false)
        }
        val f = android.content.IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(dlReceiver, f, Context.RECEIVER_EXPORTED) else registerReceiver(dlReceiver, f)
    }

    override fun onDestroy() {
        stopMedia = null
        Downloads.onCheck = null
        try { unregisterReceiver(dlReceiver) } catch (e: Exception) { /* egal */ }
        pipReceiverOn(false)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        i ?: return
        when (i.action) {
            Intent.ACTION_VIEW -> i.data?.let { newTab(it.toString()) }
            Intent.ACTION_SEND -> openText(i.getStringExtra(Intent.EXTRA_TEXT))
            Intent.ACTION_PROCESS_TEXT -> openText(i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString())
            ACT_SEARCH -> { setIntent(Intent()); address.postDelayed({ address.requestFocus(); (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(address, 0) }, 400) }
            ACT_VOICE -> { setIntent(Intent()); startVoice() }
            ACT_LENS -> { setIntent(Intent()); takeLensPhoto() }
            ACT_DL_RESUME -> { val id = i.getIntExtra("dl", -1); setIntent(Intent()); Downloads.resume(this, id); showDownloads() }
            ACT_DL_SHOW -> {
                val id = i.getIntExtra("dl", -1); setIntent(Intent()); showDownloads()
                Downloads.items.firstOrNull { it.id == id && it.state == DL_CHECK }?.let { checkDialog(it) }
            }
        }
    }

    // Geteilter oder markierter Text: Link -> oeffnen, sonst mit Google suchen
    private fun openText(t: String?) {
        val s = t?.trim() ?: return
        if (s.isEmpty()) return
        val m = Regex("https?://\\S+").find(s)
        if (m != null) newTab(m.value) else { newTab(START); go(s) }
    }

    override fun onResume() {
        super.onResume()
        try { stopService(Intent(this, AudioKeepService::class.java)) } catch (e: Exception) { /* egal */ }
        if (leftAt > 0) { checkLock(true); leftAt = 0 }
        lastTouch = System.currentTimeMillis()
        lockHandler.removeCallbacks(lockCheck); lockHandler.postDelayed(lockCheck, 20000)
        autoSync()
        updatePrivLock()
    }

    private var stopped = false
    override fun onStart() {
        super.onStart()
        stopped = false
    }

    // Wird das kleine Fenster geschlossen (statt wieder vergroessert), Video anhalten; sonst liefe es unsichtbar weiter
    override fun onPictureInPictureModeChanged(inPip: Boolean, config: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(inPip, config)
        pipReceiverOn(inPip)
        if (inPip) return
        privHandler.postDelayed({
            if (!stopped) return@postDelayed
            val w = current?.web ?: return@postDelayed
            if (customView != null) closeFullscreen()
            privHandler.postDelayed({ w.evaluateJavascript("document.querySelectorAll('video').forEach(function(v){v.pause()})", null) }, 600)
        }, 400)
    }

    override fun onStop() {
        super.onStop()
        stopped = true
        privUnlocked = false
        updatePrivLock()
        lockCover?.tag = "neu"   // beim Zurueckkommen wieder von selbst fragen
        leftAt = System.currentTimeMillis()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && lockCover != null) updatePrivLock()
        if (hasFocus && customView != null) statusBar(false)
        if (hasFocus) current?.web?.takeIf { it.url == SETTINGS }?.let { pushSettings(it) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (customView != null && Build.VERSION.SDK_INT < 31) enterPip()
    }

    override fun onPause() {
        super.onPause()
        lockHandler.removeCallbacks(lockCheck)
        stage.clear(); flying = false; barDrag = false; barDown = false; barGen++; barShot = null; barPeek = null; barPeekTab = null
        current?.holder?.let { it.alpha = 1f; it.translationX = 0f }
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            if (prefs().getBoolean("bgaudio", true) && !isInPictureInPictureMode && am.isMusicActive)
                startForegroundService(Intent(this, AudioKeepService::class.java))
        } catch (e: Exception) { /* ohne Hintergrund-Audio weiter */ }
        saveTabs(false)
    }

    private fun saveTabs(commit: Boolean) {
        val open = tabs.filter { !it.private }
        val e = prefs().edit().putString("tabs", open.joinToString("\n") { it.pending ?: it.web.url ?: it.url })
            .putInt("tabsel", open.indexOf(current)) // -1 bei privatem Tab: dann beim Start der hinterste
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
        Motion.touch(this, round = true)
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(BAR); setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        top.addView(roundBtn("\u2302", 22) { current?.web?.loadUrl(START) })
        secureIcon = TextView(this).apply {
            gravity = Gravity.CENTER; textSize = 15f; visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(44))
            setOnClickListener { showSecurity() }
        }
        top.addView(secureIcon)
        address = EditText(this).apply {
            setSingleLine(); hint = "Mit Google suchen oder Adresse eingeben"
            setHintTextColor(SUB); setTextColor(TEXT); textSize = 15f
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            background = android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), flat(0x33FFFFFF, 22).also { it.setStroke(dp(2), ACCENT) })
                addState(intArrayOf(), flat(0x22FFFFFF, 22))
                setEnterFadeDuration(160); setExitFadeDuration(160)
            }
            setPadding(dp(16), 0, dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
            setSelectAllOnFocus(true)
            setOnEditorActionListener { v, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_GO || (event?.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    go(v.text.toString()); hideKeyboard(); v.clearFocus(); true
                } else false
            }
        }
        top.addView(address)
        address.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) { if (address.hasFocus()) refreshSuggest() }
        })
        address.setOnFocusChangeListener { _, has -> if (has) refreshSuggest() else { sugGen++; sugScroll.visibility = View.GONE } }
        Motion.touch(secureIcon, round = true)
        tabCount = roundBtn("1", 13) { showTabs() }.apply {
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply { setColor(Color.TRANSPARENT); setStroke(dp(2), TEXT); cornerRadius = dp(8).toFloat() }
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply { setMargins(dp(9), dp(7), dp(9), dp(7)) }
        }
        top.addView(tabCount)
        menuBtn = roundBtn("⋮", 22) { showMenu() }
        top.addView(menuBtn)
        root.addView(top, LinearLayout.LayoutParams(-1, -2))
        topBar = top

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; visibility = View.INVISIBLE
            progressDrawable.setTint(ACCENT)
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, dp(3)))

        findInput = EditText(this).apply {
            setSingleLine(); hint = "Auf Seite suchen"; setHintTextColor(SUB); setTextColor(TEXT); textSize = 15f
            background = flat(0x22FFFFFF, 18); setPadding(dp(14), 0, dp(14), 0)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(e: android.text.Editable?) {
                    val q = e?.toString() ?: ""
                    if (q.isEmpty()) { current?.web?.clearMatches(); findCount.text = "" } else current?.web?.findAllAsync(q)
                }
            })
            setOnEditorActionListener { _, _, _ -> current?.web?.findNext(true); hideKeyboard(); true }
        }
        findCount = TextView(this).apply { setTextColor(SUB); textSize = 13f; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(dp(52), dp(38)) }
        findBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE
            setBackgroundColor(BAR); setPadding(dp(8), dp(4), dp(4), dp(6))
            addView(findInput); addView(findCount)
            addView(roundBtn("\u25B2", 16) { current?.web?.findNext(false) }.apply { layoutParams = LinearLayout.LayoutParams(dp(40), dp(38)) })
            addView(roundBtn("\u25BC", 16) { current?.web?.findNext(true) }.apply { layoutParams = LinearLayout.LayoutParams(dp(40), dp(38)) })
            addView(roundBtn("\u2715", 16) { hideFind() }.apply { layoutParams = LinearLayout.LayoutParams(dp(40), dp(38)) })
        }
        root.addView(findBar, LinearLayout.LayoutParams(-1, -2))

        content = FrameLayout(this).apply { setBackgroundColor(BG) }
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        overlayHost = FrameLayout(this)
        val frame = FrameLayout(this)
        frame.addView(root, FrameLayout.LayoutParams(-1, -1))
        sugBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sugScroll = ScrollView(this).apply { setBackgroundColor(BAR); visibility = View.GONE; elevation = dp(6).toFloat(); addView(sugBox) }
        frame.addView(sugScroll, FrameLayout.LayoutParams(-1, -2).apply { topMargin = dp(59) })
        frame.addView(overlayHost, FrameLayout.LayoutParams(-1, -1))
        val stageHost = FrameLayout(this)
        frame.addView(stageHost, FrameLayout.LayoutParams(-1, -1))
        stage = Stage(window, stageHost, BG)
        setContentView(frame)
        if (Build.VERSION.SDK_INT >= 35) {
            frame.setOnApplyWindowInsetsListener { v, ins ->
                val b = ins.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                val ime = ins.getInsets(android.view.WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, maxOf(b.bottom, ime.bottom))
                android.view.WindowInsets.CONSUMED
            }
            frame.requestApplyInsets()
            window.insetsController?.setSystemBarsAppearance(0, android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        }
        preferSmooth()
    }

    // ---------- Vollbild-Fenster (Tabs, Downloads) ----------
    private fun showOverlay(title: String, body: View, actions: List<Pair<String, () -> Unit>> = emptyList()) {
        val refresh = overlayView != null // dieselbe Ansicht neu aufbauen: ohne Animation, sonst flackert es
        overlayView?.let { overlayHost.removeView(it) }; overlayView = null
        overlayHost.removeAllViews(); hideKeyboard(); sugScroll.visibility = View.GONE
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG); isClickable = true }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(BAR); setPadding(dp(16), dp(6), dp(4), dp(6)) }
        head.addView(TextView(this).apply {
            text = title; setTextColor(TEXT); textSize = 18f; setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
        })
        for ((label, fn) in actions) head.addView(TextView(this).apply {
            text = label; setTextColor(ACCENT_LIGHT); textSize = 14f; gravity = Gravity.CENTER; setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(-2, dp(44)); setOnClickListener { fn() }
            Motion.touch(this)
        })
        head.addView(roundBtn("\u2715") { closeOverlay() })
        box.addView(head, LinearLayout.LayoutParams(-1, -2))
        box.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        overlayHost.addView(box, FrameLayout.LayoutParams(-1, -1))
        overlayView = box
        if (!refresh) Motion.appear(box, 0f, 160)
    }

    private fun closeOverlay() {
        val v = overlayView ?: return
        overlayView = null
        Motion.vanish(v, dp(20).toFloat()) { overlayHost.removeView(v) }
    }

    // ---------- Tab-Vorschau ----------
    /** Bildschirmfoto der sichtbaren Seite direkt von der Grafikkarte; done laeuft in jedem Fall. */
    private fun capture(t: Tab, done: () -> Unit = {}) {
        val w = t.web
        val covered = stage.busy || overlayHost.childCount > 0 || lockCover != null || sugScroll.visibility == View.VISIBLE
        if (covered || w.width <= 0 || w.height <= 0 || !w.isAttachedToWindow) { done(); return }
        try {
            val loc = IntArray(2); w.getLocationInWindow(loc)
            val height = minOf(w.height, w.width * 5 / 4)
            val bmp = Bitmap.createBitmap(360, maxOf(1, 360 * height / w.width), Bitmap.Config.ARGB_8888)
            android.view.PixelCopy.request(window, android.graphics.Rect(loc[0], loc[1], loc[0] + w.width, loc[1] + height), bmp,
                { result -> if (result == android.view.PixelCopy.SUCCESS) t.thumb = bmp; done() }, privHandler)
        } catch (e: Throwable) { done() }
    }

    private fun tabTitle(t: Tab) = if (hidden(t)) "\uD83D\uDD76 Privater Tab" else (if (t.private) "\uD83D\uDD76 " else "") + (if (t.url == START) "Startseite" else if (t.url == SETTINGS) "Einstellungen" else t.title.ifBlank { t.url })

    private fun thumbView(t: Tab): ImageView = ImageView(this).apply {
        tag = t
        setBackgroundColor(BG); scaleType = ImageView.ScaleType.MATRIX
        val b = if (hidden(t)) null else t.thumb
        if (b == null) setImageDrawable(placeholder(t))
        else {
            setImageBitmap(b)
            addOnLayoutChangeListener { v, l, _, r, _, _, _, _, _ ->
                if (r - l > 0) { val sc = (r - l).toFloat() / b.width; (v as ImageView).imageMatrix = Matrix().apply { setScale(sc, sc) } }
            }
        }
    }

    /** Fuer Tabs ohne Vorschaubild (noch nicht besucht): Flaeche mit Anfangsbuchstaben. */
    private fun placeholder(t: Tab) = object : android.graphics.drawable.Drawable() {
        private val letter = when {
            hidden(t) -> "\uD83D\uDD76"
            t.url == START -> "\u2302"
            t.url == SETTINGS -> "\u2699"
            else -> (Uri.parse(t.url).host?.removePrefix("www.")?.firstOrNull() ?: '\u2022').uppercase()
        }
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF6E659E.toInt(); textAlign = android.graphics.Paint.Align.CENTER; textSize = dp(40).toFloat()
        }
        override fun draw(c: Canvas) {
            c.drawColor(0xFF232039.toInt())
            c.drawText(letter, bounds.exactCenterX(), bounds.exactCenterY() - (paint.ascent() + paint.descent()) / 2, paint)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
    }

    private fun tabCard(t: Tab, thumbH: Int): FrameLayout {
        val card = FrameLayout(this).apply {
            background = flat(if (t.private) PRIV_BG else BAR, 14).also { if (t === current) it.setStroke(dp(2), ACCENT) else if (t.private) it.setStroke(dp(1), PRIV_LINE) }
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
        card.setOnClickListener { openFromOverview(t, card) }
        Motion.touch(card, 14); sortable(card, t, Motion.swipeAway(card) { closeTab(t); showTabs() })
        return card
    }

    private val tabViews = ArrayList<Pair<View, Tab>>()

    private fun sortable(v: View, t: Tab, swipe: View.OnTouchListener) {
        tabViews.add(v to t)
        Reorder.attach(v, swipe, { tabViews.filter { it.second.private == t.private }.map { it.first } }) { target ->
            val other = tabViews.firstOrNull { it.first === target }?.second ?: return@attach
            val to = tabs.indexOf(other)
            if (to >= 0 && tabs.remove(t)) { tabs.add(to.coerceAtMost(tabs.size), t); saveTabs(false); showTabs() }
        }
    }

    private fun tabsBody(): View {
        tabViews.clear()
        val mode = globalPrefs().getString("tabview", "raster")
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(10), dp(10), dp(24)) }
        fun section(list: List<Tab>) { when (mode) {
            "raster" -> list.chunked(2).forEach { pair ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                pair.forEach { t -> row.addView(tabCard(t, dp(200)), LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) }) }
                if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                box.addView(row, LinearLayout.LayoutParams(-1, -2))
            }
            "karten" -> list.forEachIndexed { i, t ->
                val h = dp(270)
                box.addView(tabCard(t, h - dp(36)), LinearLayout.LayoutParams(-1, h).apply { if (i > 0) topMargin = -dp(195) })
            }
            else -> list.forEach { t ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), dp(8), dp(4), dp(8))
                    background = flat(if (t.private) PRIV_BG else BAR, 12).also { if (t === current) it.setStroke(dp(2), ACCENT) else if (t.private) it.setStroke(dp(1), PRIV_LINE) } }
                row.addView(thumbView(t), LinearLayout.LayoutParams(dp(64), dp(80)))
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(4), 0); layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
                col.addView(TextView(this).apply { text = tabTitle(t); setTextColor(TEXT); textSize = 15f; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
                col.addView(TextView(this).apply { text = if (t.url == START || hidden(t)) "" else t.url; setTextColor(SUB); textSize = 12f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                row.addView(col)
                row.addView(roundBtn("\u2715", 16) { closeTab(t); showTabs() })
                row.setOnClickListener { openFromOverview(t, row) }
                Motion.touch(row, 12); sortable(row, t, Motion.swipeAway(row) { closeTab(t); showTabs() })
                box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            }
        } }
        fun header(txt: String, color: Int) = box.addView(TextView(this).apply {
            text = txt; setTextColor(color); textSize = 13f; setTypeface(typeface, Typeface.BOLD); setPadding(dp(6), dp(10), dp(6), dp(2))
        })
        val normal = tabs.filter { !it.private }; val priv = tabs.filter { it.private }
        if (priv.isEmpty()) section(normal) else {
            if (normal.isNotEmpty()) { header("Normale Tabs (${normal.size})", ACCENT_LIGHT); section(normal) }
            header("\uD83D\uDD76 Private Tabs (${priv.size})", PRIV_LINE); section(priv)
        }
        return ScrollView(this).apply { addView(box) }
    }

    private lateinit var stage: Stage
    private var flying = false
    private var tabScroll: ScrollView? = null

    // ---------- Fluessig: hoechste Bildrate der aktuellen Aufloesung ----------
    private fun preferSmooth() {
        @Suppress("DEPRECATION")
        val d = (if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay) ?: return
        val cur = d.mode
        val best = d.supportedModes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }.maxByOrNull { it.refreshRate } ?: return
        // nur anfordern, wenn das Handy Apps sonst langsamer zeigt (schont den Akku)
        if (best.refreshRate > cur.refreshRate + 1) window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }

    // ---------- Uebergaenge ----------
    private fun thumbOrPlaceholder(t: Tab): Bitmap = (if (hidden(t)) null else t.thumb) ?: Bitmap.createBitmap(360, 450, Bitmap.Config.ARGB_8888).also {
        val d = placeholder(t); d.setBounds(0, 0, 360, 450); d.draw(Canvas(it))
    }

    /** Aus der Uebersicht: die Vorschau waechst auf die ganze Seite. */
    private fun openFromOverview(t: Tab, from: View) {
        if (flying) return
        val thumb = from.findViewWithTag<View>(t)
        if (thumb == null || thumb.width == 0 || hidden(t)) { selectTab(t); closeOverlay(); return }
        flying = true
        val unloaded = t.pending != null
        val start = stage.rectOf(thumb); val full = stage.rectOf(content)
        val img = stage.layer(thumbOrPlaceholder(t), full)
        selectTab(t, animate = false)
        closeOverlay()
        stage.fly(img, full, start, full) {
            flying = false
            var done = false
            val finish = { if (!done) { done = true; stage.drop(img) } }
            if (unloaded && t.web.progress < 100) t.onVisible = { finish() }
            else t.web.postVisualStateCallback(1L, object : WebView.VisualStateCallback() { override fun onComplete(requestId: Long) { finish() } })
            img.postDelayed({ finish() }, if (unloaded) 1500 else 450)
        }
    }

    /** In die Uebersicht: die Seite schrumpft in ihre Karte. */
    private fun flyIntoOverview(t: Tab, body: ScrollView) {
        val thumb = body.findViewWithTag<View>(t)
        if (thumb == null || hidden(t) || t.thumb == null) return
        val full = stage.rectOf(content); val end = stage.rectOf(thumb)
        if (end.width() == 0 || end.top >= full.bottom) return
        flying = true
        val img = stage.layer(t.thumb!!, full)
        thumb.alpha = 0f
        stage.fly(img, full, full, end) { thumb.alpha = 1f; stage.remove(img); flying = false }
    }

    /** Neuer Tab waechst aus dem Tab-Zaehler heraus. */
    private fun growIn(v: View) {
        v.post {
            v.pivotX = v.width * 0.82f; v.pivotY = 0f
            v.scaleX = 0.82f; v.scaleY = 0.82f; v.translationY = dp(36).toFloat()
            v.animate().scaleX(1f).scaleY(1f).translationY(0f).setStartDelay(0).setDuration(260)
                .setInterpolator(android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)).start()
        }
    }

    // ---------- Zurueck / Vor mit Seitenwechsel ----------
    private fun navigate(dir: Int, ready: Bitmap? = null) {
        val w = current?.web ?: return
        if (if (dir < 0) !w.canGoBack() else !w.canGoForward()) return
        val go = { if (dir < 0) w.goBack() else w.goForward() }
        fun run(shot: Bitmap?) {
            if (shot == null || w !== current?.web) { go(); return }
            val area = stage.rectOf(content)
            val img = stage.layer(shot, area)
            go()
            var started = false
            val start = { if (!started) { started = true
                if (dir < 0) stage.slide(img, area.width().toFloat()) { stage.remove(img) } // alte Seite gleitet nach rechts weg
                else stage.slide(img, -area.width().toFloat()) { stage.remove(img) }
            } }
            w.postVisualStateCallback(2L, object : WebView.VisualStateCallback() { override fun onComplete(requestId: Long) { start() } })
            img.postDelayed({ start() }, 90)
        }
        if (ready != null) run(ready) else stage.shoot(content) { run(it) }
    }

    private var edgeShot: Bitmap? = null
    private var edgeShooting = false
    private var edgeBubble: TextView? = null

    private fun bubble(dir: Int, dx: Float, y: Float) {
        val size = dp(48)
        val b = edgeBubble ?: TextView(this).apply {
            text = if (dir < 0) "\u2190" else "\u2192"; setTextColor(TEXT); textSize = 20f; gravity = Gravity.CENTER
            background = flat(ACCENT, 24); elevation = dp(6).toFloat()
        }.also { (content.parent.parent as FrameLayout).addView(it, FrameLayout.LayoutParams(size, size)); edgeBubble = it }
        val pull = minOf(1f, Math.abs(dx) / dp(90))
        val x = if (dir < 0) -size + pull * (size + dp(8)) else resources.displayMetrics.widthPixels - pull * (size + dp(8))
        val top = IntArray(2); (b.parent as View).getLocationOnScreen(top)
        b.translationX = x; b.translationY = y - top[1] - size / 2 - dp(24)
        b.alpha = pull; val s = if (pull >= 1f) 1.12f else 0.85f + 0.15f * pull; b.scaleX = s; b.scaleY = s
    }

    private fun dropBubble() {
        val b = edgeBubble ?: return
        edgeBubble = null
        b.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(140).withEndAction { (b.parent as? ViewGroup)?.removeView(b) }.start()
    }

    // ---------- Auf der Leiste wischen wechselt den Tab ----------
    private var barDown = false
    private var barDrag = false
    private var barX = 0f
    private var barY = 0f
    private var barSpeed: android.view.VelocityTracker? = null
    private var barPeek: ImageView? = null
    private var barPeekTab: Tab? = null
    private var barShot: ImageView? = null   // Foto der Seite: laesst sich viel billiger bewegen als die Seite selbst
    private var barGen = 0

    private fun barSwipe(ev: MotionEvent): Boolean {
        val holder = current?.holder ?: return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val loc = IntArray(2); topBar.getLocationOnScreen(loc)
                barDown = overlayView == null && !flying && !address.hasFocus() && customView == null && lockCover == null &&
                    tabs.size > 1 && ev.rawY >= loc[1] && ev.rawY <= loc[1] + topBar.height
                barDrag = false; barX = ev.rawX; barY = ev.rawY
                barSpeed?.recycle(); barSpeed = if (barDown) android.view.VelocityTracker.obtain().apply { addMovement(ev) } else null
            }
            MotionEvent.ACTION_MOVE -> if (barDown) {
                barSpeed?.addMovement(ev)
                val dx = ev.rawX - barX
                if (!barDrag && Math.abs(dx) > dp(14) && Math.abs(dx) > 2 * Math.abs(ev.rawY - barY)) {
                    barDrag = true
                    current?.let { capture(it) } // Vorschau sichern, solange die Seite noch ruhig steht
                    val gen = ++barGen
                    stage.shoot(content, 0.5f) { bmp ->
                        if (bmp == null || gen != barGen || !barDrag) return@shoot
                        val img = stage.layer(bmp, stage.rectOf(content))
                        img.translationX += holder.translationX
                        holder.translationX = 0f; holder.alpha = 0f // unsichtbar, aber weiter bereit (sonst stockt es beim Wiedereinblenden)
                        barShot = img
                    }
                    val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(cancel); cancel.recycle()
                }
                if (barDrag) {
                    val kind = tabs.filter { it.private == current?.private } // normale und private Tabs getrennt
                    val next = kind.getOrNull(kind.indexOf(current) + if (dx < 0) 1 else -1)
                    val area = stage.rectOf(content)
                    if (next !== barPeekTab) {
                        barPeek?.let { stage.remove(it) }
                        barPeekTab = next
                        barPeek = next?.let { stage.layer(thumbOrPlaceholder(it), area) }
                    }
                    val move = if (next == null) dx * 0.22f else dx
                    barShot?.let { it.translationX = area.left + move } ?: run { holder.translationX = move }
                    barPeek?.translationX = area.left + move + if (dx < 0) area.width() else -area.width()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (barDown) {
                barDown = false
                if (!barDrag) return false
                barDrag = false
                barGen++
                val shot = barShot; barShot = null
                val moving: View = shot ?: holder
                val home = if (shot != null) stage.rectOf(content).left.toFloat() else 0f
                val restore = { holder.translationX = 0f; holder.alpha = 1f; shot?.let { stage.remove(it) }; Unit }
                barSpeed?.addMovement(ev); barSpeed?.computeCurrentVelocity(1000)
                val vx = barSpeed?.xVelocity ?: 0f
                val dx = ev.rawX - barX
                val area = stage.rectOf(content); val w = area.width().toFloat()
                val peek = barPeek; val next = barPeekTab
                barPeek = null; barPeekTab = null
                val go = ev.actionMasked == MotionEvent.ACTION_UP && next != null && (Math.abs(dx) > w * 0.3f || Math.abs(vx) > dp(600) && vx * dx > 0)
                if (go && peek != null && next != null) {
                    flying = true
                    stage.slide(moving, home + if (dx < 0) -w else w, 200)
                    stage.slide(peek, area.left.toFloat(), 200) {
                        restore()
                        selectTab(next, animate = false)
                        flying = false
                        peek.postDelayed({ stage.drop(peek) }, 120)
                    }
                } else {
                    stage.slide(moving, home, 180) { restore() }
                    peek?.let { p -> stage.slide(p, area.left + if (dx < 0) w else -w, 180) { stage.remove(p) } }
                }
                return true
            }
        }
        return false
    }

    private var tabsOpening = false

    private fun showTabs() {
        if (tabsOpening || flying) return
        val open = {
            tabsOpening = false
            val y = if (overlayView != null) tabScroll?.scrollY ?: 0 else 0 // nach dem Schliessen eines Tabs an der Stelle bleiben
            val first = overlayView == null
            val body = tabsBody() as ScrollView
            tabScroll = body
            showOverlay("Tabs (${tabs.size})", body, listOf("+ Neuer Tab" to { closeOverlay(); newTab(START) }, "+ Privat" to { closeOverlay(); newTab(START, true, true) }))
            if (y > 0) body.post { body.scrollTo(0, y) }
            val now = current
            if (first && now != null) body.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    body.viewTreeObserver.removeOnPreDrawListener(this)
                    flyIntoOverview(now, body)
                    return true
                }
            })
        }
        val t = current
        if (t == null || overlayView != null) open() else { tabsOpening = true; capture(t) { open() } }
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
        if (!BuildConfig.SELF_UPDATE) return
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
        lastTouch = System.currentTimeMillis()
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) pullBlocked = false
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && address.hasFocus()) {
            fun inside(v: View): Boolean {
                if (v.visibility != View.VISIBLE) return false
                val loc = IntArray(2); v.getLocationOnScreen(loc)
                return ev.rawX >= loc[0] && ev.rawX <= loc[0] + v.width && ev.rawY >= loc[1] && ev.rawY <= loc[1] + v.height
            }
            if (!inside(address) && !inside(sugScroll)) {
                topBar.isFocusableInTouchMode = true
                topBar.requestFocus(); hideKeyboard(); sugScroll.visibility = View.GONE
                current?.let { updateAddress(it) }
            }
        }
        if (barSwipe(ev)) return true
        if (overlayView == null) when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                edgeShot = null
                val w = resources.displayMetrics.widthPixels
                swipeEdge = when { ev.rawX < dp(28) -> 1; ev.rawX > w - dp(28) -> 2; else -> 0 }
                swipeX = ev.rawX; swipeY = ev.rawY
                val bar = IntArray(2); topBar.getLocationOnScreen(bar)
                val web = current?.web
                if (lockCover != null || customView != null || ev.rawY <= bar[1] + topBar.height || web == null || (swipeEdge == 1 && !web.canGoBack()) || (swipeEdge == 2 && !web.canGoForward())) swipeEdge = 0
                edgeShooting = false
            }
            MotionEvent.ACTION_MOVE -> if (swipeEdge != 0) {
                val dx = ev.rawX - swipeX
                val inward = if (swipeEdge == 1) dx > dp(12) else dx < -dp(12)
                if (inward && Math.abs(ev.rawY - swipeY) < Math.abs(dx)) {
                    if (!edgeShooting) { edgeShooting = true; stage.shoot(content) { edgeShot = it } } // Foto vor dem Pfeil
                    bubble(if (swipeEdge == 1) -1 else 1, dx, ev.rawY)
                } else dropBubble()
            }
            MotionEvent.ACTION_UP -> {
                dropBubble()
                if (swipeEdge != 0) {
                    val dx = ev.rawX - swipeX; val dy = ev.rawY - swipeY
                    if (Math.abs(dx) > dp(90) && Math.abs(dy) < Math.abs(dx) / 2) {
                        if (swipeEdge == 1 && dx > 0) navigate(-1, edgeShot)
                        else if (swipeEdge == 2 && dx < 0) navigate(1, edgeShot)
                    }
                }
                swipeEdge = 0
            }
            MotionEvent.ACTION_CANCEL -> { swipeEdge = 0; dropBubble() }
        }
        return super.dispatchTouchEvent(ev)
    }

    // ---------- Downloads als eigenes Fenster ----------
    private class DlRow(val id: Long, val name: String, val status: Int, val total: Long, val done: Long, val mime: String, val time: Long)

    private val dlTick = android.os.Handler(android.os.Looper.getMainLooper())

    private fun showDownloads() {
        val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(10), dp(10), dp(24)) }
        val own = Downloads.items.filter { it.profile == profile && !(it.private && privLockOn() && !privUnlocked) }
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

        val updaters = ArrayList<() -> Unit>()
        fun card() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(10), dp(6), dp(10)); background = flat(BAR, 12) }
        fun title(t: String) = TextView(this).apply { text = t; setTextColor(TEXT); textSize = 15f; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        fun sub(t: String) = TextView(this).apply { text = t; setTextColor(SUB); textSize = 12f }

        val all = ArrayList<Pair<Long, View>>()
        for (item in own) {
            val row = card()
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val name = title(item.name)
            val state = sub("")
            val bar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            }
            col.addView(name); col.addView(bar, LinearLayout.LayoutParams(-1, dp(12))); col.addView(state)
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            val btn = TextView(this).apply { setTextColor(ACCENT_LIGHT); textSize = 20f; gravity = Gravity.CENTER }
            btn.setOnClickListener {
                if (item.state == DL_RUNNING) Downloads.pause(item.id) else if (item.state == DL_CHECK) checkDialog(item) else Downloads.resume(this, item.id)
                updaters.forEach { it() }
            }
            row.addView(btn, LinearLayout.LayoutParams(dp(52), dp(52)))
            row.setOnClickListener { ownActions(item) }
            updaters.add {
                name.text = item.name
                state.text = Downloads.status(item)
                val running = item.state == DL_RUNNING
                bar.visibility = if (running || item.state == DL_PAUSED) View.VISIBLE else View.GONE
                bar.isIndeterminate = running && item.total <= 0
                if (item.total > 0) bar.progress = (item.done * 1000 / item.total).toInt()
                btn.visibility = if (item.state == DL_DONE) View.GONE else View.VISIBLE
                btn.text = when (item.state) { DL_RUNNING -> "\u275A\u275A"; DL_CHECK -> "\u26A0"; DL_ERROR -> "\u21BB"; else -> "\u25B6" }
            }
            all.add(item.time to row)
        }
        for (r in rows) {
            val state = when (r.status) {
                DownloadManager.STATUS_SUCCESSFUL -> "Fertig \u00B7 " + android.text.format.Formatter.formatShortFileSize(this, r.total)
                DownloadManager.STATUS_FAILED -> "Fehlgeschlagen"
                DownloadManager.STATUS_PAUSED, DownloadManager.STATUS_PENDING -> "Wartet \u2026"
                else -> "L\u00e4dt \u2026 " + (if (r.total > 0) (r.done * 100 / r.total).toString() + " %" else "")
            }
            val row = card()
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(title(r.name)); col.addView(sub(state))
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            row.setOnClickListener { downloadActions(dm, r) }
            all.add(r.time to row)
        }
        if (all.isEmpty()) box.addView(TextView(this).apply { text = "Noch keine Downloads."; setTextColor(SUB); setPadding(dp(8), dp(16), dp(8), dp(8)) })
        for ((_, v) in all.sortedByDescending { it.first }) box.addView(v, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        updaters.forEach { it() }
        val scroll = ScrollView(this).apply { addView(box) }
        showOverlay("Downloads", scroll,
            listOf("Ordner" to { try { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) } catch (e: Exception) { /* egal */ } }))
        // Fortschritt an Ort und Stelle auffrischen, bis das Fenster zu ist
        dlTick.removeCallbacksAndMessages(null)
        val shown = own.size
        val tick = object : Runnable {
            override fun run() {
                if (!scroll.isAttachedToWindow) return
                if (Downloads.items.count { it.profile == profile && !(it.private && privLockOn() && !privUnlocked) } != shown) { showDownloads(); return }
                updaters.forEach { it() }
                dlTick.postDelayed(this, 600)
            }
        }
        dlTick.postDelayed(tick, 600)
    }

    private fun ownActions(item: DlItem) {
        val list = ArrayList<Pair<String, () -> Unit>>()
        when (item.state) {
            DL_DONE -> {
                val u = Uri.parse(item.uri)
                list.add("\u00D6ffnen" to {
                    try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, item.mime.ifBlank { "*/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                    catch (e: Exception) { toast("Keine App zum \u00D6ffnen gefunden") }
                })
                list.add("Im Browser anzeigen" to {
                    if (item.mime.startsWith("image/") || item.mime.startsWith("text/") || item.mime.startsWith("video/") || item.mime.startsWith("audio/")) { closeOverlay(); newTab(item.uri) }
                    else toast("Dieser Dateityp l\u00e4sst sich hier nicht anzeigen \u2013 bitte \u00F6ffnen")
                })
                list.add("Datei l\u00f6schen" to { Downloads.remove(item.id, true); showDownloads() })
                list.add("Nur aus der Liste nehmen" to { Downloads.remove(item.id, false); showDownloads() })
            }
            DL_RUNNING -> {
                list.add("Pause" to { Downloads.pause(item.id) })
                list.add("Abbrechen" to { Downloads.remove(item.id, false); showDownloads() })
            }
            DL_CHECK -> list.add("Pr\u00fcfen" to { checkDialog(item) })
            else -> {
                list.add("Fortsetzen" to { Downloads.resume(this, item.id) })
                list.add("Entfernen" to { Downloads.remove(item.id, false); showDownloads() })
            }
        }
        menu(item.name, list)
    }

    private fun checkDialog(item: DlItem) {
        if (isFinishing || item.state != DL_CHECK) return
        darkDialog().setTitle("Download-W\u00e4chter")
            .setMessage("Diese Datei ist verd\u00e4chtig: ${item.name}\n\n${Downloads.suspicious(item) ?: ""}\n\nEmpfehlung: Datei l\u00f6schen.")
            .setPositiveButton("Datei l\u00f6schen") { _, _ -> Downloads.remove(item.id, false); toast("Datei gel\u00f6scht") }
            .setNegativeButton("Behalten") { _, _ -> Downloads.keep(item.id) }.show()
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

    /** Als Aktion eines Menueeintrags: macht ihn zur Zwischenueberschrift. */
    private val HEADER: () -> Unit = {}

    private fun menu(title: String?, items: List<Pair<String, () -> Unit>>) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(2), dp(6), dp(6)) }
        lateinit var dlg: AlertDialog
        for ((label, fn) in items) box.addView(TextView(this).apply {
            text = label
            if (fn === HEADER) {
                setTextColor(ACCENT_LIGHT); textSize = 13f; setTypeface(typeface, Typeface.BOLD); setPadding(dp(14), dp(16), dp(14), dp(2))
            } else {
                setTextColor(TEXT); textSize = 15f; setPadding(dp(14), dp(11), dp(14), dp(11))
                setOnClickListener { dlg.dismiss(); fn() }
                Motion.touch(this)
            }
        })
        val b = darkDialog()
        if (title != null) b.setTitle(title)
        dlg = b.setView(ScrollView(this).apply { addView(box) }).create()
        dlg.show()
    }

    private fun hideKeyboard() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(address.windowToken, 0)
    }

    // ---------- Tabs ----------
    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(priv: Boolean = false): WebView {
        // Eigenes Thema je Webansicht, damit sich "hell" pro Seite umschalten laesst (siehe applyDark)
        val w = WebView(android.view.ContextThemeWrapper(this, R.style.WebDark))
        if (priv) androidx.webkit.WebViewCompat.setProfile(w, PRIV_PROFILE) // eigener, getrennter Speicher wie Chrome-Inkognito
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
        (if (priv) androidx.webkit.ProfileStore.getInstance().getOrCreateProfile(PRIV_PROFILE).cookieManager else CookieManager.getInstance()).setAcceptThirdPartyCookies(w, true)
        try {
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.BACK_FORWARD_CACHE))
                androidx.webkit.WebSettingsCompat.setBackForwardCacheEnabled(w.settings, true)
        } catch (e: Throwable) { /* dann wird beim Zurueckgehen neu geladen */ }
        w.setFindListener { ord, num, _ ->
            if (w === current?.web) findCount.text = if (findInput.text.isEmpty()) "" else if (num == 0) "0" else "${ord + 1}/$num"
        }
        // Langes Druecken auf Link oder Bild (nicht auf der Startseite, dort gilt das Kachel-Menue)
        extraScripts(w)
        val ctxOk = ctxSetup(w, priv)
        if (!ctxOk) w.setOnLongClickListener {
            if ((w.url ?: "").startsWith("file:")) return@setOnLongClickListener false
            val r = w.hitTestResult
            when (r.type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE -> { val u = r.extra; if (u != null && isReal(u)) { linkMenu(u, priv); true } else false }
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                    val h = android.os.Handler(android.os.Looper.getMainLooper()) { m -> m.data.getString("url")?.takeIf { isReal(it) }?.let { linkMenu(it, priv) }; true }
                    w.requestFocusNodeHref(h.obtainMessage()); true
                }
                WebView.HitTestResult.IMAGE_TYPE -> { val u = r.extra; if (u != null && isReal(u)) { imageMenu(u, w, priv); true } else false }
                else -> false
            }
        }
        w.setDownloadListener { url, ua, cd, mime, _ ->
            download(url, ua, cd, mime, priv)
            w.post { afterDownloadStart(w) }
        }
        // Schnittstelle fuer Tresor-Vorschlag: nur ueber WebMessageListener, damit die Herkunft (Adresse der Seite) vom System kommt
        if (!priv && androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER)) {
            try {
                androidx.webkit.WebViewCompat.addWebMessageListener(w, "RaphtorPw", setOf("*")) { _, message, origin, isMain, reply ->
                    onPwMessage(message.data, origin, isMain, reply)
                }
                // Nur die eigene Einstellungsseite darf hier etwas aendern (Adresse wird beim Eintreffen geprueft)
                // (Meldet eine Seite hier etwas Falsches, kann sie damit nur das Neuladen per Wischen abschalten)
                androidx.webkit.WebViewCompat.addWebMessageListener(w, "RaphtorPull", setOf("*")) { _, message, _, _, _ ->
                    if (message.data == "1") pullBlocked = true
                }
                androidx.webkit.WebViewCompat.addWebMessageListener(w, "RaphtorSettings", setOf("*")) { view, message, _, isMain, _ ->
                    onSettingsMessage(view, message.data, isMain)
                }
                if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT))
                    androidx.webkit.WebViewCompat.addDocumentStartJavaScript(w, PW_JS, setOf("*"))
                if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT))
                    androidx.webkit.WebViewCompat.addDocumentStartJavaScript(w, PULL_JS, setOf("*"))
            } catch (e: Exception) { /* ohne Vorschlaege weiterarbeiten */ }
        }
        if (priv && androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER) &&
            androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)) try {
            androidx.webkit.WebViewCompat.addWebMessageListener(w, "RaphtorPull", setOf("*")) { _, message, _, _, _ -> if (message.data == "1") pullBlocked = true }
            androidx.webkit.WebViewCompat.addDocumentStartJavaScript(w, PULL_JS, setOf("*"))
        } catch (e: Exception) { /* ohne diese Hilfe weiterarbeiten */ }
        return w
    }

    // Von der Seite beim Antippen gemeldet: hier darf Ziehen nach unten nicht neu laden
    private var pullBlocked = false
    private val PULL_JS = """
(function () {
  if (typeof RaphtorPull === 'undefined') return;
  addEventListener('touchstart', function (e) {
    try {
      var path = e.composedPath ? e.composedPath() : [], block = false;
      for (var i = 0; i < path.length && !block; i++) {
        var n = path[i];
        if (!n || n.nodeType !== 1) continue;
        var c = getComputedStyle(n);
        var scroller = n !== document.documentElement && n !== document.body && n.scrollHeight > n.clientHeight + 1 && /(auto|scroll)/.test(c.overflowY);
        // Kasten in der Seite, der schon gescrollt ist (bei umgekehrten Listen wie Chats ist der Wert negativ)
        if (Math.abs(n.scrollTop) > 0.5) block = true;
        // Umgekehrte Liste (Chat): nach unten ziehen heisst dort "aeltere Nachrichten"
        else if (scroller && c.flexDirection === 'column-reverse') block = true;
        // Die Seite selbst scrollt nicht, der Finger liegt auf einer eigenen Liste: Ziehen gehoert der Liste
        else if (scroller && document.scrollingElement && document.scrollingElement.scrollHeight <= innerHeight + 1) block = true;
        // Seite verzichtet selbst auf das Ziehen (so haelt sich auch Chrome daran)
        else if (c.overscrollBehaviorY && c.overscrollBehaviorY !== 'auto') block = true;
        else if (c.touchAction === 'none' || c.touchAction === 'pan-x') block = true;
        // Seite, die gar nicht selbst scrollt (eigene Scroll-Flaeche, Karte, Spiel)
        else if ((n === document.documentElement || n === document.body) && c.overflowY === 'hidden') block = true;
      }
      if (block) RaphtorPull.postMessage('1');
    } catch (x) {}
  }, { capture: true, passive: true });
})();
"""

    private fun newTab(url: String, select: Boolean = true, priv: Boolean = false, lazy: Boolean = false): Tab {
        if (priv && !privSupported()) {
            toast("Private Tabs werden von der WebView dieses Handys nicht unterstützt (bitte „Android System WebView“ aktualisieren).")
            return current ?: tabs.firstOrNull() ?: newTab(START)
        }
        val w = createWebView(priv)
        w.clearSslPreferences()   // gemerkte Freigaben verwaltet nur unsere eigene Liste
        val tab = Tab(w, priv)
        // Pro Tab eine eigene Zieh-Huelle (eine gemeinsame merkt sich den ersten Webview und misst spaeter falsch)
        tab.holder = androidx.swiperefreshlayout.widget.SwipeRefreshLayout(this).apply {
            setColorSchemeColors(ACCENT); setProgressBackgroundColorSchemeColor(BAR)
            setOnRefreshListener { reloadTab(tab); postDelayed({ isRefreshing = false }, 4000) }
            // Auf der Fehlerseite wischt man im Minispiel nach unten: das darf kein Neuladen ausloesen
            // Nach dem Hochscrollen (Wisch bis ganz oben) darf der Schwung nicht als Zieh-Geste zaehlen: sonst laedt die Seite ploetzlich neu
            var lastScrollAt = 0L
            w.setOnScrollChangeListener { _, _, _, _, _ -> lastScrollAt = android.os.SystemClock.uptimeMillis() }
            setOnChildScrollUpCallback { _, _ -> tab.web.title == ERR_TITLE || pullBlocked || android.os.SystemClock.uptimeMillis() - lastScrollAt < 450 }
            isEnabled = (w.url ?: tab.url).let { it != START && it != SETTINGS }
            addView(w, ViewGroup.LayoutParams(-1, -1))
        }
        tab.url = url
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                if (req.isForMainFrame) tab.navUrl = req.url.toString()
                val u = req.url
                val s = u.scheme ?: return false
                if ((s == "http" || s == "https") && phishGuard(u.toString())) return true
                if (req.isForMainFrame && req.method == "GET" && (s == "http" || s == "https") && prefs().getBoolean("striptrack", true)) {
                    val clean = stripTracking(u)
                    if (clean != null) { view.loadUrl(clean); return true }
                }
                if (s == "http" || s == "https" || s == "file" || s == "content" || s == "about" || s == "data" || s == "blob") return false
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (e: Exception) { /* keine passende App */ }
                return true
            }
            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): android.webkit.WebResourceResponse? {
                val host = req.url.host
                if (!req.isForMainFrame && host != null && Blocker.isBlocked(host)) {
                    return android.webkit.WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
                }
                if (MEDIA_PATH.containsMatchIn(req.url.path ?: "") && tab.media.size < 60) tab.media.add(req.url.toString())
                return null
            }
            override fun onReceivedError(view: WebView, req: WebResourceRequest, err: android.webkit.WebResourceError) {
                if (!req.isForMainFrame || err.errorCode == ERROR_UNKNOWN) return
                showErrorPage(view, req.url.toString(), err.description?.toString() ?: "Unbekannter Fehler")
            }
            override fun onReceivedSslError(view: WebView, handler: android.webkit.SslErrorHandler, error: android.net.http.SslError) {
                onCertError(tab, view, handler, error)
            }
            // Ohne diese Methode beendet Android die ganze App, wenn der Seiten-Prozess abstuerzt oder wegen Speichermangel stirbt
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                view.post { tabs.firstOrNull { it.web === view }?.let { rendererGone(it) } }
                return true
            }
            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                if (url == "about:blank" || tab.pending != null) return
                tab.url = url
                if (tab === current) updateAddress(tab)
            }
            override fun onPageCommitVisible(view: WebView, url: String) { tab.onVisible?.invoke(); tab.onVisible = null }
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                tab.media.clear()
                tab.navUrl = url
                tab.holder?.isEnabled = url != START && url != SETTINGS // auf der Startseite stoert Ziehen-zum-Neuladen beim Verschieben
                applyDark(view, Uri.parse(url).host)
                tab.url = url
                if (tab === current) updateAddress(tab)
            }
            override fun onPageFinished(view: WebView, url: String) {
                tab.url = url
                if (tab.lens && url.contains("vsrid=")) { tab.lens = false; view.clearHistory() }
                if (!tab.private && !tab.lens && view.title != ERR_TITLE) addHistory(view.title ?: tab.title, url)
                tab.holder?.isRefreshing = false
                // Startseite im gewaehlten Design faerben (Hintergrund-Verlauf, Akzent, Dialoge)
                if (url == START) view.evaluateJavascript("(function(){var r=document.documentElement.style;r.setProperty('--c1','${DESIGN.c1}');r.setProperty('--c2','${DESIGN.c2}');r.setProperty('--accent','#%06X');r.setProperty('--panel','#%06X');})()".format(ACCENT and 0xFFFFFF, BAR and 0xFFFFFF), null)
                if (url == START) view.evaluateJavascript(logoJs(), null)
                if (url == SETTINGS) {
                    view.evaluateJavascript("(function(){var r=document.documentElement.style;r.setProperty('--c1','${DESIGN.c1}');r.setProperty('--c2','${DESIGN.c2}');r.setProperty('--accent','#%06X');r.setProperty('--panel','#%06X');})()".format(ACCENT and 0xFFFFFF, BAR and 0xFFFFFF), null)
                    pushSettings(view)
                }
                if (pwSuggest() && !tab.private) view.evaluateJavascript(PW_JS, null) // Rueckfall, falls das Start-Skript nicht unterstuetzt wird
                if (tab === current) { updateAddress(tab); progress.visibility = View.INVISIBLE }
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                if (tab === current) showProgress(p)
            }
            override fun onReceivedTitle(view: WebView, t: String?) { tab.title = t ?: tab.title }
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message): Boolean {
                val t = newTab("about:blank", true, tab.private)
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
                askSite(host, labels.joinToString(" und "), labels.joinToString("+").lowercase(), tab.private) { allowed ->
                    if (!allowed) request.deny()
                    else withAndroidPerm(androidPerms) { ok -> if (ok) request.grant(grant.toTypedArray()) else request.deny() }
                }
            }
            override fun onGeolocationPermissionsShowPrompt(origin: String, cb: android.webkit.GeolocationPermissions.Callback) {
                val host = Uri.parse(origin).host ?: origin
                askSite(host, "Standort", "standort", tab.private) { allowed ->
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
                view.setBackgroundColor(Color.BLACK)
                fullscreenBars(view)
                try { setPictureInPictureParams(pipParams(true)) } catch (e: Exception) { /* ohne Bild-in-Bild */ }
                privHandler.postDelayed({ if (customView != null) refreshPip() }, 500)
            }
            override fun onHideCustomView() { closeFullscreen() }
        }
        tabs.add(tab)
        if (lazy) {
            tab.pending = url
            tab.title = Uri.parse(url).host?.removePrefix("www.") ?: tab.title
        } else if (url != "about:blank") w.loadUrl(url)
        if (select) {
            selectTab(tab, animate = false)
            if (tabs.size > 1 && !lazy) tab.holder?.let { growIn(it) }
        } else updateCount()
        return tab
    }

    private fun selectTab(tab: Tab, animate: Boolean = true) {
        val previous = current
        previous?.let { if (it !== tab) capture(it) }
        current = tab
        tab.lastUsed = System.currentTimeMillis()
        tab.pending?.let { url ->
            tab.pending = null
            val state = tab.saved; tab.saved = null
            if (state == null || tab.web.restoreState(state) == null) tab.web.loadUrl(url)
        }
        content.removeAllViews()
        tab.holder?.let { (it.parent as? ViewGroup)?.removeView(it); content.addView(it, FrameLayout.LayoutParams(-1, -1)); it.isRefreshing = false
            it.animate().cancel(); it.translationX = 0f; it.translationY = 0f; it.scaleX = 1f; it.scaleY = 1f; it.alpha = 1f
            if (animate && previous != null && previous !== tab) { // von der Seite, auf der der Tab liegt
                val from = tabs.indexOf(previous); it.translationX = (if (from in 0 until tabs.indexOf(tab)) 1 else -1) * dp(56).toFloat()
                stage.slide(it, 0f, 220)
            } }
        progress.animate().cancel(); progress.visibility = View.INVISIBLE; progress.progress = 0
        tintTopBar(if (tab.private) 0xFF2A1445.toInt() else BAR)
        address.hint = if (tab.private) "Privater Tab – mit Google suchen" else "Mit Google suchen oder Adresse eingeben"
        hideFind()
        updateAddress(tab); updateCount()
        updatePrivLock()
    }

    private var lastCrash = 0L

    /** Ersetzt den WebView eines Tabs durch einen leeren, der erst beim Anzeigen wieder laedt. */
    private fun rebuild(old: Tab, url: String, state: Bundle?) {
        val i = tabs.indexOf(old)
        if (i < 0) return
        val fresh = newTab(url, select = false, priv = old.private, lazy = true) // erst neu anlegen, dann entfernen (privates Profil bleibt)
        tabs.remove(fresh); tabs[i] = fresh
        fresh.title = old.title; fresh.thumb = old.thumb; fresh.saved = state; fresh.lastUsed = old.lastUsed
        val wasCurrent = current === old
        (old.web.parent as? ViewGroup)?.removeView(old.web)
        (old.holder?.parent as? ViewGroup)?.removeView(old.holder)
        old.web.destroy()
        if (wasCurrent) { current = null; selectTab(fresh) } else updateCount()
    }

    private fun rendererGone(t: Tab) {
        var url = t.pending ?: t.url
        if (t === current) {
            val now = System.currentTimeMillis()
            if (now - lastCrash < 15000) url = START // dieselbe Seite stuerzt immer wieder ab: nicht endlos neu laden
            lastCrash = now
            toast("Die Seite wurde neu geladen (zu wenig Speicher oder Absturz).")
        }
        rebuild(t, url, null)
    }

    // Bei knappem Speicher lange unbenutzte Tabs entladen; sie laden beim Antippen wieder
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) return
        val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        if (am.isMusicActive) return // ein Tab koennte im Hintergrund abspielen
        val keep = if (level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE) 0 else 2
        tabs.filter { it !== current && it.pending == null && !it.private && !it.lens && isReal(it.url) }
            .sortedByDescending { it.lastUsed }.drop(keep)
            .forEach { t -> val state = Bundle(); t.web.saveState(state); rebuild(t, t.url, state) }
    }

    private fun closeTab(tab: Tab) {
        val i = tabs.indexOf(tab)
        if (i < 0) return
        tabs.removeAt(i)
        (tab.web.parent as? ViewGroup)?.removeView(tab.web)
        (tab.holder?.parent as? ViewGroup)?.removeView(tab.holder)
        if (tab.private) { tab.web.clearHistory(); tab.web.clearFormData() }
        tab.web.destroy()
        if (tab.private && tabs.none { it.private }) dropPrivateProfile()
        if (tabs.isEmpty()) { newTab(START); return }
        if (current === tab) selectTab(tabs[minOf(i, tabs.size - 1)]) else updateCount()
    }

    private fun updateCount() {
        val n = tabs.size.toString()
        if (tabCount.text.toString() != n) { tabCount.text = n; Motion.pop(tabCount) }
    }

    private var topColor = BAR
    private var topAnim: android.animation.ValueAnimator? = null
    private fun tintTopBar(color: Int) {
        topAnim?.cancel()
        topAnim = android.animation.ValueAnimator.ofArgb(topColor, color).apply {
            duration = 220
            addUpdateListener { topColor = it.animatedValue as Int; topBar.setBackgroundColor(topColor) }
            start()
        }
    }

    private fun showProgress(p: Int) {
        progress.animate().cancel()
        if (p in 1..99) {
            progress.alpha = 1f; progress.visibility = View.VISIBLE
            progress.setProgress(p, true)
        } else if (progress.visibility == View.VISIBLE) {
            progress.setProgress(100, true)
            progress.animate().alpha(0f).setStartDelay(160).setDuration(200)
                .withEndAction { progress.visibility = View.INVISIBLE; progress.progress = 0 }.start()
        }
    }

    private fun updateAddress(tab: Tab) {
        updateSecure(tab)
        if (address.hasFocus()) return
        address.setText(if (tab.url == START || tab.url == SETTINGS || tab.url == "about:blank") "" else tab.url)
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
    /** Sonst merkt sich der Tab die Datei-Adresse und laedt sie bei jedem App-Start erneut. */
    private fun afterDownloadStart(w: WebView) {
        val tab = tabs.firstOrNull { it.web === w } ?: return
        val page = if (w.copyBackForwardList().size == 0) null else w.url
        if (page == null || page == "about:blank") closeTab(tab) // Tab gab es nur fuer die Datei
        else { tab.url = page; if (tab === current) { updateAddress(tab); progress.visibility = View.INVISIBLE } }
    }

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

    private fun download(url: String, ua: String?, cd: String?, mime: String?, priv: Boolean = current?.private == true) {
        val name = URLUtil.guessFileName(url, cd, mime)
        val w = nameWarning(name)
        if (w == null) { startDownload(url, ua, mime, name, priv); return }
        darkDialog().setTitle(if (w.first) "⚠ Download-Wächter" else "Download-Wächter")
            .setMessage("$name\n\n${w.second}")
            .setPositiveButton("Trotzdem laden") { _, _ -> startDownload(url, ua, mime, name, priv) }
            .setNegativeButton("Abbrechen", null).show()
    }

    private fun startDownload(url: String, ua: String?, mime: String?, name: String, priv: Boolean) {
        try {
            val cm = if (priv && privSupported()) androidx.webkit.ProfileStore.getInstance().getOrCreateProfile(PRIV_PROFILE).cookieManager else CookieManager.getInstance()
            if (Downloads.supported && (url.startsWith("http://") || url.startsWith("https://"))) {
                // Fortschritt und Pause brauchen die Benachrichtigung
                if (Build.VERSION.SDK_INT >= 33) withAndroidPerm(listOf(android.Manifest.permission.POST_NOTIFICATIONS)) { }
                Downloads.start(this, url, ua, mime, name, profile, priv, if (priv) cm.getCookie(url) else null, current?.web?.url ?: "")
                Toast.makeText(this, "Download: $name", Toast.LENGTH_SHORT).show()
                return
            }
            val r = DownloadManager.Request(Uri.parse(url))
                .setMimeType(mime)
                .addRequestHeader("User-Agent", ua ?: "")
                .addRequestHeader("Cookie", cm.getCookie(url) ?: "")
                .addRequestHeader("Referer", Downloads.referer(current?.web?.url ?: "", url))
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

    private val listCache = HashMap<String, Pair<String, List<Triple<String, String, Long>>>>()
    private val entryJson = HashMap<Triple<String, String, Long>, String>()

    private fun loadList(key: String): MutableList<Triple<String, String, Long>> {
        val raw = prefs().getString(key, "[]") ?: "[]"
        listCache[key]?.let { if (it.first == raw) return ArrayList(it.second) }
        val out = ArrayList<Triple<String, String, Long>>()
        try {
            val a = org.json.JSONArray(raw)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Triple(o.optString("t"), o.getString("u"), o.optLong("d")))
            }
        } catch (e: Exception) { /* leer */ }
        listCache[key] = raw to ArrayList(out)
        return out
    }

    private fun saveList(key: String, l: List<Triple<String, String, Long>>) {
        if (entryJson.size > 8000) entryJson.clear()
        val raw = l.joinToString(",", "[", "]") { e -> entryJson.getOrPut(e) { org.json.JSONObject().put("t", e.first).put("u", e.second).put("d", e.third).toString() } }
        listCache[key] = raw to ArrayList(l)
        prefs().edit().putString(key, raw).apply()
    }

    private fun isReal(u: String) = u.startsWith("http://") || u.startsWith("https://")

    private fun addHistory(title: String, url: String) {
        if (!isReal(url)) return
        val l = loadList("history")
        if (l.isNotEmpty() && l[0].second == url) l.removeAt(0)
        l.add(0, Triple(title.ifBlank { url }, url, System.currentTimeMillis()))
        saveList("history", l.take(3000))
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

    @android.annotation.TargetApi(28) // Aufrufer pruefen die Android-Version (bioAvailable)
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

    private fun askSite(host: String, what: String, key: String, private: Boolean, result: (Boolean) -> Unit) {
        val keys = key.split("+") // je Art einzeln merken, damit die Freigaben-Liste stimmt
        val known = permData().optJSONObject(host)
        if (known != null) {
            if (keys.any { known.has(it) && !known.getBoolean(it) }) { result(false); return }
            if (keys.all { known.has(it) }) { result(true); return }
        }
        var answered = false
        val answer = { v: Boolean ->
            if (!answered) {
                answered = true
                if (!private) { // private Tabs hinterlassen keine gemerkte Entscheidung
                    val data = permData()
                    val o = data.optJSONObject(host) ?: org.json.JSONObject()
                    for (k in keys) o.put(k, v)
                    data.put(host, o)
                    prefs().edit().putString("perms", data.toString()).apply()
                }
                result(v)
            }
        }
        darkDialog().setTitle("Berechtigung")
            .setMessage("$host möchte auf $what zugreifen." + if (private) "" else "\nDie Entscheidung wird für diese Seite gemerkt (Menü → Freigaben dieser Seite).")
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

    private fun sitePerms(host: String) {
        val entry = permData().optJSONObject(host)
        fun state(key: String) = when { entry == null || !entry.has(key) -> "Fragen"; entry.getBoolean(key) -> "Erlaubt"; else -> "Blockiert" }
        menu("Freigaben: $host", listOf("Kamera" to "kamera", "Mikrofon" to "mikrofon", "Standort" to "standort").map { (label, key) ->
            "$label: ${state(key)}" to {
                val data = permData()
                val o = data.optJSONObject(host) ?: org.json.JSONObject()
                when (state(key)) { "Fragen" -> o.put(key, true); "Erlaubt" -> o.put(key, false); else -> o.remove(key) }
                if (o.length() == 0) data.remove(host) else data.put(host, o)
                prefs().edit().putString("perms", data.toString()).apply()
                sitePerms(host)
            }
        })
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
        autoSync()
        pendingSave?.let { p -> pendingSave = null; try { doSave(p.first, p.second, p.third) } catch (e: Exception) { toast(e.message ?: "Fehler") } }
        val list = try { Vault.list() } catch (e: Exception) { showVault(); return }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        lateinit var dlg: AlertDialog
        val syncRow = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)); background = flat(0x337C5CFF, 12) }
        syncRow.addView(TextView(this).apply { text = "📶 Mit PC abgleichen"; setTextColor(TEXT); textSize = 15f; setTypeface(typeface, Typeface.BOLD) })
        syncRow.addView(TextView(this).apply { text = syncStatus(); setTextColor(SUB); textSize = 12f })
        syncRow.addView(TextView(this).apply { text = "Am PC den Passwortmanager entsperren, beide im selben WLAN."; setTextColor(SUB); textSize = 11f })
        syncRow.setOnClickListener { dlg.dismiss(); showSync() }
        box.addView(syncRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        val here = current?.web?.url?.takeIf { it.startsWith("http") }?.let { Uri.parse(it).host }
        if (here != null && Vault.findForHost(here).isNotEmpty()) box.addView(TextView(this).apply {
            text = "⤵ Auf $here einfügen"; setTextColor(TEXT); textSize = 15f; setPadding(dp(14), dp(12), dp(14), dp(12)); background = flat(0x337C5CFF, 12)
            setOnClickListener { dlg.dismiss(); autofill() }
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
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

    // ---------- Tresor-Vorschlag und Speichern-Angebot (wie am PC) ----------
    private fun pwSuggest() = prefs().getBoolean("pwsuggest", true)
    private var pendingSave: Triple<String, String, String>? = null

    private fun neverList(): MutableList<String> = try {
        val a = org.json.JSONArray(prefs().getString("neversave", "[]")); (0 until a.length()).map { a.getString(it) }.toMutableList()
    } catch (e: Exception) { ArrayList() }

    private val PW_JS = """
(function () {
  if (window.__rpw || window.top !== window) return;
  if (typeof RaphtorPw === 'undefined') return;
  window.__rpw = 1;
  var pend = {}, seq = 0, lastSent = '', bubble = null;
  RaphtorPw.onmessage = function (e) { try { var m = JSON.parse(e.data); var f = pend[m.id]; if (f) { delete pend[m.id]; f(m); } } catch (x) {} };
  function ask(msg, cb) { msg.id = ++seq; if (cb) pend[msg.id] = cb; RaphtorPw.postMessage(JSON.stringify(msg)); }
  var TEXTLIKE = ['text', 'email', 'tel', ''];
  function vis(el) { return !!(el && (el.offsetWidth || el.offsetHeight || el.getClientRects().length)); }
  // Alle Eingabefelder in Dokumentreihenfolge, auch in offenen Shadow-DOMs (z. B. Reddit, viele Web-Komponenten)
  function allInputs() {
    var out = [];
    (function walk(n) {
      if (n.nodeType === 1) { if (n.tagName === 'INPUT') out.push(n); if (n.shadowRoot) walk(n.shadowRoot); }
      var c = n.firstChild; while (c) { walk(c); c = c.nextSibling; }
    })(document);
    return out;
  }
  function pwFor(el) {
    if (el.type === 'password') return el;
    return allInputs().filter(function (i) { return i.type === 'password' && vis(i); })[0] || null;
  }
  function userFor(pw) {
    var ins = allInputs();
    for (var i = ins.indexOf(pw) - 1; i >= 0; i--) { if (TEXTLIKE.indexOf(ins[i].type) >= 0 && vis(ins[i])) return ins[i]; }
    return null;
  }
  function realTarget(e) { return (e.composedPath && e.composedPath()[0]) || e.target; }
  function setVal(el, v) { Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(el, v); el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('change', { bubbles: true })); }
  function hide() { if (bubble) { bubble.remove(); bubble = null; } }
  function userish(t) {
    if (TEXTLIKE.indexOf(t.type) < 0) return false;
    var s = (t.getAttribute('autocomplete') || '') + ' ' + (t.name || '') + ' ' + (t.id || '') + ' ' + t.type;
    return /user|e-?mail|login|benutzer|account|identifier/i.test(s);
  }
  var curField = null;
  function place() {
    if (!bubble || !curField) return;
    var r = curField.getBoundingClientRect();
    var vh = window.innerHeight, bh = bubble.offsetHeight || 60;
    var top = r.bottom + 4;
    if (top + bh > vh && r.top - bh - 4 > 0) top = r.top - bh - 4;
    bubble.style.left = Math.max(4, Math.min(r.left, window.innerWidth - 240)) + 'px';
    bubble.style.top = top + 'px';
  }
  function show(field) {
    var pw = pwFor(field);
    if (!pw && !userish(field)) return;
    curField = field;
    ask({ t: 'query' }, function (r) {
      if (!r || r.state === 'none') return;
      hide();
      var host = document.createElement('div');
      host.style.cssText = 'position:fixed;z-index:2147483647;max-width:92vw;left:4px;top:0';
      var sh = host.attachShadow({ mode: 'closed' });
      var box = document.createElement('div');
      box.style.cssText = 'background:#1b1830;color:#fff;font:15px sans-serif;border:1px solid #7c5cff;border-radius:12px;padding:4px;box-shadow:0 6px 24px #0009;min-width:220px';
      function row(text, fn) {
        var d = document.createElement('div'); d.textContent = text; d.style.cssText = 'padding:12px 14px;border-radius:9px';
        d.addEventListener('pointerdown', function (e) { e.preventDefault(); fn(); });
        box.appendChild(d);
      }
      if (r.insecure) { var n = document.createElement('div'); n.textContent = '⚠ Seite nicht verschlüsselt (http)'; n.style.cssText = 'padding:6px 14px;font-size:12px;color:#ffb454'; box.appendChild(n); }
      if (r.state === 'locked') row('\uD83D\uDD11 Tresor entsperren \u2026', function () { hide(); ask({ t: 'open' }); });
      else (r.items || []).forEach(function (it) {
        row('\uD83D\uDD11 ' + (it.user || '(ohne Benutzername)'), function () {
          hide();
          ask({ t: 'cred', cid: it.id }, function (c) {
            if (!c || (!c.user && !c.pass)) return;
            var u = pw ? userFor(pw) : field;
            if (u && c.user) setVal(u, c.user);
            if (pw && c.pass) setVal(pw, c.pass);
          });
        });
      });
      sh.appendChild(box); document.documentElement.appendChild(host); bubble = host;
      place(); setTimeout(place, 150); setTimeout(place, 500);
    });
  }
  function trigger(e) {
    var t = realTarget(e);
    if (!t || t.tagName !== 'INPUT') return;
    if (t.type === 'password' || userish(t) || pwFor(t)) show(t);
  }
  document.addEventListener('focusin', function (e) { var t = realTarget(e); if (!t || t.tagName !== 'INPUT') hide(); else trigger(e); }, true);
  document.addEventListener('click', trigger, true);
  window.addEventListener('resize', place);
  window.addEventListener('scroll', place, true);
  if (window.visualViewport) { window.visualViewport.addEventListener('resize', place); window.visualViewport.addEventListener('scroll', place); }
  document.addEventListener('pointerdown', function (e) { if (bubble && e.target !== bubble) hide(); }, true);
  function grab() {
    var pws = allInputs().filter(function (p) { return p.type === 'password' && vis(p) && p.value; });
    if (!pws.length) return;
    var pw = pws[0], u = userFor(pw), user = u ? u.value : '';
    var key = user + '\u0000' + pw.value; if (key === lastSent) return; lastSent = key;
    ask({ t: 'captured', user: user, pass: pw.value });
  }
  document.addEventListener('submit', grab, true);
  function isSubmit(e) {
    var p = e.composedPath ? e.composedPath() : [e.target];
    for (var i = 0; i < p.length && i < 8; i++) {
      var el = p[i]; if (!el || el.nodeType !== 1) continue;
      var tag = el.tagName, ty = (el.getAttribute('type') || '').toLowerCase(), lab = (el.getAttribute('aria-label') || '') + ' ' + (el.getAttribute('title') || '');
      if (/passwort|password|anzeigen|show|hide|verbergen|eye/i.test(lab)) return false;
      if (tag === 'INPUT' && ty === 'submit') return true;
      if ((tag === 'BUTTON' || /BUTTON/.test(tag)) && ty !== 'button' && ty !== 'reset') return true;
    }
    return false;
  }
  document.addEventListener('click', function (e) { if (isSubmit(e)) grab(); }, true);
  document.addEventListener('keydown', function (e) { if (e.key === 'Enter') grab(); }, true);
})();
"""

    /** Nachrichten der Seite: Herkunft (Adresse) kommt vom System, nicht von der Seite. Nur Hauptfenster und https. */
    private fun onPwMessage(data: String?, origin: Uri, isMain: Boolean, reply: androidx.webkit.JavaScriptReplyProxy) {
        if (!isMain || data == null || origin.scheme != "https" && origin.scheme != "http") return
        val host = origin.host ?: return
        val m = try { org.json.JSONObject(data) } catch (e: Exception) { return }
        val id = m.optInt("id")
        fun send(o: org.json.JSONObject) { try { reply.postMessage(o.put("id", id).toString()) } catch (e: Exception) { /* Seite weg */ } }
        runOnUiThread {
            if (!pwSuggest()) { send(org.json.JSONObject().put("state", "none")); return@runOnUiThread }
            when (m.optString("t")) {
                "query" -> {
                    val o = org.json.JSONObject()
                    if (!Vault.exists()) o.put("state", "none")
                    else if (!Vault.isUnlocked()) o.put("state", "locked")
                    else {
                        val hits = Vault.findForHost(host)
                        if (hits.isEmpty()) o.put("state", "none")
                        else { o.put("state", "ok").put("insecure", origin.scheme == "http"); val a = org.json.JSONArray(); hits.forEach { a.put(org.json.JSONObject().put("id", it.id).put("user", it.user)) }; o.put("items", a) }
                    }
                    send(o)
                }
                "cred" -> {
                    val e = if (Vault.isUnlocked()) Vault.findForHost(host).firstOrNull { it.id == m.optString("cid") } else null
                    send(org.json.JSONObject().put("user", e?.user ?: "").put("pass", e?.pass ?: ""))
                }
                "open" -> showVault()
                "captured" -> offerSave(host, m.optString("user"), m.optString("pass"))
            }
        }
    }

    private fun doSave(host: String, user: String, pass: String) {
        val ex = Vault.findForHost(host).firstOrNull { it.user == user }
        Vault.save(ex?.id, host, user, pass, ex?.notes ?: "")
        toast(if (ex != null) "Passwort im Tresor aktualisiert" else "Im Tresor gespeichert")
    }

    private fun offerSave(host: String, user: String, pass: String) {
        if (pass.isEmpty() || pass.length > 500 || neverList().contains(host)) return
        val unlocked = Vault.exists() && Vault.isUnlocked()
        val ex = if (unlocked) Vault.findForHost(host).firstOrNull { it.user == user } else null
        if (ex != null && ex.pass == pass) return
        darkDialog().setTitle(if (ex != null) "Passwort aktualisieren?" else "Passwort speichern?")
            .setMessage("$host\nBenutzer: " + user.ifBlank { "(ohne)" } + (if (!unlocked) "\n\nDazu muss der Tresor geöffnet werden." else ""))
            .setPositiveButton("Speichern") { _, _ ->
                if (unlocked) try { doSave(host, user, pass) } catch (e: Exception) { toast(e.message ?: "Fehler") }
                else { pendingSave = Triple(host, user, pass); showVault() }
            }
            .setNeutralButton("Nie für diese Seite") { _, _ ->
                val l = neverList(); l.add(host); prefs().edit().putString("neversave", org.json.JSONArray(l).toString()).apply()
            }
            .setNegativeButton("Nicht jetzt", null).show()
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
        if (host == null || (u.scheme != "https" && u.scheme != "http")) { toast("Hier nicht möglich"); return }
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
    private val REQ_VOICE = 79
    private val REQ_LENS_PHOTO = 80
    private val REQ_LENS_PICK = 81
    private var fileCallback: android.webkit.ValueCallback<Array<Uri>>? = null
    private fun importVault() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        startActivityForResult(i, REQ_IMPORT)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        com.google.zxing.integration.android.IntentIntegrator.parseActivityResult(requestCode, resultCode, data)?.let { r ->
            r.contents?.let { onQr(it) }
            return
        }
        if (requestCode == REQ_VOICE) {
            val q = if (resultCode == RESULT_OK) data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
            if (!q.isNullOrBlank()) newTab("https://www.google.com/search?q=" + Uri.encode(q))
            return
        }
        if (requestCode == REQ_LENS_PHOTO) {
            if (resultCode == RESULT_OK) lensFile?.let { f -> analyzeImage { f.inputStream() } }
            return
        }
        if (requestCode == REQ_LENS_PICK) {
            val u = data?.data
            if (resultCode == RESULT_OK && u != null) analyzeImage { contentResolver.openInputStream(u) }
            return
        }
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
    // Dialoge nehmen die Farben des gewaehlten Designs (Hintergrund und Knoepfe)
    private fun darkDialog(): AlertDialog.Builder = object : AlertDialog.Builder(this, R.style.RaphtorDialog) {
        override fun show(): AlertDialog {
            val d = create()
            d.window?.setBackgroundDrawable(flat(BAR, 20).also { it.setStroke(dp(1), 0x33FFFFFF) })
            d.show()
            listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL).forEach { d.getButton(it)?.setTextColor(ACCENT_LIGHT) }
            return d
        }
    }

    // ---------- Logo der Startseite: Klick oeffnet eine Adresse (Standard: Homepage, aenderbar und abschaltbar) ----------
    private val LOGO_DEFAULT = "https://hub.raphuhn2000.de/"
    private fun isHttp(u: String) = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(u) && u.length <= 300
    private fun logoOn() = globalPrefs().getBoolean("logolink", true)
    private fun logoSaved(): String = globalPrefs().getString("logourl", "")?.takeIf { isHttp(it) } ?: LOGO_DEFAULT
    private fun animOn() = globalPrefs().getBoolean("anim", true)
    private fun logoShown() = globalPrefs().getBoolean("logoshow", true)
    private fun logoJs() = "window.setLogo&&setLogo(" + org.json.JSONObject.quote(if (logoOn()) logoSaved() else "") + "," + logoShown() + "," + animOn() + ")"
    private fun refreshLogo() { tabs.filter { it.web.url == START }.forEach { it.web.evaluateJavascript(logoJs(), null) } }

    private fun editLogoUrl() {
        val f = field("https://…", value = logoSaved())
        darkDialog().setTitle("Adresse des Logos").setView(form(f))
            .setPositiveButton("OK") { _, _ ->
                val t = f.text.toString().trim()
                if (t.isEmpty()) globalPrefs().edit().remove("logourl").apply()
                else if (isHttp(t)) globalPrefs().edit().putString("logourl", t).apply()
                else toast("Die Adresse muss mit http:// oder https:// beginnen")
                refreshLogo()
            }
            .setNeutralButton("Standard") { _, _ -> globalPrefs().edit().remove("logourl").apply(); refreshLogo() }
            .setNegativeButton("Abbrechen", null).show()
    }

    private fun chooseDesign() {
        val cur = DESIGN.id
        var sel = DESIGNS.indexOfFirst { it.id == cur }.coerceAtLeast(0)
        darkDialog().setTitle("Design")
            .setSingleChoiceItems(DESIGNS.map { it.name }.toTypedArray(), sel) { _, i -> sel = i }
            .setPositiveButton("OK") { _, _ ->
                if (DESIGNS[sel].id != cur) {
                    globalPrefs().edit().putString("design", DESIGNS[sel].id).commit()
                    saveTabs(true)
                    recreate() // baut die Oberflaeche mit den neuen Farben neu auf; die Tabs kommen aus der gespeicherten Liste zurueck
                }
            }
            .setNegativeButton("Abbrechen", null).show()
    }

    private fun showMenu() {
        var pop: android.widget.PopupWindow? = null
        val run = { fn: () -> Unit -> pop?.dismiss(); fn() }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(6), dp(6), dp(6))
            background = flat(BAR, 16).also { it.setStroke(dp(1), 0x33FFFFFF) }
        }
        fun symbol(sym: String, label: String, fn: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, dp(54), 1f)
            addView(TextView(this@MainActivity).apply { text = sym; setTextColor(TEXT); textSize = 19f; gravity = Gravity.CENTER })
            addView(TextView(this@MainActivity).apply { text = label; setTextColor(SUB); textSize = 10f; gravity = Gravity.CENTER })
            setOnClickListener { run(fn) }
            Motion.touch(this, 12)
        }
        val icons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        icons.addView(symbol("\u2192", "Vorw\u00e4rts") { navigate(1) })
        icons.addView(symbol(if (isBookmarked()) "\u2605" else "\u2606", "Merken") { toggleBookmark() })
        icons.addView(symbol("\u21BB", "Neu laden") { reloadTab(current) })
        icons.addView(symbol("\u2197", "Teilen") {
            current?.web?.url?.let { u -> startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, u), "Teilen")) }
        })
        card.addView(icons, LinearLayout.LayoutParams(-1, -2))
        val icons2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        icons2.addView(symbol("\uD83D\uDD0D", "Auf Seite") { showFind() })
        icons2.addView(symbol("\uD83C\uDF10", "\u00DCbersetzen") { translatePage() })
        card.addView(icons2, LinearLayout.LayoutParams(-1, -2))
        // Eintraege sammeln; die Reihenfolge darf der Nutzer durch Ziehen aendern
        val entries = LinkedHashMap<String, View>()
        var lines = 0
        fun line() { entries["-" + (++lines)] = View(this).apply { setBackgroundColor(0x22FFFFFF); layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { setMargins(dp(8), dp(4), dp(8), dp(4)) } } }
        fun item(id: String, label: String, color: Int = TEXT, fn: () -> Unit) {
            entries[id] = TextView(this).apply {
                text = label; setTextColor(color); textSize = 15f; setPadding(dp(14), dp(10), dp(14), dp(10)); setOnClickListener { run(fn) }
                layoutParams = LinearLayout.LayoutParams(-1, -2)
                Motion.touch(this)
            }
        }
        line()
        item("neu", "Neuer Tab") { newTab(START) }
        item("privat", "Neuer privater Tab") { newTab(START, true, true) }
        // Bild-in-Bild und Laden sitzen als Knoepfe am Videoplayer; hier nur, wenn das Geraet das nicht kann
        if (!Media.supported) {
            item("pip", "Bild-in-Bild (Video klein weiterschauen)") { startPip() }
            item("medien", "Video / Audio dieser Seite laden") { pageMedia() }
        }
        val curHost = try { Uri.parse(current?.web?.url ?: "").host } catch (e: Exception) { null }
        if (curHost != null && current?.web?.url?.startsWith("http") == true) item("freigaben", "Freigaben dieser Seite") { sitePerms(curHost) }
        if (!curHost.isNullOrEmpty()) item("dunkel","Dunkelmodus hier: " + (if (darkOff(curHost)) "aus" else "an")) { toggleDark(curHost) }
        item("lesezeichen", "Lesezeichen") { showList("Lesezeichen", "bookmarks", "Alle l\u00f6schen") }
        item("verlauf", "Verlauf") { showHistory() }
        item("downloads", "Downloads") { showDownloads() }
        line()
        item("pdf", "Als PDF speichern / drucken") { printPage() }
        item("qrzeigen", "QR-Code teilen / scannen") { showQr() }
        line()
        item("tresor", "\uD83D\uDD11  Passw\u00f6rter") { showVault() }
        line()
        item("einstellungen", "Einstellungen") { openSettings() }
        item("alletabs", "Alle Tabs schlie\u00dfen", SUB) { tabs.toList().forEach { closeTab(it) } }

        val fixed = card.childCount // die Symbolleisten oben bleiben
        val all = listOf("-1", "neu", "privat", "pip", "medien", "freigaben", "dunkel", "lesezeichen", "verlauf", "downloads", "-2", "pdf", "qrzeigen", "qrscan", "-3", "tresor", "autofill", "-4", "einstellungen", "alletabs")
        fun order(): MutableList<String> {
            val saved = (globalPrefs().getString("menuorder", "") ?: "").split(",").filter { it in all }
            return (saved + all.filter { it !in saved }).toMutableList()
        }
        fun fill() {
            while (card.childCount > fixed) card.removeViewAt(fixed)
            order().forEach { id -> entries[id]?.let { card.addView(it) } }
        }
        fill()
        for ((id, v) in entries) if (!id.startsWith("-")) Reorder.attach(v, null, { entries.values.toList() }) { target ->
            val to = entries.entries.firstOrNull { it.value === target }?.key ?: return@attach
            val list = order()
            val at = list.indexOf(to)
            list.remove(id); list.add(at.coerceIn(0, list.size), id)
            globalPrefs().edit().putString("menuorder", list.joinToString(",")).apply()
            fill()
        }

        val sv = ScrollView(this).apply { addView(card) }
        val width = minOf(dp(260), resources.displayMetrics.widthPixels - dp(24))
        card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        val maxH = (resources.displayMetrics.heightPixels * 0.82).toInt()
        pop = android.widget.PopupWindow(sv, width, minOf(card.measuredHeight, maxH), true).apply {
            elevation = dp(12).toFloat(); isOutsideTouchable = true
            animationStyle = R.style.PopupMotion
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        }
        pop.showAsDropDown(menuBtn, -(width - dp(44)), -dp(4))
    }

    // ---------- Dunkelmodus pro Seite (falls eine Seite dadurch schwarz bleibt) ----------
    private fun noDark(): Set<String> = prefs().getStringSet("nodark", emptySet()) ?: emptySet()

    // www.seite.de und m.seite.de zaehlen als dieselbe Seite
    private fun siteKey(host: String) = host.lowercase().removePrefix("www.").removePrefix("m.")

    private fun darkOff(host: String) = siteKey(host).let { key -> noDark().any { siteKey(it) == key } }

    private fun applyDark(w: WebView, host: String?) {
        val on = host.isNullOrEmpty() || !darkOff(host)
        // Helles Thema: die Seite bekommt "prefers-color-scheme: light", sonst bliebe ihr eigenes Dunkeldesign aktiv
        w.context.theme.applyStyle(if (on) R.style.WebDark else R.style.WebLight, true)
        w.setBackgroundColor(if (on) BG else Color.WHITE) // Seiten ohne eigene Hintergrundfarbe
        w.dispatchConfigurationChanged(resources.configuration) // Webansicht liest das Thema neu
        if (Build.VERSION.SDK_INT >= 33) w.settings.isAlgorithmicDarkeningAllowed = on
        else if (Build.VERSION.SDK_INT >= 29) {
            @Suppress("DEPRECATION")
            w.settings.forceDark = if (on) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
        }
    }

    private fun toggleDark(host: String) {
        val key = siteKey(host)
        val set = HashSet(noDark())
        val wasOff = set.removeAll { siteKey(it) == key }
        if (!wasOff) set.add(key)
        prefs().edit().putStringSet("nodark", set).apply()
        current?.web?.let { applyDark(it, host); it.reload() }
        toast("Dunkelmodus für $key: " + (if (wasOff) "an" else "aus"))
    }

    // ---------- Fehlerseite statt leerer Seite ----------
    // Neu laden: auf der Fehlerseite die urspruengliche Adresse noch einmal versuchen (die Fehlerseite selbst neu zu laden bliebe leer)
    private fun reloadTab(t: Tab?) {
        t ?: return
        val f = t.failed
        if (f != null && (t.web.title == ERR_TITLE || t.web.url?.startsWith("data:") == true)) t.web.loadUrl(f) else t.web.reload()
    }

    // ---------- Zertifikate, die Android nicht anerkennt: fragen statt einfach sperren ----------
    // Gemerkt wird "host:port" mit dem Fingerabdruck. Aendert sich das Zertifikat, wird neu gefragt.
    private val certSession = HashSet<String>()
    private val certAsking = HashMap<String, MutableList<android.webkit.SslErrorHandler>>()
    private fun certStore() = try { org.json.JSONObject(prefs().getString("certs", "{}") ?: "{}") } catch (e: Exception) { org.json.JSONObject() }
    private fun originOf(u: String?): String? {
        val x = Uri.parse(u ?: return null)
        val host = x.host?.lowercase() ?: return null
        if (x.scheme != "https" && x.scheme != "wss") return null
        return host + ":" + (if (x.port > 0) x.port else 443)
    }
    private fun isLocalHost(h: String) = !h.contains('.') && !h.contains(':') || h == "localhost" ||
        Regex("^(127\\.|10\\.|192\\.168\\.|169\\.254\\.|172\\.(1[6-9]|2\\d|3[01])\\.)[0-9.]+$").containsMatchIn(h) ||
        Regex("\\.(local|lan|localhost|fritz\\.box|home\\.arpa)$").containsMatchIn(h)
    private fun certPrint(c: android.net.http.SslCertificate): String? {
        val raw = android.net.http.SslCertificate.saveState(c)?.getByteArray("x509-certificate") ?: return null
        return java.security.MessageDigest.getInstance("SHA-256").digest(raw).joinToString(":") { "%02X".format(it) }
    }

    private fun onCertError(tab: Tab, view: WebView, handler: android.webkit.SslErrorHandler, error: android.net.http.SslError) {
        val url = error.url ?: (view.url ?: "")
        val origin = originOf(url)
        // Nur fuer die aufgerufene Seite selbst fragen; eingebundene Inhalte fremder Adressen bleiben gesperrt
        val main = origin != null && listOf(tab.navUrl, tab.url, view.url).any { originOf(it) == origin }
        val print = certPrint(error.certificate)
        if (origin == null || print == null) {
            handler.cancel()
            if (main) showErrorPage(view, url, "Das Sicherheitszertifikat der Seite ist ungültig oder abgelaufen.")
            return
        }
        val key = "$origin|$print"
        val known = certStore().optString(origin)
        if (known == print || key in certSession) { handler.proceed(); return }
        if (!main) { handler.cancel(); return }
        certAsking[key]?.let { it.add(handler); return }
        val waiting = mutableListOf(handler)
        certAsking[key] = waiting
        val host = origin.substringBeforeLast(':')
        val why = when (error.primaryError) {
            android.net.http.SslError.SSL_EXPIRED -> "Das Zertifikat ist abgelaufen."
            android.net.http.SslError.SSL_IDMISMATCH -> "Das Zertifikat gehört zu einer anderen Adresse."
            android.net.http.SslError.SSL_NOTYETVALID -> "Das Zertifikat ist noch nicht gültig."
            android.net.http.SslError.SSL_UNTRUSTED -> "Niemand Offizielles hat das Zertifikat bestätigt (selbst erstellt)."
            else -> "Das Zertifikat ist ungültig."
        }
        val advice = if (isLocalHost(host)) "Bei Routern, NAS, Proxmox oder Pi-hole im eigenen Netz ist das üblich."
            else "Achtung: Das ist eine Seite im Internet. Jemand könnte mitlesen oder sich als diese Seite ausgeben. Verbinde nur, wenn du sicher bist, und gib dort keine Passwörter oder Zahlungsdaten ein."
        val changed = if (known.isNotEmpty()) "\n\nDas Zertifikat ist NICHT mehr dasselbe wie beim letzten Mal." else ""
        var done = false
        fun answer(ok: Boolean) {
            if (done) return
            done = true
            certAsking.remove(key)
            waiting.forEach { if (ok) it.proceed() else it.cancel() }
            if (!ok) showErrorPage(view, url, "$why Du hast die Verbindung abgebrochen.")
        }
        val d = darkDialog().setTitle("Unsichere Verbindung")
            .setMessage("$host\n\n$why $advice$changed\n\nFingerabdruck: ${print.take(29)}…")
            .setNegativeButton("Abbrechen") { _, _ -> answer(false) }
            .setOnCancelListener { answer(false) }
        if (tab.private) d.setPositiveButton("Nur diesmal") { _, _ -> certSession.add(key); answer(true) }
        else {
            d.setNeutralButton("Nur diesmal") { _, _ -> certSession.add(key); answer(true) }
            d.setPositiveButton("Verbinden und merken") { _, _ ->
                prefs().edit().putString("certs", certStore().put(origin, print).toString()).apply()
                answer(true)
            }
        }
        d.show()
    }

    // Liste der gemerkten Freigaben; hier werden sie auch wieder entfernt
    private fun showCerts(after: () -> Unit) {
        val store = certStore()
        val hosts = store.keys().asSequence().toList().sorted()
        if (hosts.isEmpty() && certSession.isEmpty()) { toast("Keine Zertifikats-Freigaben vorhanden"); return }
        fun drop(list: List<String>) {
            list.forEach { h -> store.remove(h); certSession.removeAll { it.startsWith("$h|") } }
            prefs().edit().putString("certs", store.toString()).apply()
            tabs.forEach { it.web.clearSslPreferences() }
            toast("Freigabe entfernt")
            after()
        }
        val all = (hosts + certSession.map { it.substringBefore('|') }).distinct().sorted()
        darkDialog().setTitle("Freigabe zum Entfernen antippen")
            .setItems(all.toTypedArray()) { _, i -> drop(listOf(all[i])) }
            .setPositiveButton("Alle entfernen") { _, _ -> drop(all) }
            .setNegativeButton("Schließen", null).show()
    }

    private fun showErrorPage(view: WebView, url: String, reason: String) {
        tabs.firstOrNull { it.web === view }?.failed = url
        // Fehlerseite mit Minispiel (Raptor-Snake) aus den Assets, in den Farben des gewaehlten Designs; ohne Asset die einfache Seite
        try {
            fun hex(c: Int) = String.format("#%06X", c and 0xFFFFFF)
            val cols = org.json.JSONObject().put("c1", DESIGN.c1).put("c2", DESIGN.c2).put("accent", hex(ACCENT)).put("light", hex(ACCENT_LIGHT))
            val init = "<script>window.__INIT=" + org.json.JSONObject().put("u", url).put("r", reason).put("c", cols).toString() + ";</script>"
            val page = assets.open("offline.html").bufferedReader().use { it.readText() }.replace("<!--INIT-->", init)
            view.loadDataWithBaseURL(url, page, "text/html", "utf-8", url)
            return
        } catch (e: Exception) { /* Rueckfall unten */ }
        val u = android.text.TextUtils.htmlEncode(url); val r = android.text.TextUtils.htmlEncode(reason)
        val html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'><title>$ERR_TITLE</title></head>" +
            "<body style='background:#14121f;color:#f2f2f8;font-family:sans-serif;padding:28px'>" +
            "<h2>Seite nicht erreichbar</h2><p style='color:#b9b3d6;word-break:break-all'>$u</p><p>$r</p>" +
            "<p><a href='$u' style='display:inline-block;background:#7c5cff;color:#fff;padding:12px 22px;border-radius:12px;text-decoration:none'>Erneut versuchen</a></p></body></html>"
        view.loadDataWithBaseURL(url, html, "text/html", "utf-8", url)
    }

    // ---------- Langes Druecken auf Link / Bild / Video / Audio ----------
    private val CTX_JS = """
(function(){
 if (window.__raphCtx || location.protocol === 'file:') return; window.__raphCtx = 1;
 function abs(u){ try { return new URL(u, document.baseURI).href; } catch(e) { return ''; } }
 document.addEventListener('contextmenu', function(ev){
  try {
   if (!ev.isTrusted) return;
   var nodes = (ev.composedPath ? ev.composedPath() : [ev.target]).slice(0, 25);
   if (document.elementsFromPoint) nodes = nodes.concat(document.elementsFromPoint(ev.clientX, ev.clientY).slice(0, 12));
   var r = {link:'', img:'', media:'', kind:''};
   for (var i = 0; i < nodes.length; i++) {
    var n = nodes[i]; if (!n || n.nodeType !== 1) continue; var t = n.tagName;
    if (!r.link && t === 'A' && n.href) r.link = n.href;
    if (!r.img && t === 'IMG') r.img = n.currentSrc || n.src || '';
    if (!r.media && (t === 'VIDEO' || t === 'AUDIO')) {
     r.kind = t.toLowerCase();
     var src = n.currentSrc || n.src || '';
     if (!src) { var so = n.querySelector('source'); if (so) src = so.src || ''; }
     r.media = src || ' ';
     if (t === 'VIDEO' && !r.img && n.poster) r.img = abs(n.poster);
    }
    if (!r.img) { var bg = getComputedStyle(n).backgroundImage; var m = /url\(["']?([^"')]+)["']?\)/.exec(bg || ''); if (m && m[1].indexOf('data:image/svg') !== 0) r.img = abs(m[1]); }
   }
   if (r.link || r.img || r.media) window.RaphtorCtx.postMessage(JSON.stringify(r));
  } catch(e) {}
 }, true);
})();
"""

    private fun ctxSetup(w: WebView, priv: Boolean): Boolean {
        if (!androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER) ||
            !androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)) return false
        return try {
            androidx.webkit.WebViewCompat.addWebMessageListener(w, "RaphtorCtx", setOf("*")) { _, message, _, _, _ ->
                try {
                    val o = org.json.JSONObject(message.data ?: return@addWebMessageListener)
                    ctxMenu(o.optString("link"), o.optString("img"), o.optString("media").trim(), o.optString("kind"), priv, w)
                } catch (e: Exception) { /* ungueltig */ }
            }
            androidx.webkit.WebViewCompat.addDocumentStartJavaScript(w, CTX_JS, setOf("*"))
            true
        } catch (e: Exception) { false }
    }

    private fun ctxMenu(link: String, img: String, media: String, kind: String, priv: Boolean, w: WebView) {
        val ua = w.settings.userAgentString
        val items = ArrayList<Pair<String, () -> Unit>>()
        if (media.isNotEmpty()) {
            val what = if (kind == "audio") "Audio" else "Video"
            items.add("$what herunterladen" to { saveMedia(media, ua) })
            if (isReal(media)) items.add("$what-Adresse kopieren" to { copyText(what, media) })
        }
        if (img.isNotEmpty()) {
            items.add("Bild herunterladen" to { saveMedia(img, ua) })
            if (isReal(img)) {
                items.add("Bild in neuem Tab öffnen" to { newTab(img, true, priv) })
                items.add("Bildadresse kopieren" to { copyText("Bild", img) })
            }
        }
        if (link.isNotEmpty() && isReal(link)) {
            items.add("Link in neuem Tab öffnen" to { newTab(link, true, priv) })
            items.add("Link in privatem Tab öffnen" to { newTab(link, true, true) })
            items.add("Link kopieren" to { copyText("Link", link) })
            items.add("Link teilen" to { shareText(link) })
        }
        if (items.isEmpty()) return
        runOnUiThread { menu((media.ifEmpty { img.ifEmpty { link } }).take(70), items) }
    }

    private fun saveMedia(url: String, ua: String?) {
        when {
            isReal(url) && isStream(url) -> loadStream(url, ua)
            isReal(url) && !url.substringBefore('?').endsWith(".mpd", true) -> download(url, ua, null, null)
            url.startsWith("data:") -> saveDataUrl(url)
            url.startsWith("blob:") -> toast("Dieses Medium wird von der Seite als Datenstrom geliefert und lässt sich so nicht direkt laden.")
            else -> toast("Dieses Medium lässt sich nicht direkt laden (Streaming).")
        }
    }

    private fun saveDataUrl(url: String) {
        try {
            val m = Regex("^data:([\\w/+.-]+);base64,(.*)$", RegexOption.DOT_MATCHES_ALL).matchEntire(url) ?: throw Exception("Format")
            val mime = m.groupValues[1]
            val bytes = android.util.Base64.decode(m.groupValues[2], android.util.Base64.DEFAULT)
            val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
            val name = "raphtor-" + System.currentTimeMillis() + "." + ext
            if (Build.VERSION.SDK_INT >= 29) {
                val cv = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name); put(android.provider.MediaStore.Downloads.MIME_TYPE, mime)
                }
                val uri = contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: throw Exception("Speichern")
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            } else {
                File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), name).writeBytes(bytes)
            }
            Toast.makeText(this, "Gespeichert: $name", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) { toast("Speichern fehlgeschlagen") }
    }

    // ---------- Privater Tab: eigenes WebView-Profil (getrennter Speicher, wird beim Schliessen geloescht) ----------
    private fun privSupported() = androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.MULTI_PROFILE)

    private fun dropPrivateProfile() {
        Downloads.forgetPrivate()
        if (!privSupported()) return
        fun tryDelete(): Boolean = try { androidx.webkit.ProfileStore.getInstance().deleteProfile(PRIV_PROFILE); true } catch (e: Exception) { false }
        if (tryDelete()) return
        // WebView gibt das Profil teils erst kurz nach dem Schliessen frei
        privHandler.postDelayed({ if (tabs.none { it.private }) tryDelete() }, 1500)
        privHandler.postDelayed({ if (tabs.none { it.private }) tryDelete() }, 6000)
    }

    // Reste eines frueheren Starts (App im Hintergrund beendet) aufraeumen
    private fun sweepPrivate() {
        if (!privSupported()) return
        try { androidx.webkit.ProfileStore.getInstance().deleteProfile(PRIV_PROFILE) } catch (e: Exception) { /* gab keins */ }
    }

    // ---------- Schloss-Symbol und Verbindungsdetails ----------
    private fun updateSecure(tab: Tab) {
        val u = tab.url
        when {
            u.startsWith("https://") -> { secureIcon.text = "\uD83D\uDD12"; secureIcon.visibility = View.VISIBLE }
            u.startsWith("http://") -> { secureIcon.text = "\u26A0"; secureIcon.setTextColor(0xFFFFB74D.toInt()); secureIcon.visibility = View.VISIBLE }
            else -> secureIcon.visibility = View.GONE
        }
    }

    private fun showSecurity() {
        val t = current ?: return
        val u = t.web.url ?: t.url
        val host = Uri.parse(u).host ?: u
        if (u.startsWith("http://")) {
            darkDialog().setTitle("Nicht sicher").setMessage("$host\n\nDie Verbindung ist nicht verschlüsselt. Gib hier keine Passwörter oder persönlichen Daten ein.").setPositiveButton("OK", null).setNeutralButton("Freigaben") { _, _ -> sitePerms(host) }.show()
            return
        }
        val c = t.web.certificate
        val msg = StringBuilder("$host\n\nDie Verbindung ist verschlüsselt.")
        if (c != null) {
            msg.append("\n\nAusgestellt für: ").append(c.issuedTo?.cName ?: "?")
            msg.append("\nAusgestellt von: ").append(c.issuedBy?.cName ?: "?")
            val until = if (Build.VERSION.SDK_INT >= 29) c.validNotAfterDate?.let { java.text.DateFormat.getDateInstance().format(it) } else c.validNotAfter
            if (until != null) msg.append("\nGültig bis: ").append(until)
        }
        darkDialog().setTitle("Sichere Verbindung").setMessage(msg.toString()).setPositiveButton("OK", null).setNeutralButton("Freigaben") { _, _ -> sitePerms(host) }.show()
    }

    // ---------- Tracking-Parameter entfernen ----------
    private fun stripTracking(u: Uri): String? {
        val names = u.queryParameterNames
        if (names.isEmpty()) return null
        val yt = (u.host ?: "").let { it == "youtu.be" || it == "youtube.com" || it.endsWith(".youtube.com") }
        val drop = names.filter { val l = it.lowercase(); l.startsWith("utm_") || l in TRACK_PARAMS || (yt && l == "si") }
        if (drop.isEmpty()) return null
        val b = u.buildUpon().clearQuery()
        for (k in names) if (k !in drop) for (v in u.getQueryParameters(k)) b.appendQueryParameter(k, v)
        return b.build().toString()
    }

    // ---------- Cookie-Banner ablehnen + Passkeys ----------
    private val CB_JS = """
(function(){
 if (window.__raphCb || location.protocol === 'file:') return; window.__raphCb = 1;
 var SEL = '#onetrust-banner-sdk,#onetrust-consent-sdk,#CybotCookiebotDialog,#CybotCookiebotDialogBodyUnderlay,.cc-window,#cookie-banner,#cookieBanner,.cookie-banner,.cookiebanner,.cookie-notice,#cookie-law-info-bar,.fc-consent-root,div[id^="sp_message_container"],.qc-cmp2-container,#usercentrics-root,#cmpbox,.cmpbox,#didomi-host,#gdpr-cookie-message,.truste_overlay,#cookiescript_injected,.osano-cm-window,#cmp-app-container';
 function ready(f){ if (document.documentElement) f(); else setTimeout(function(){ ready(f); }, 5); }
 function css(t){ var s = document.createElement('style'); s.textContent = t; (document.head || document.documentElement).appendChild(s); }
 ready(function(){
  css(SEL + '{display:none!important}');
  css('html.sp-message-open,body.sp-message-open,html.sp-message-open body,html.fc-dialog-open,body.fc-dialog-open,body.modal-open-cmp{overflow:auto!important;position:static!important;height:auto!important}');
  setInterval(function(){
   try {
    if (!document.querySelector(SEL)) return;
    [document.documentElement, document.body].forEach(function(el){
     if (!el) return; var cs = getComputedStyle(el);
     if (cs.overflowY === 'hidden' || cs.overflowY === 'clip') el.style.setProperty('overflow', 'auto', 'important');
     if (cs.position === 'fixed' && el === document.body) el.style.setProperty('position', 'static', 'important');
    });
   } catch(e) {}
  }, 1000);
  var REJECT = /^(alle ablehnen|ablehnen|nur notwendige( cookies)?( akzeptieren| zulassen)?|nur erforderliche( cookies)?|nur essenzielle( cookies)?|notwendige cookies akzeptieren|reject all|reject|decline( all)?|only necessary|necessary only|deny( all)?|refuse all)${'$'}/i;
  var BOX = '[id*="cookie" i],[class*="cookie" i],[id*="consent" i],[class*="consent" i],[id*="onetrust" i],[id*="cmp" i],[class*="cmp" i],[role=dialog],[aria-modal=true]';
  var tries = 0;
  var tm = setInterval(function(){
   if (++tries > 20) { clearInterval(tm); return; }
   var bs = document.querySelectorAll('button,a[role=button],[role=button],a.btn');
   for (var i = 0; i < bs.length; i++) {
    var b = bs[i];
    if (REJECT.test((b.textContent || '').trim()) && b.closest(BOX)) { try { b.click(); } catch(e) {} clearInterval(tm); return; }
   }
  }, 700);
 });
})();
"""

    private fun extraScripts(w: WebView) {
        Sponsor.attach(w) { prefs().getBoolean("sponsor", true) }
        YtAds.set(w, prefs().getBoolean("adblock", true))
        Media.attach(w, ::onMediaButton)
        try {
            if (prefs().getBoolean("cookiebanner", true) &&
                androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT))
                androidx.webkit.WebViewCompat.addDocumentStartJavaScript(w, CB_JS, setOf("*"))
        } catch (e: Exception) { /* ohne Banner-Filter */ }
        try {
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_AUTHENTICATION))
                androidx.webkit.WebSettingsCompat.setWebAuthenticationSupport(w.settings, androidx.webkit.WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_BROWSER)
        } catch (e: Throwable) { /* keine Passkeys */ }
    }

    // ---------- Sprachsuche ----------
    private fun startVoice() {
        try {
            startActivityForResult(Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Jetzt sprechen"), REQ_VOICE)
        } catch (e: Exception) { toast("Auf diesem Handy ist keine Spracheingabe installiert") }
    }

    // ---------- Kamerasuche: Objekt fotografieren, Vorschlaege anzeigen (Erkennung laeuft auf dem Handy) ----------
    private fun takeLensPhoto() {
        withAndroidPerm(listOf(android.Manifest.permission.CAMERA)) { ok ->
            if (!ok) { toast("Ohne Kamera-Berechtigung geht das nicht"); return@withAndroidPerm }
            try {
                val dir = File(cacheDir, "images").apply { mkdirs() }
                val f = File(dir, "lens.jpg"); lensFile = f
                val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)
                startActivityForResult(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                    .putExtra(android.provider.MediaStore.EXTRA_OUTPUT, uri)
                    .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION), REQ_LENS_PHOTO)
            } catch (e: Exception) { toast("Kamera konnte nicht gestartet werden") }
        }
    }

    /**
     * Foto verkleinern und per Google-Bildersuche (Lens) abgleichen. Hochgeladen wird in der WebView selbst,
     * damit Upload und Ergebnisseite dieselbe Google-Sitzung nutzen (sonst bleibt die Ergebnisseite ohne Bild haengen).
     */
    private fun analyzeImage(open: () -> java.io.InputStream?) {
        val wait = darkDialog().setMessage("Bild wird vorbereitet \u2026").setCancelable(false).show()
        Thread {
            var page: String? = null
            try {
                val bytes = open()?.use { it.readBytes() } ?: throw Exception("leer")
                val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var sample = 1
                while (o.outWidth / sample > 2000 || o.outHeight / sample > 2000) sample *= 2
                val raw = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                    ?: throw Exception("Bild")
                val rot = when (android.media.ExifInterface(java.io.ByteArrayInputStream(bytes)).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                    6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
                }
                var bmp = if (rot != 0f) Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(rot) }, true) else raw
                val longest = maxOf(bmp.width, bmp.height)
                if (longest > 1200) { val f = 1200f / longest; bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt(), (bmp.height * f).toInt(), true) }
                val jpg = java.io.ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
                page = lensPage(android.util.Base64.encodeToString(jpg, android.util.Base64.NO_WRAP), bmp.width, bmp.height)
            } catch (e: Exception) { /* Meldung unten */ } catch (e: OutOfMemoryError) { /* Meldung unten */ }
            runOnUiThread {
                wait.dismiss()
                val html = page
                if (html == null) toast("Das Bild konnte nicht gelesen werden.")
                else {
                    val tab = newTab("about:blank", priv = current?.private == true)
                    tab.lens = true
                    tab.web.loadDataWithBaseURL("https://www.google.com/", html, "text/html", "utf-8", null)
                }
            }
        }.start()
    }

    private fun lensPage(b64: String, w: Int, h: Int) = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Kamerasuche</title></head><body style="background:#14121f;color:#f2f2f8;font:18px sans-serif;text-align:center;padding-top:30vh">
<div>Bild wird mit Google abgeglichen …</div>
<form id="f" method="post" enctype="multipart/form-data" style="display:none">
<input type="file" id="i" name="encoded_image"><input name="processed_image_dimensions" value="$w,$h"></form>
<script>
var s=atob("$b64"),a=new Uint8Array(s.length);for(var k=0;k<s.length;k++)a[k]=s.charCodeAt(k);
var d=new DataTransfer();d.items.add(new File([a],"foto.jpg",{type:"image/jpeg"}));
document.getElementById("i").files=d.files;
var f=document.getElementById("f");f.action="https://lens.google.com/v3/upload?hl=de&re=df&st="+Date.now();
var k="lens${System.currentTimeMillis()}";
if(sessionStorage.getItem(k)){document.querySelector("div").textContent="Diese Suche ist abgeschlossen. Für eine neue Suche die Kamera erneut öffnen.";}
else{sessionStorage.setItem(k,"1");f.submit();}
</script></body></html>"""

    // ---------- Seite als PDF speichern / drucken ----------
    private fun printPage() {
        val w = current?.web ?: return
        if ((w.url ?: START).startsWith("file:")) { toast("Öffne zuerst eine Webseite"); return }
        val name = (w.title ?: "").replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().take(60).ifBlank { "Seite" }
        try {
            (getSystemService(Context.PRINT_SERVICE) as android.print.PrintManager)
                .print(name, w.createPrintDocumentAdapter(name), android.print.PrintAttributes.Builder().build())
        } catch (e: Exception) { toast("Drucken ist nicht möglich") }
    }

    // ---------- QR-Code ----------
    private fun showQr() {
        val u = current?.web?.url ?: ""
        if (!u.startsWith("http")) {
            darkDialog().setTitle("QR-Code").setMessage("Zum Teilen zuerst eine Webseite öffnen.")
                .setPositiveButton("Code scannen") { _, _ -> scanQr() }.setNegativeButton("Schließen", null).show()
            return
        }
        val matrix = try {
            com.google.zxing.qrcode.QRCodeWriter().encode(u, com.google.zxing.BarcodeFormat.QR_CODE, 640, 640,
                mapOf(com.google.zxing.EncodeHintType.CHARACTER_SET to "UTF-8", com.google.zxing.EncodeHintType.MARGIN to 2))
        } catch (e: Exception) { toast("Die Adresse ist zu lang für einen QR-Code"); return }
        val pixels = IntArray(matrix.width * matrix.height) { i -> if (matrix.get(i % matrix.width, i / matrix.width)) Color.BLACK else Color.WHITE }
        val bmp = Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(20), dp(12), dp(20), 0) }
        box.addView(ImageView(this).apply { setImageBitmap(bmp); adjustViewBounds = true }, LinearLayout.LayoutParams(dp(260), dp(260)))
        box.addView(TextView(this).apply { text = u; setTextColor(SUB); textSize = 12f; maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, dp(8), 0, 0) })
        darkDialog().setTitle("Seite als QR-Code teilen").setView(box)
            .setPositiveButton("Bild senden") { _, _ -> shareQr(bmp, u) }
            .setNeutralButton("Code scannen") { _, _ -> scanQr() }
            .setNegativeButton("Fertig", null).show()
    }

    private fun shareQr(bmp: Bitmap, link: String) {
        try {
            val f = File(File(cacheDir, "images").apply { mkdirs() }, "qr.png")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)
            val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, link)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = android.content.ClipData.newRawUri("QR-Code", uri)
            startActivity(Intent.createChooser(send, "QR-Code senden").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) { toast("Senden nicht möglich") }
    }

    private fun scanQr() {
        com.google.zxing.integration.android.IntentIntegrator(this)
            .setDesiredBarcodeFormats(com.google.zxing.integration.android.IntentIntegrator.QR_CODE)
            .setPrompt("QR-Code in den Rahmen halten").setBeepEnabled(false).setOrientationLocked(false)
            .initiateScan()
    }

    // Ein gescannter Code wird nie von selbst geoeffnet: erst den Inhalt zeigen
    private fun onQr(content: String) {
        val text = content.trim()
        val link = when {
            Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(text) -> text
            Regex("^([\\w-]+\\.)+[a-zA-Z]{2,}(:\\d+)?(/\\S*)?$").matches(text) -> "https://$text"
            else -> null
        }
        darkDialog().setTitle(if (link != null) "Link im QR-Code" else "Text im QR-Code").setMessage(text.take(1000))
            .setPositiveButton(if (link != null) "Verbinden" else "Suchen") { _, _ ->
                openInAddressBar(link ?: ("https://www.google.com/search?q=" + Uri.encode(text)))
            }
            .setNeutralButton("Kopieren") { _, _ ->
                (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("QR-Code", text))
            }
            .setNegativeButton("Abbrechen", null).show()
    }

    /** Adresse oben eintragen und im aktuellen Tab laden, wie selbst getippt. */
    private fun openInAddressBar(url: String) {
        closeOverlay()
        val tab = current ?: run { newTab(url); return }
        address.clearFocus(); hideKeyboard()
        if (phishGuard(url)) return
        tab.url = url
        updateAddress(tab)
        tab.web.loadUrl(url)
    }

    // ---------- Private Tabs sperren ----------
    private var privUnlocked = false
    private var lockCover: View? = null
    private var authBusy = false

    private fun privLockOn() = prefs().getBoolean("privlock", false)
    private fun hidden(t: Tab) = t.private && privLockOn() && !privUnlocked

    /** Deckt private Inhalte ab, solange nicht entsperrt ist, und fragt einmal nach Fingerabdruck oder Geraetesperre. */
    private fun updatePrivLock() {
        val need = current?.private == true && privLockOn() && !privUnlocked
        val root = findViewById<ViewGroup>(android.R.id.content)
        if (!need) { lockCover?.let { root.removeView(it) }; lockCover = null; return }
        if (lockCover == null) {
            hideKeyboard()
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(PRIV_BG); isClickable = true; isFocusable = true; setPadding(dp(32), 0, dp(32), 0) }
            box.addView(TextView(this).apply { text = "\uD83D\uDD76\nPrivate Tabs sind gesperrt"; setTextColor(TEXT); textSize = 18f; gravity = Gravity.CENTER })
            fun button(label: String, color: Int, fn: () -> Unit) = box.addView(TextView(this).apply {
                text = label; setTextColor(TEXT); textSize = 16f; gravity = Gravity.CENTER; background = flat(color, 24); setOnClickListener { fn() }
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(18) })
            button("Entsperren", ACCENT) { askUnlock() }
            button("Zu den normalen Tabs", 0x22FFFFFF) { leaveLocked() }
            root.addView(box, ViewGroup.LayoutParams(-1, -1))
            lockCover = box
            box.tag = "neu"
        }
        // nur einmal von selbst fragen, sonst kommt der Dialog nach "Abbrechen" sofort wieder
        if (lockCover?.tag == "neu" && hasWindowFocus()) { lockCover?.tag = ""; askUnlock() }
    }

    private fun leaveLocked() {
        val normal = tabs.lastOrNull { !it.private }
        if (normal != null) selectTab(normal) else newTab(START)
        closeOverlay()
    }

    private fun askUnlock() = deviceAuth("Private Tabs entsperren") { privUnlocked = true; updatePrivLock() }

    @android.annotation.TargetApi(28)
    private fun deviceAuth(title: String, onOk: () -> Unit) {
        if (Build.VERSION.SDK_INT < 29) { toast("Dafür ist Android 10 oder neuer nötig"); return }
        if (authBusy) return
        authBusy = true
        val b = android.hardware.biometrics.BiometricPrompt.Builder(this).setTitle(title)
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        else @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
        b.build().authenticate(android.os.CancellationSignal(), mainExecutor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: android.hardware.biometrics.BiometricPrompt.AuthenticationResult) { authBusy = false; onOk() }
            override fun onAuthenticationError(code: Int, msg: CharSequence?) { authBusy = false }
        })
    }

    private fun togglePrivLock() {
        if (!privLockOn() && !(getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager).isDeviceSecure) {
            toast("Richte zuerst eine Displaysperre auf dem Handy ein"); return
        }
        // Ein- und Ausschalten jeweils bestaetigen, sonst koennte jeder die Sperre einfach abstellen
        deviceAuth(if (privLockOn()) "Sperre ausschalten" else "Sperre einschalten") {
            val on = !privLockOn()
            prefs().edit().putBoolean("privlock", on).apply()
            privUnlocked = true
            toast(if (on) "Private Tabs werden gesperrt, sobald du die App verlässt" else "Sperre ausgeschaltet")
        }
    }

    // ---------- Tresor automatisch sperren ----------
    private var leftAt = 0L
    private var lastTouch = System.currentTimeMillis()
    private val lockHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val lockCheck = object : Runnable {
        override fun run() { checkLock(false); lockHandler.postDelayed(this, 20000) }
    }

    private fun lockMinutes() = prefs().getInt("vaultlock", 5)

    private fun lockLabel() = when (lockMinutes()) { 0 -> "beim App-Wechsel"; 1 -> "nach 1 Min."; 5 -> "nach 5 Min."; 15 -> "nach 15 Min."; else -> "nie" }

    private fun checkLock(resumed: Boolean) {
        if (!Vault.isUnlocked()) return
        val m = lockMinutes()
        if (m < 0) return
        val now = System.currentTimeMillis()
        val expired = if (resumed) (m == 0 || now - leftAt > m * 60_000L) else (m > 0 && now - lastTouch > m * 60_000L)
        if (expired) { Vault.lock(); toast("Tresor wurde automatisch gesperrt") }
    }

    private fun chooseLock() {
        val keys = intArrayOf(0, 1, 5, 15, -1)
        var sel = keys.indexOf(lockMinutes()).coerceAtLeast(0)
        darkDialog().setTitle("Tresor automatisch sperren")
            .setSingleChoiceItems(arrayOf("Sofort beim App-Wechsel", "Nach 1 Minute ohne Bedienung", "Nach 5 Minuten", "Nach 15 Minuten", "Nie"), sel) { _, i -> sel = i }
            .setPositiveButton("OK") { _, _ -> prefs().edit().putInt("vaultlock", keys[sel]).apply() }
            .setNegativeButton("Abbrechen", null).show()
    }

    // ---------- Bild-in-Bild ----------
    // Seitenverhaeltnis des echten Videos und die drei Knoepfe im kleinen Fenster (zurueck, Pause/Weiter, weiter) wie beim PC-Add-on
    private var pipRatio = android.util.Rational(16, 9)
    private var pipPaused = false
    private val PIP_ACTION = "de.raphtor.browser.PIP_CONTROL"
    private var pipReceiver: android.content.BroadcastReceiver? = null

    private fun pipAction(code: Int, icon: Int, title: String): android.app.RemoteAction {
        val pi = android.app.PendingIntent.getBroadcast(this, code, Intent(PIP_ACTION).setPackage(packageName).putExtra("c", code),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        return android.app.RemoteAction(android.graphics.drawable.Icon.createWithResource(this, icon), title, title, pi)
    }

    private fun pipParams(auto: Boolean): android.app.PictureInPictureParams {
        val b = android.app.PictureInPictureParams.Builder().setAspectRatio(pipRatio)
        b.setActions(listOf(
            pipAction(0, android.R.drawable.ic_media_previous, "Zurück"),
            if (pipPaused) pipAction(1, android.R.drawable.ic_media_play, "Weiter") else pipAction(1, android.R.drawable.ic_media_pause, "Pause"),
            pipAction(2, android.R.drawable.ic_media_next, "Weiter")))
        if (Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(auto)
        return b.build()
    }

    // Skript fuer das Video im Vollbild (sonst das erste der Seite); liefert "Breite|Hoehe|pausiert"
    private fun pipJs(action: String): String =
        "(function(){var f=document.fullscreenElement||document.webkitFullscreenElement;var v=f?(f.tagName=='VIDEO'?f:f.querySelector('video')):null;v=v||document.querySelector('video');if(!v)return '';" +
        action + "return v.videoWidth+'|'+v.videoHeight+'|'+(v.paused?1:0)})()"

    private fun pipSkip(sel: String, dir: Int) =
        "var b=document.querySelector('$sel');if(b&&b.offsetParent!==null){b.click()}else{try{v.currentTime=Math.max(0,v.currentTime+($dir))}catch(e){}}"

    private fun pipState(r: String?) {
        val p = (r ?: "").trim('"').split('|')
        if (p.size < 3) return
        val w = p[0].toIntOrNull() ?: 0; val h = p[1].toIntOrNull() ?: 0
        if (w > 0 && h > 0 && w.toFloat() / h in 0.42f..2.39f) pipRatio = android.util.Rational(w, h)
        pipPaused = p[2] == "1"
        try { setPictureInPictureParams(pipParams(true)) } catch (e: Exception) { /* ohne Bild-in-Bild */ }
    }

    private fun refreshPip() { current?.web?.evaluateJavascript(pipJs("")) { pipState(it) } }

    private fun pipControl(c: Int) {
        val act = when (c) {
            0 -> pipSkip(".ytp-prev-button", -10)
            2 -> pipSkip(".ytp-next-button", 10)
            else -> "if(v.paused){v.play()}else{v.pause()}"
        }
        current?.web?.evaluateJavascript(pipJs(act)) { pipState(it) }
    }

    private fun pipReceiverOn(on: Boolean) {
        if (on && pipReceiver == null) {
            val r = object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) { if (i?.action == PIP_ACTION) pipControl(i.getIntExtra("c", 1)) }
            }
            pipReceiver = r
            val f = android.content.IntentFilter(PIP_ACTION)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(r, f)
        } else if (!on) {
            pipReceiver?.let { try { unregisterReceiver(it) } catch (e: Exception) { /* egal */ } }
            pipReceiver = null
        }
    }

    private fun enterPip() {
        // true: auch nach dem Zurueckkommen soll die Home-Geste im Vollbild wieder verkleinern
        try { enterPictureInPictureMode(pipParams(true)) } catch (e: Exception) { toast("Bild-in-Bild ist nicht möglich") }
    }

    // Knoepfe am Videoplayer (Media.kt). Nur direkt nach einer echten Beruehrung, damit eine Seite nichts von selbst ausloest.
    private fun onMediaButton(w: WebView, msg: String, mainFrame: Boolean) {
        if (w !== current?.web || System.currentTimeMillis() - lastTouch > 1500) return
        if (msg == "pip") {
            // Die Seite schaltet das Video selbst ins Vollbild; danach klein weiterschauen
            privHandler.postDelayed({ if (customView != null) enterPip() else toast("Bild-in-Bild geht bei diesem Video nicht") }, 600)
        } else if (msg.startsWith("dl|")) {
            val src = msg.substring(3)
            val load = {
                if (isReal(src) && !isYouTube(src) && !src.substringBefore('?').endsWith(".mpd", true)) saveMedia(src, w.settings.userAgentString)
                else pageMedia()
            }
            if (mainFrame) load()
            else darkDialog().setTitle("Video herunterladen?").setMessage("Aus einem eingebetteten Player" + (Uri.parse(src).host?.let { " von $it" } ?: ""))
                .setPositiveButton("Laden") { _, _ -> load() }.setNegativeButton("Abbrechen", null).show()
        }
    }

    private fun startPip() {
        if (customView != null) { enterPip(); return }
        current?.web?.evaluateJavascript("(function(){var v=document.querySelector('video');if(!v)return 'none';try{v.requestFullscreen();return 'ok'}catch(e){return 'err'}})()") { r ->
            if (r != null && r.contains("none")) toast("Auf dieser Seite gibt es kein Video")
        }
        privHandler.postDelayed({
            if (customView != null) enterPip()
            else toast("Starte das Video im Vollbild (Vollbild-Taste im Player). Danach wechselt es mit der Home-Geste automatisch in Bild-in-Bild.")
        }, 800)
    }

    // ---------- Videos und Audio der Seite laden ----------
    private fun isYouTube(u: String): Boolean {
        val h = Uri.parse(u).host ?: return false
        return h == "youtu.be" || h == "youtube.com" || h.endsWith(".youtube.com") || h.endsWith(".googlevideo.com") || h.endsWith("youtube-nocookie.com")
    }

    private fun isStream(u: String) = u.substringBefore('?').endsWith(".m3u8", true)

    private fun pageMedia() {
        val tab = current ?: return
        val w = tab.web
        if (isYouTube(w.url ?: tab.url)) { toast("YouTube-Videos lassen sich nicht laden: YouTube untersagt das und schützt die Dateien."); return }
        val js = "(function(){var o=[];document.querySelectorAll('video,audio,video source,audio source').forEach(function(m){var s=m.currentSrc||m.src||'';if(s)o.push(s)});return JSON.stringify(o)})()"
        w.evaluateJavascript(js) { r ->
            val page = ArrayList<String>()
            try {
                val a = org.json.JSONArray(org.json.JSONTokener(r ?: "\"[]\"").nextValue() as? String ?: "[]")
                for (i in 0 until a.length()) page.add(a.getString(i))
            } catch (e: Exception) { /* leer */ }
            val seen = synchronized(tab.media) { tab.media.toList() }
            // Bei Streams zaehlt nur die zuerst geladene Liste (die Hauptliste), nicht ihre Stuecke
            val master = seen.firstOrNull { isStream(it) }
            val found = LinkedHashSet<String>(page)
            if (master != null) found.add(master) else found.addAll(seen)
            val usable = found.filter { (isReal(it) || it.startsWith("data:")) && !(isReal(it) && isYouTube(it)) && !it.substringBefore('?').endsWith(".mpd", true) }
            when {
                usable.isEmpty() -> toast(if (found.isEmpty()) "Kein Video gefunden. Starte das Video kurz und versuche es dann erneut." else "Dieses Video wird so übertragen, dass es sich nicht laden lässt.")
                usable.size == 1 -> saveMedia(usable[0], w.settings.userAgentString)
                else -> menu("Welches laden?", usable.take(12).mapIndexed { n, u ->
                    val name = Uri.parse(u).lastPathSegment?.takeLast(34) ?: Uri.parse(u).host ?: "Medium"
                    ("${n + 1}. " + (if (isStream(u)) "Stream: " else "") + name) to { saveMedia(u, w.settings.userAgentString) }
                })
            }
        }
    }

    /** Gestreamtes Video: Qualitaet waehlen, dann als MP4 laden. */
    private fun loadStream(url: String, ua: String?) {
        if (!Downloads.supported) { toast("Gestreamte Videos lassen sich erst ab Android 10 laden"); return }
        val tab = current ?: return
        val priv = tab.private
        val page = tab.web.url ?: tab.url
        val cm = if (priv && privSupported()) androidx.webkit.ProfileStore.getInstance().getOrCreateProfile(PRIV_PROFILE).cookieManager else CookieManager.getInstance()
        val cookie = cm.getCookie(url)
        val base = tab.title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(80).ifBlank { "video" }
        fun begin(video: String, audio: String) {
            if (Build.VERSION.SDK_INT >= 33) withAndroidPerm(listOf(android.Manifest.permission.POST_NOTIFICATIONS)) { }
            Downloads.startStream(this, video, audio, ua, "$base.mp4", profile, priv, if (priv) cookie else null, page)
            toast("Download: $base.mp4")
        }
        toast("Video wird geprüft …")
        Thread {
            try {
                val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 10000; c.readTimeout = 10000
                c.setRequestProperty("User-Agent", ua ?: "")
                c.setRequestProperty("Referer", Downloads.referer(page, url))
                if (!cookie.isNullOrEmpty()) c.setRequestProperty("Cookie", cookie)
                if (c.responseCode != 200) throw Exception("Server antwortet mit " + c.responseCode)
                val text = c.inputStream.bufferedReader().use { it.readText() }
                val variants = Hls.variants(c.url.toString(), text)
                if (variants.isEmpty()) Hls.playlist(c.url.toString(), text) // prueft Schutz und Livestream
                runOnUiThread {
                    when {
                        variants.isEmpty() -> begin(url, "")
                        variants.size == 1 -> begin(variants[0].url, variants[0].audio)
                        else -> menu("Qualität", variants.take(8).map { v -> v.label to { begin(v.url, v.audio) } })
                    }
                }
            } catch (e: Exception) { runOnUiThread { toast("Laden nicht möglich: " + (e.message ?: "")) } }
        }.start()
    }

    // ---------- Suchen auf der Seite ----------
    private fun showFind() {
        closeOverlay()
        findBar.visibility = View.VISIBLE
        Motion.appear(findBar, -dp(12).toFloat(), 180)
        findInput.setText(""); findCount.text = ""
        findInput.requestFocus()
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(findInput, 0)
    }

    private fun hideFind() {
        if (findBar.visibility != View.VISIBLE) return
        current?.web?.clearMatches()
        findBar.visibility = View.GONE
        hideKeyboard()
    }

    // ---------- Uebersetzen (Google Translate, Zielsprache Deutsch) ----------
    private fun translatePage() {
        val u = current?.web?.url
        if (u == null || !isReal(u)) { toast("Diese Seite kann nicht übersetzt werden"); return }
        current?.web?.loadUrl("https://translate.google.com/translate?sl=auto&tl=de&u=" + Uri.encode(u))
    }

    // ---------- Langes Druecken auf Links und Bilder ----------
    private fun copyText(label: String, v: String) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText(label, v))
        Toast.makeText(this, "Kopiert", Toast.LENGTH_SHORT).show()
    }

    private fun shareText(v: String) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, v), "Teilen"))
    }

    private fun linkMenu(url: String, priv: Boolean) = menu(url.take(70), listOf(
        "In neuem Tab öffnen" to { newTab(url, true, priv) },
        "In privatem Tab öffnen" to { newTab(url, true, true) },
        "Link kopieren" to { copyText("Link", url) },
        "Link teilen" to { shareText(url) }
    ))

    private fun imageMenu(url: String, w: WebView, priv: Boolean) = menu("Bild", listOf(
        "Bild in neuem Tab öffnen" to { newTab(url, true, priv) },
        "Bild herunterladen" to { download(url, w.settings.userAgentString, null, null) },
        "Bildadresse kopieren" to { copyText("Bild", url) }
    ))

    // ---------- Verlauf: durchsehen, suchen, einzeln oder zeitraumweise loeschen ----------
    private fun showHistory() {
        val fmtDay = java.text.SimpleDateFormat("EEEE, d. MMMM yyyy", java.util.Locale.GERMAN)
        val fmtTime = java.text.SimpleDateFormat("HH:mm", java.util.Locale.GERMAN)
        fun dayStart(t: Long): Long {
            val c = java.util.Calendar.getInstance(); c.timeInMillis = t
            c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }
        fun dayLabel(t: Long): String {
            val today = dayStart(System.currentTimeMillis()); val d = dayStart(t)
            return when (d) { today -> "Heute"; dayStart(today - 1) -> "Gestern"; else -> fmtDay.format(t) }
        }
        val search = EditText(this).apply {
            setSingleLine(); hint = "Verlauf durchsuchen"; setHintTextColor(SUB); setTextColor(TEXT); textSize = 15f
            background = flat(0x22FFFFFF, 20); setPadding(dp(16), 0, dp(16), 0)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(4), dp(10), dp(24)) }
        fun render() {
            listBox.removeAllViews()
            val q = search.text.toString().trim().lowercase()
            val cur = loadList("history").filter { q.isEmpty() || it.first.lowercase().contains(q) || it.second.lowercase().contains(q) }
            if (cur.isEmpty()) {
                listBox.addView(TextView(this).apply { text = if (q.isEmpty()) "Noch kein Verlauf." else "Nichts gefunden."; setTextColor(SUB); setPadding(dp(8), dp(16), dp(8), dp(8)) })
                return
            }
            var last = ""; var n = 0
            for (e in cur) {
                if (n >= 300) {
                    listBox.addView(TextView(this).apply { text = "Weitere Einträge: Suche eingrenzen"; setTextColor(SUB); textSize = 12f; setPadding(dp(8), dp(12), dp(8), dp(8)) })
                    break
                }
                n++
                val lbl = dayLabel(e.third)
                if (lbl != last) {
                    last = lbl
                    listBox.addView(TextView(this).apply { text = lbl; setTextColor(ACCENT_LIGHT); textSize = 13f; setTypeface(typeface, Typeface.BOLD); setPadding(dp(6), dp(14), dp(6), dp(4)) })
                }
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = flat(BAR, 12); setPadding(dp(14), dp(6), dp(2), dp(6)) }
                val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
                col.addView(TextView(this).apply { text = e.first; setTextColor(TEXT); textSize = 14f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
                col.addView(TextView(this).apply {
                    text = fmtTime.format(e.third) + " \u00B7 " + (Uri.parse(e.second).host ?: e.second); setTextColor(SUB); textSize = 12f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                })
                row.addView(col)
                row.addView(roundBtn("\u2715", 14) {
                    val l = loadList("history"); l.removeAll { it.second == e.second && it.third == e.third }; saveList("history", l); render()
                }.apply { layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)); setTextColor(SUB) })
                row.setOnClickListener { closeOverlay(); current?.web?.loadUrl(e.second) }
                listBox.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
            }
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) { render() }
        })
        fun deleteSince(t: Long, what: String) {
            val l = loadList("history"); l.removeAll { it.third >= t }; saveList("history", l)
            toast("Verlauf gelöscht: $what"); render()
        }
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(search, LinearLayout.LayoutParams(-1, dp(42)).apply { setMargins(dp(12), dp(10), dp(12), dp(4)) })
        wrap.addView(ScrollView(this).apply { addView(listBox) }, LinearLayout.LayoutParams(-1, 0, 1f))
        render()
        showOverlay("Verlauf", wrap, listOf("Löschen" to {
            menu("Verlauf löschen", listOf(
                "Letzte Stunde" to { deleteSince(System.currentTimeMillis() - 3600_000L, "letzte Stunde") },
                "Heute" to { deleteSince(dayStart(System.currentTimeMillis()), "heute") },
                "Alles" to {
                    darkDialog().setTitle("Gesamten Verlauf löschen?").setMessage("Das kann nicht rückgängig gemacht werden.")
                        .setPositiveButton("Löschen") { _, _ -> deleteSince(0L, "alles") }.setNegativeButton("Abbrechen", null).show()
                }
            ))
        }))
    }

    // ---------- Automatischer Abgleich mit dem PC (nur WLAN, Tresor entsperrt, gekoppelt) ----------
    private fun onWifi(): Boolean = try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
    } catch (e: Exception) { false }

    private fun autoSync() {
        if (autoSyncing || !Vault.isUnlocked() || !prefs().getBoolean("autosync", true)) return
        val now = System.currentTimeMillis()
        if (now - lastAutoTry < 120_000L) return
        val cfg = try { Vault.syncInfo() } catch (e: Exception) { null } ?: return
        if (now - cfg.optLong("last") < 300_000L || !onWifi()) return
        lastAutoTry = now
        autoSyncing = true
        Thread {
            var msg: String? = null
            try { val before = Vault.count(); Sync.sync(); val after = Vault.count(); if (after != before) msg = "Passwörter mit dem PC abgeglichen" } catch (e: Throwable) { /* still: PC nicht erreichbar */ }
            autoSyncing = false
            if (msg != null) runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
        }.start()
    }

    // ---------- Vorschlaege unter der Adressleiste: Lesezeichen, Verlauf, Google-Suchvorschlaege ----------
    private class Sug(val icon: String, val label: String, val sub: String, val target: String)

    private fun suggestEnabled() = prefs().getBoolean("searchsuggest", true)

    private fun refreshSuggest() {
        val text = address.text.toString().trim(); val q = text.lowercase()
        val gen = ++sugGen
        sugHandler.removeCallbacksAndMessages(null)
        val rows = ArrayList<Sug>()
        if (q.isEmpty()) {
            loadList("history").take(6).forEach { rows.add(Sug("\uD83D\uDD52", it.first, it.second, it.second)) }
        } else {
            fun hit(a: String) = a.lowercase().contains(q)
            loadList("bookmarks").filter { hit(it.first) || hit(it.second) }.take(3).forEach { rows.add(Sug("\u2605", it.first, it.second, it.second)) }
            loadList("history").filter { h -> (hit(h.first) || hit(h.second)) && rows.none { it.target == h.second } }.take(4).forEach { rows.add(Sug("\uD83D\uDD52", it.first, it.second, it.second)) }
        }
        showSuggest(rows)
        if (suggestEnabled() && q.length >= 2 && !Regex("^[A-Za-z]+://").containsMatchIn(q)) {
            sugHandler.postDelayed({
                Thread {
                    val found = ArrayList<String>()
                    try {
                        val c = java.net.URL("https://suggestqueries.google.com/complete/search?client=firefox&hl=de&q=" + Uri.encode(text)).openConnection() as java.net.HttpURLConnection
                        c.connectTimeout = 2000; c.readTimeout = 2000
                        val arr = org.json.JSONArray(c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }).getJSONArray(1)
                        for (i in 0 until minOf(5, arr.length())) found.add(arr.getString(i))
                    } catch (e: Exception) { /* offline: nur lokale Vorschlaege */ }
                    runOnUiThread {
                        if (gen == sugGen && address.hasFocus() && found.isNotEmpty()) {
                            val all = ArrayList(rows)
                            found.forEach { all.add(Sug("\uD83D\uDD0D", it, "", it)) }
                            showSuggest(all.take(10))
                        }
                    }
                }.start()
            }, 200)
        }
    }

    private fun showSuggest(rows: List<Sug>) {
        sugBox.removeAllViews()
        if (rows.isEmpty() || !address.hasFocus()) { sugScroll.visibility = View.GONE; return }
        for (r in rows) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(8)) }
            row.addView(TextView(this).apply { text = r.icon; setTextColor(SUB); textSize = 15f; gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(dp(30), -2) })
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
            col.addView(TextView(this).apply { text = r.label; setTextColor(TEXT); textSize = 15f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            if (r.sub.isNotEmpty()) col.addView(TextView(this).apply { text = r.sub; setTextColor(SUB); textSize = 12f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            row.addView(col)
            row.setOnClickListener { address.clearFocus(); hideKeyboard(); go(r.target) }
            Motion.touch(row, 0)
            sugBox.addView(row)
        }
        sugScroll.layoutParams = (sugScroll.layoutParams as FrameLayout.LayoutParams).apply { height = -2 }
        if (sugScroll.visibility != View.VISIBLE) { sugScroll.visibility = View.VISIBLE; Motion.appear(sugScroll, -dp(10).toFloat(), 160) }
    }

    private fun startMode() = prefs().getInt("startmode", 1)

    private val START_MODES = listOf(0 to "Immer mit der Startseite beginnen (offene Tabs werden geschlossen)", 2 to "Letzte Tabs wiederherstellen, aber auf der Startseite beginnen", 1 to "Die letzten Tabs wiederherstellen")

    private fun chooseStartMode() {
        var sel = START_MODES.indexOfFirst { it.first == startMode() }.coerceAtLeast(0)
        darkDialog().setTitle("Beim Start von Raphtor")
            .setSingleChoiceItems(START_MODES.map { it.second }.toTypedArray(), sel) { _, i -> sel = i }
            .setPositiveButton("OK") { _, _ -> prefs().edit().putInt("startmode", START_MODES[sel].first).apply() }
            .setNegativeButton("Abbrechen", null).show()
    }

    // ---------- Einstellungen als eigener Tab (assets/settings.html) ----------
    private fun openSettings() {
        val t = tabs.firstOrNull { !it.private && (it.web.url ?: it.url) == SETTINGS }
        if (t != null) selectTab(t) else newTab(SETTINGS)
    }

    private fun settingsState(): String {
        val o = org.json.JSONObject()
        o.put("version", installedVersion()); o.put("profile", profile)
        o.put("design", DESIGN.id)
        o.put("designs", org.json.JSONArray().also { a -> DESIGNS.forEach { d ->
            a.put(org.json.JSONObject().put("id", d.id).put("name", d.name).put("c1", d.c1).put("c2", d.c2).put("accent", "#%06X".format(d.accent and 0xFFFFFF)))
        } })
        o.put("anim", animOn()); o.put("logoshow", logoShown()); o.put("logolink", logoOn())
        o.put("logourl", globalPrefs().getString("logourl", "") ?: "")
        o.put("adblock", Blocker.enabled); o.put("blocked", Blocker.blockedCount)
        o.put("sponsor", prefs().getBoolean("sponsor", true))
        o.put("cookiebanner", prefs().getBoolean("cookiebanner", true))
        o.put("striptrack", prefs().getBoolean("striptrack", true))
        o.put("searchsuggest", suggestEnabled())
        o.put("privlock", privLockOn())
        o.put("startmode", startMode())
        o.put("tabview", globalPrefs().getString("tabview", "raster"))
        o.put("pwsuggest", pwSuggest())
        o.put("vaultlock", lockMinutes())
        o.put("bio", bioKey() != null)
        o.put("never", neverList().size)
        o.put("bgaudio", prefs().getBoolean("bgaudio", true))
        o.put("autosync", prefs().getBoolean("autosync", true))
        o.put("selfupdate", BuildConfig.SELF_UPDATE)
        o.put("certs", certStore().length())
        return o.toString()
    }

    private fun pushSettings(w: WebView) { w.evaluateJavascript("window.init&&init(" + settingsState() + ")", null) }

    private fun onSettingsMessage(w: WebView, data: String?, isMain: Boolean) {
        if (!isMain || data == null || w.url != SETTINGS) return
        val m = try { org.json.JSONObject(data) } catch (e: Exception) { return }
        val a = m.optString("a")
        if (a.isNotEmpty()) {
            when (a) {
                "perms" -> showSitePerms()
                "certs" -> showCerts { pushSettings(w) }
                "privlock" -> togglePrivLock()
                "importvault" -> importVault()
                "profiles" -> showProfiles()
                "update" -> checkUpdate(true)
                "neverreset" -> { prefs().edit().remove("neversave").apply(); toast("Zurückgesetzt"); pushSettings(w) }
            }
            return
        }
        val k = m.optString("k")
        fun bool() = m.optBoolean("v")
        when (k) {
            "adblock" -> { Blocker.enabled = bool(); prefs().edit().putBoolean("adblock", Blocker.enabled).apply(); tabs.forEach { YtAds.set(it.web, Blocker.enabled) } }
            "sponsor", "cookiebanner", "striptrack", "pwsuggest", "autosync" -> prefs().edit().putBoolean(k, bool()).apply()
            "searchsuggest" -> prefs().edit().putBoolean("searchsuggest", bool()).apply()
            "bgaudio" -> {
                prefs().edit().putBoolean("bgaudio", bool()).apply()
                if (bool() && Build.VERSION.SDK_INT >= 33) withAndroidPerm(listOf(android.Manifest.permission.POST_NOTIFICATIONS)) { }
            }
            "anim" -> { globalPrefs().edit().putBoolean("anim", bool()).apply(); refreshLogo() }
            "logoshow" -> { globalPrefs().edit().putBoolean("logoshow", bool()).apply(); refreshLogo() }
            "logolink" -> { globalPrefs().edit().putBoolean("logolink", bool()).apply(); refreshLogo() }
            "logourl" -> {
                val t = m.optString("v").trim()
                if (t.isEmpty()) { globalPrefs().edit().remove("logourl").apply(); toast("Standardadresse gespeichert") }
                else if (isHttp(t)) { globalPrefs().edit().putString("logourl", t).apply(); toast("Gespeichert") }
                else toast("Die Adresse muss mit http:// oder https:// beginnen")
                refreshLogo()
            }
            "startmode" -> prefs().edit().putInt("startmode", m.optInt("v", 1)).apply()
            "tabview" -> m.optString("v").takeIf { it in listOf("liste", "karten", "raster") }?.let { globalPrefs().edit().putString("tabview", it).apply() }
            "vaultlock" -> prefs().edit().putInt("vaultlock", m.optInt("v", 5)).apply()
            "bio" -> bioToggle()
            "privlock" -> togglePrivLock()
            "design" -> {
                val id = m.optString("v")
                if (DESIGNS.any { it.id == id } && id != DESIGN.id) {
                    globalPrefs().edit().putString("design", id).commit()
                    saveTabs(true)
                    recreate()
                    return
                }
            }
        }
        pushSettings(w)
    }

    // Gruppen und Reihenfolge wie auf der Einstellungsseite am PC
    private fun showSettings() = menu("Einstellungen", listOf<Pair<String, () -> Unit>>(
        "Werbeblocker" to HEADER,
        "Werbeblocker: " + (if (Blocker.enabled) "an" else "aus") + " (" + Blocker.blockedCount + " gesperrt)" to {
            Blocker.enabled = !Blocker.enabled; prefs().edit().putBoolean("adblock", Blocker.enabled).apply(); tabs.forEach { YtAds.set(it.web, Blocker.enabled) }; current?.web?.reload()
        },
        "Gesponserte YouTube-Abschnitte überspringen: " + (if (prefs().getBoolean("sponsor", true)) "an" else "aus") + " (Daten: sponsor.ajay.app)" to {
            prefs().edit().putBoolean("sponsor", !prefs().getBoolean("sponsor", true)).apply()
        },

        "Aussehen" to HEADER,
        "Design: " + DESIGN.name to { chooseDesign() },
        "Kleine Animationen (Startseite): " + (if (animOn()) "an" else "aus") to { globalPrefs().edit().putBoolean("anim", !animOn()).apply(); refreshLogo() },
        "Raptor-Logo auf der Startseite: " + (if (logoShown()) "an" else "aus") to { globalPrefs().edit().putBoolean("logoshow", !logoShown()).apply(); refreshLogo() },
        "Klick auf das Logo öffnet Homepage: " + (if (logoOn()) "an" else "aus") to { globalPrefs().edit().putBoolean("logolink", !logoOn()).apply(); refreshLogo() },
        "Adresse des Logos: " + logoSaved().removePrefix("https://").removePrefix("http://") to { editLogoUrl() },
        "Datenschutz" to HEADER,
        "Cookie-Banner automatisch ablehnen: " + (if (prefs().getBoolean("cookiebanner", true)) "an" else "aus") + " (gilt für neu geöffnete Tabs)" to {
            prefs().edit().putBoolean("cookiebanner", !prefs().getBoolean("cookiebanner", true)).apply()
        },
        "Tracking-Parameter aus Links entfernen: " + (if (prefs().getBoolean("striptrack", true)) "an" else "aus") to {
            prefs().edit().putBoolean("striptrack", !prefs().getBoolean("striptrack", true)).apply()
        },
        "Suchvorschläge: " + (if (suggestEnabled()) "an" else "aus") to {
            prefs().edit().putBoolean("searchsuggest", !suggestEnabled()).apply()
        },
        "Seiten-Berechtigungen" to { showSitePerms() },
        "Private Tabs mit Fingerabdruck sperren: " + (if (privLockOn()) "an" else "aus") to { togglePrivLock() },

        "Tabs" to HEADER,
        "Beim Start: " + START_MODES.first { it.first == startMode() }.second to { chooseStartMode() },
        "Tab-Ansicht: " + tabViewLabel() to { chooseTabView() },

        "Passwörter" to HEADER,
        "Tresor-Vorschläge auf Webseiten: " + (if (pwSuggest()) "an" else "aus") to {
            prefs().edit().putBoolean("pwsuggest", !pwSuggest()).apply()
            toast(if (pwSuggest()) "Tresor-Vorschläge sind an: Auswahl unter Anmeldefeldern und Speichern-Angebot" else "Tresor-Vorschläge sind aus")
            current?.web?.reload()
        },
        "Seiten ohne Speichern-Angebot zurücksetzen (" + neverList().size + ")" to { prefs().edit().remove("neversave").apply(); toast("Zurückgesetzt") },
        "Tresor automatisch sperren: " + lockLabel() to { chooseLock() },
        "Tresor-Fingerabdruck: " + (if (bioKey() != null) "an" else "aus") to { bioToggle() },

        "Wiedergabe" to HEADER,
        "Audio im Hintergrund weiterspielen: " + (if (prefs().getBoolean("bgaudio", true)) "an" else "aus") to {
            val on = !prefs().getBoolean("bgaudio", true)
            prefs().edit().putBoolean("bgaudio", on).apply()
            if (on && Build.VERSION.SDK_INT >= 33) withAndroidPerm(listOf(android.Manifest.permission.POST_NOTIFICATIONS)) { }
        },

        "PC und Profil" to HEADER,
        "Automatischer PC-Abgleich im WLAN: " + (if (prefs().getBoolean("autosync", true)) "an" else "aus") to {
            prefs().edit().putBoolean("autosync", !prefs().getBoolean("autosync", true)).apply()
        },
        "Tresor vom PC importieren" to { importVault() },
        "Profil: $profile" to { showProfiles() },

    ) + (if (BuildConfig.SELF_UPDATE) listOf(
        "Updates" to HEADER,
        "Nach Updates suchen (Version " + installedVersion() + ")" to { checkUpdate(true) }
    ) else emptyList()))

    // Vollbild immer hier verlassen: sonst bleibt "beim Verlassen automatisch klein weiterschauen" an
    // und beim naechsten Wechsel landet der ganze Browser im kleinen Fenster
    private fun closeFullscreen() {
        customView?.let { v ->
            val box = v.parent as? ViewGroup
            box?.removeView(v)
            box?.let { (window.decorView as ViewGroup).removeView(it) }
        }
        customView = null
        val cb = customCallback; customCallback = null
        cb?.onCustomViewHidden()
        statusBar(true)
        fullscreenClosedAt = android.os.SystemClock.uptimeMillis()
        try { setPictureInPictureParams(pipParams(false)) } catch (e: Exception) { /* egal */ }
    }

    // Im Vollbild verschwindet die Statusleiste (sie laege sonst ueber den Knoepfen oben im Player).
    // Die Navigationsleiste bleibt, damit ein Tipp auf Zurueck genuegt; das Video endet darueber.
    private fun fullscreenBars(view: View) {
        statusBar(false)
        val box = android.widget.FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        box.addView(view, android.widget.FrameLayout.LayoutParams(-1, -1))
        (window.decorView as ViewGroup).addView(box, ViewGroup.LayoutParams(-1, -1))
        // Bei jeder Groessenaenderung (Drehen, kleines Fenster) den Platz fuer die Navigationsleiste neu setzen
        box.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> box.post { navSpace(view) } }
    }

    private fun navSpace(view: View) {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        var left = 0; var right = 0; var bottom = 0
        val insets = window.decorView.rootWindowInsets
        if (insets != null && !isInPictureInPictureMode) {
            if (Build.VERSION.SDK_INT >= 30) {
                val n = insets.getInsets(android.view.WindowInsets.Type.navigationBars())
                left = n.left; right = n.right; bottom = n.bottom
            } else @Suppress("DEPRECATION") {
                left = insets.systemWindowInsetLeft; right = insets.systemWindowInsetRight; bottom = insets.systemWindowInsetBottom
            }
        }
        if (lp.leftMargin == left && lp.rightMargin == right && lp.bottomMargin == bottom) return
        lp.setMargins(left, 0, right, bottom)
        view.layoutParams = lp
    }

    private fun statusBar(show: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            val c = window.insetsController ?: return
            if (show) c.show(android.view.WindowInsets.Type.statusBars())
            else {
                c.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                c.hide(android.view.WindowInsets.Type.statusBars())
            }
        } else if (show) window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
        else window.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
    }

    // Zurueck im Vollbild selbst abfangen: sonst beendet das Videofenster das Vollbild und derselbe
    // Tastendruck blaettert danach noch eine Seite zurueck
    private var backForFullscreen = false
    private var fullscreenClosedAt = 0L
    override fun dispatchKeyEvent(e: android.view.KeyEvent): Boolean {
        if (e.keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            if (e.action == android.view.KeyEvent.ACTION_DOWN && customView != null && lockCover == null) backForFullscreen = true
            if (backForFullscreen) {
                if (e.action == android.view.KeyEvent.ACTION_UP) { backForFullscreen = false; closeFullscreen() }
                return true
            }
        }
        return super.dispatchKeyEvent(e)
    }

    // ---------- Zurueck-Taste ----------
    // true = behandelt, false = nichts mehr zu schliessen (App verlassen)
    private fun handleBack(): Boolean {
        if (lockCover != null) { leaveLocked(); return true }
        if (android.os.SystemClock.uptimeMillis() - fullscreenClosedAt < 600) return true   // derselbe Druck hat gerade das Vollbild beendet
        if (overlayView == null && findBar.visibility == View.VISIBLE) { hideFind(); return true }
        if (customView != null) { closeFullscreen(); return true }
        if (overlayView != null) { closeOverlay(); return true }
        if (address.hasFocus()) { address.clearFocus(); hideKeyboard(); return true }
        val t = current
        return when {
            t != null && t.web.canGoBack() -> { navigate(-1); true }
            tabs.size > 1 && t != null -> { closeTab(t); true }
            else -> false
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!handleBack()) @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun registerBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return
        onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) {
            if (!handleBack()) { if (Build.VERSION.SDK_INT >= 31) moveTaskToBack(true) else finish() }
        }
    }
}
