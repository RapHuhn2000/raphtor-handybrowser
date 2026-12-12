package de.raphtor.browser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.text.format.Formatter
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList

const val DL_RUNNING = 0
const val DL_PAUSED = 1
const val DL_ERROR = 2
const val DL_CHECK = 3   // geladen, aber verdaechtig: erst nach Rueckfrage speichern
const val DL_DONE = 4

const val ACT_DL_RESUME = "de.raphtor.browser.DL_RESUME"
const val ACT_DL_SHOW = "de.raphtor.browser.DL_SHOW"

class DlItem(val id: Int, var url: String, var name: String, var mime: String, val ua: String, val profile: String, val private: Boolean, val time: Long) {
    @Volatile var state = DL_RUNNING
    @Volatile var total = 0L
    @Volatile var done = 0L
    @Volatile var validator = ""     // ETag oder Aenderungsdatum, damit nur dieselbe Datei fortgesetzt wird
    @Volatile var uri = ""           // Ziel im Download-Ordner, sobald fertig
    @Volatile var note = ""
    @Volatile var gen = 0            // zaehlt bei jedem Start/Stopp hoch; alte Threads hoeren dann auf
    var cookie: String? = null       // nur im Speicher und nur fuer private Downloads
}

/** Eigener Downloader mit Pause und Fortsetzen (ab Android 10; aelter nutzt die Systemfunktion). */
object Downloads {
    val items = CopyOnWriteArrayList<DlItem>()
    /** Wird aufgerufen, wenn eine fertige Datei verdaechtig ist. Setzt die Oberflaeche. */
    @Volatile var onCheck: ((DlItem) -> Unit)? = null
    private lateinit var app: Context
    private var loaded = false
    private var nextId = 1
    private val main = Handler(Looper.getMainLooper())

    val supported: Boolean get() = Build.VERSION.SDK_INT >= 29

    private fun prefs() = app.getSharedPreferences("raphtor_dl", Context.MODE_PRIVATE)
    private fun dir() = File(app.filesDir, "dl").apply { mkdirs() }
    fun part(i: DlItem) = File(dir(), "${i.id}.part")

    @Synchronized
    fun init(c: Context) {
        if (loaded) return
        app = c.applicationContext
        loaded = true
        try {
            val a = JSONArray(prefs().getString("items", "[]"))
            for (k in 0 until a.length()) {
                val o = a.getJSONObject(k)
                val i = DlItem(o.getInt("id"), o.getString("url"), o.getString("name"), o.optString("mime"), o.optString("ua"), o.optString("profile", "Standard"), false, o.optLong("time"))
                i.state = o.optInt("state", DL_PAUSED).let { if (it == DL_RUNNING) DL_PAUSED else it }
                i.total = o.optLong("total"); i.validator = o.optString("validator"); i.uri = o.optString("uri"); i.note = o.optString("note")
                i.done = if (i.state == DL_DONE) i.total else part(i).length()
                items.add(i)
            }
        } catch (e: Exception) { /* leer */ }
        nextId = maxOf(prefs().getInt("nextId", 1), (items.maxOfOrNull { it.id } ?: 0) + 1)
        // Reste privater oder geloeschter Downloads wegraeumen
        val keep = items.map { "${it.id}.part" }.toSet()
        dir().listFiles()?.forEach { if (it.name !in keep) it.delete() }
    }

    @Synchronized
    private fun save() {
        val a = JSONArray()
        for (i in items) {
            if (i.private) continue   // private Downloads hinterlassen keine Liste
            a.put(JSONObject().put("id", i.id).put("url", i.url).put("name", i.name).put("mime", i.mime).put("ua", i.ua).put("profile", i.profile)
                .put("time", i.time).put("state", i.state).put("total", i.total).put("validator", i.validator).put("uri", i.uri).put("note", i.note))
        }
        prefs().edit().putString("items", a.toString()).putInt("nextId", nextId).apply()
    }

    fun start(c: Context, url: String, ua: String?, mime: String?, name: String, profile: String, private: Boolean, cookie: String?) {
        init(c)
        val i = synchronized(this) { DlItem(nextId++, url, name, mime ?: "", ua ?: "", profile, private, System.currentTimeMillis()) }
        if (private) i.cookie = cookie ?: ""
        items.add(i)
        save()
        run(i)
    }

    fun resume(c: Context, id: Int) {
        init(c)
        val i = items.firstOrNull { it.id == id } ?: return
        if (i.state == DL_DONE || i.state == DL_RUNNING || i.state == DL_CHECK) return
        run(i)
    }

    private fun run(i: DlItem) {
        val g: Int
        synchronized(i) { g = ++i.gen; i.state = DL_RUNNING; i.note = "" }
        save()
        clearNote(i)
        service()
        Thread { work(i, g) }.start()
    }

    fun pause(id: Int) {
        val i = items.firstOrNull { it.id == id } ?: return
        if (i.state != DL_RUNNING) return
        synchronized(i) { i.gen++; i.state = DL_PAUSED }
        save()
        postNote(i)
    }

    fun pauseAll() { for (i in items) if (i.state == DL_RUNNING) pause(i.id) }

    /** Eintrag entfernen; bei fertigen Downloads auf Wunsch auch die Datei. */
    fun remove(id: Int, deleteFile: Boolean) {
        val i = items.firstOrNull { it.id == id } ?: return
        synchronized(i) { i.gen++; part(i).delete() }
        if (deleteFile && i.uri.isNotEmpty()) try { app.contentResolver.delete(Uri.parse(i.uri), null, null) } catch (e: Exception) { /* schon weg */ }
        items.remove(i)
        save()
        clearNote(i)
    }

    /** Beim Schliessen des letzten privaten Tabs: fertige private Eintraege aus der Liste nehmen. */
    fun forgetPrivate() {
        for (i in items) if (i.private && i.state != DL_RUNNING) remove(i.id, false)
    }

    // ---------- Laden ----------
    private fun work(i: DlItem, g: Int) {
        var failures = 0
        while (i.gen == g) {
            val before = i.done
            try {
                transfer(i, g)
                return
            } catch (e: Exception) {
                if (i.gen != g) return
                failures = if (i.done > before) 1 else failures + 1
                if (e is Fatal || failures >= 4) {
                    finish(i, g, if (e is Fatal) DL_ERROR else DL_PAUSED, if (e is Fatal) e.message ?: "Fehler" else "Verbindung unterbrochen")
                    return
                }
                try { Thread.sleep(2500) } catch (x: InterruptedException) { return }
            }
        }
    }

    private class Fatal(msg: String) : Exception(msg)

    private fun connect(i: DlItem, from: Long): HttpURLConnection {
        var u = URL(i.url)
        val firstHost = u.host
        for (hop in 0..8) {
            val c = u.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("User-Agent", i.ua)
            c.setRequestProperty("Accept-Encoding", "identity")
            val cookie = if (i.private) i.cookie?.takeIf { u.host == firstHost } else try { CookieManager.getInstance().getCookie(u.toString()) } catch (e: Exception) { null }
            if (!cookie.isNullOrEmpty()) c.setRequestProperty("Cookie", cookie)
            if (from > 0) {
                c.setRequestProperty("Range", "bytes=$from-")
                if (i.validator.isNotEmpty()) c.setRequestProperty("If-Range", i.validator)
            }
            val code = c.responseCode
            if (code in intArrayOf(301, 302, 303, 307, 308)) {
                val loc = c.getHeaderField("Location") ?: throw Fatal("Weiterleitung ohne Ziel")
                c.disconnect()
                u = URL(u, loc)
                if (u.protocol != "http" && u.protocol != "https") throw Fatal("Weiterleitung nicht möglich")
                continue
            }
            return c
        }
        throw Fatal("Zu viele Weiterleitungen")
    }

    private fun transfer(i: DlItem, g: Int) {
        val f = part(i)
        var from = synchronized(i) { if (i.gen != g) return; f.length() }
        var c = connect(i, from)
        if (c.responseCode == 416 && from > 0) {
            if (i.total > 0 && from == i.total) { c.disconnect(); complete(i, g); return }
            c.disconnect()
            synchronized(i) { if (i.gen != g) return; f.delete() }
            from = 0
            c = connect(i, 0)
        }
        try {
            val code = c.responseCode
            var append = false
            if (code == 206 && from > 0) {
                val range = c.getHeaderField("Content-Range") ?: ""
                if (!range.startsWith("bytes $from-")) {
                    synchronized(i) { if (i.gen == g) f.delete() }
                    throw Exception("Bereich passt nicht")
                }
                range.substringAfter('/', "").toLongOrNull()?.let { i.total = it }
                append = true
            } else if (code == 200) {
                if (from > 0) i.note = "Server erlaubt kein Fortsetzen, neu gestartet"
                i.total = c.contentLengthLong.coerceAtLeast(0)
            } else if (code >= 500) {
                throw Exception("Serverfehler $code")
            } else throw Fatal("Server antwortet mit $code")
            val etag = c.getHeaderField("ETag")
            i.validator = if (etag != null && !etag.startsWith("W/")) etag else c.getHeaderField("Last-Modified") ?: ""
            if (i.mime.isBlank() || i.mime == "application/octet-stream") i.mime = (c.contentType ?: "").substringBefore(';').trim()
            val out = synchronized(i) { if (i.gen != g) return; FileOutputStream(f, append) }
            out.use { o ->
                i.done = if (append) from else 0L
                save()
                val buf = ByteArray(64 * 1024)
                c.inputStream.use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        synchronized(i) {
                            if (i.gen != g) return
                            o.write(buf, 0, n)
                            i.done += n
                        }
                    }
                }
            }
            if (i.total > 0 && i.done < i.total) throw Exception("unvollständig")
            if (i.total <= 0) i.total = i.done
            complete(i, g)
        } finally {
            c.disconnect()
        }
    }

    private fun complete(i: DlItem, g: Int) {
        if (i.gen != g) return
        if (suspicious(i) != null) { finish(i, g, DL_CHECK, "Verdächtig – antippen"); return }
        try {
            publish(i)
            finish(i, g, DL_DONE, i.note)
        } catch (e: Exception) {
            finish(i, g, DL_ERROR, "Speichern fehlgeschlagen (Speicher voll?)")
        }
    }

    private fun finish(i: DlItem, g: Int, state: Int, note: String) {
        synchronized(i) { if (i.gen != g) return; i.state = state; i.note = note }
        save()
        postNote(i)
        if (state == DL_CHECK) main.post { onCheck?.invoke(i) }
    }

    /** Download-Waechter: Dateianfang pruefen (echter Typ statt Endung). */
    fun suspicious(i: DlItem): String? {
        val ext = i.name.substringAfterLast('.', "").lowercase()
        val safe = "jpg jpeg png gif webp bmp ico svg pdf txt rtf csv doc docx xls xlsx ppt pptx odt ods mp3 mp4 wav avi mkv mov flac ogg webm m4a zip rar 7z".split(" ")
        if (ext !in safe) return null
        val b = ByteArray(4)
        val n = try { part(i).inputStream().use { it.read(b) } } catch (e: Exception) { return null }
        val hex = b.take(maxOf(n, 0)).joinToString("") { "%02x".format(it) }
        val real = when {
            hex.startsWith("4d5a") || hex.startsWith("7f454c46") -> "Programm"
            hex.startsWith("4c000000") -> "Verknüpfung"
            hex.startsWith("2321") -> "Skript"
            else -> return null
        }
        return "Die Datei heißt .$ext, ist aber in Wahrheit ein $real."
    }

    /** Vom Nutzer behaltene verdaechtige Datei speichern. */
    fun keep(id: Int) {
        val i = items.firstOrNull { it.id == id && it.state == DL_CHECK } ?: return
        Thread {
            try { publish(i); i.state = DL_DONE; i.note = "" } catch (e: Exception) { i.state = DL_ERROR; i.note = "Speichern fehlgeschlagen" }
            save()
            postNote(i)
        }.start()
    }

    private fun publish(i: DlItem) {
        if (Build.VERSION.SDK_INT < 29) throw Exception("alt")
        val ext = i.name.substringAfterLast('.', "").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: (if (ext == "apk") "application/vnd.android.package-archive" else null)
            ?: i.mime.ifBlank { "application/octet-stream" }
        val r = app.contentResolver
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, i.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw Exception("kein Ziel")
        try {
            (r.openOutputStream(u) ?: throw Exception("kein Strom")).use { out -> part(i).inputStream().use { it.copyTo(out, 256 * 1024) } }
            r.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            r.delete(u, null, null)
            throw e
        }
        try {
            r.query(u, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) i.name = it.getString(0) ?: i.name }
        } catch (e: Exception) { /* Name bleibt */ }
        i.mime = mime
        i.uri = u.toString()
        part(i).delete()
    }

    // ---------- Anzeige ----------
    fun size(b: Long): String = Formatter.formatShortFileSize(app, b)
    fun percent(i: DlItem): Int = if (i.total > 0) (i.done * 100 / i.total).toInt().coerceIn(0, 100) else -1
    fun status(i: DlItem): String {
        val amount = if (i.total > 0) "${size(i.done)} von ${size(i.total)} (${percent(i)} %)" else size(i.done)
        val s = when (i.state) {
            DL_RUNNING -> "Lädt … $amount"
            DL_PAUSED -> "Pausiert · $amount"
            DL_ERROR -> "Fehlgeschlagen"
            DL_CHECK -> "Zurückgehalten"
            else -> "Fertig · ${size(i.total)}"
        }
        return (if (i.private) "Privat · " else "") + s + (if (i.note.isNotEmpty()) " · " + i.note else "")
    }

    private fun service() {
        try { app.startForegroundService(Intent(app, DownloadService::class.java)) } catch (e: Exception) { /* im Hintergrund nicht erlaubt: laedt ohne Benachrichtigung weiter */ }
    }

    fun manager(c: Context): NotificationManager {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("raphtor_dl", "Downloads", NotificationManager.IMPORTANCE_LOW))
        return nm
    }

    fun activityIntent(c: Context, action: String, id: Int, code: Int): PendingIntent = PendingIntent.getActivity(
        c, code, Intent(c, MainActivity::class.java).setAction(action).putExtra("dl", id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun clearNote(i: DlItem) { try { manager(app).cancel(1000 + i.id) } catch (e: Exception) { /* egal */ } }

    // Eigene Meldung je Datei, wenn sie nicht mehr laeuft
    private fun postNote(i: DlItem) {
        try {
            val b = Notification.Builder(app, "raphtor_dl")
                .setSmallIcon(if (i.state == DL_DONE) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_sys_warning)
                .setContentTitle(if (i.private) "Privater Download" else i.name)
                .setContentText(when (i.state) { DL_DONE -> "Fertig"; DL_PAUSED -> "Pausiert"; DL_CHECK -> "Verdächtig – bitte prüfen"; else -> "Fehlgeschlagen" })
                .setContentIntent(activityIntent(app, ACT_DL_SHOW, i.id, 1000 + i.id))
                .setAutoCancel(true)
            if (i.state == DL_PAUSED) b.addAction(Notification.Action.Builder(Icon.createWithResource(app, android.R.drawable.ic_media_play), "Fortsetzen", activityIntent(app, ACT_DL_RESUME, i.id, 5000 + i.id)).build())
            manager(app).notify(1000 + i.id, b.build())
        } catch (e: Exception) { /* ohne Berechtigung keine Meldung */ }
    }
}

/** Vordergrunddienst, solange mindestens ein Download laeuft: Fortschritt und Pause in der Benachrichtigung. */
class DownloadService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { if (show()) handler.postDelayed(this, 1000) }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        Downloads.init(this)
        when (i?.action) {
            "pause" -> Downloads.pause(i.getIntExtra("dl", -1))
            "pauseAll" -> Downloads.pauseAll()
            "cancel" -> Downloads.remove(i.getIntExtra("dl", -1), false)
        }
        handler.removeCallbacks(tick)
        tick.run()
        return START_NOT_STICKY
    }

    private fun action(name: String, id: Int, code: Int) =
        PendingIntent.getService(this, code, Intent(this, DownloadService::class.java).setAction(name).putExtra("dl", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun button(label: String, icon: Int, p: PendingIntent) = Notification.Action.Builder(Icon.createWithResource(this, icon), label, p).build()

    /** Benachrichtigung auffrischen; false, wenn nichts mehr laeuft und der Dienst endet. */
    private fun show(): Boolean {
        Downloads.manager(this)
        val running = Downloads.items.filter { it.state == DL_RUNNING }
        val b = Notification.Builder(this, "raphtor_dl")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(Downloads.activityIntent(this, ACT_DL_SHOW, -1, 2))
        if (running.size == 1) {
            val i = running[0]
            val p = Downloads.percent(i)
            b.setContentTitle(if (i.private) "Privater Download" else i.name).setContentText(Downloads.status(i))
                .setProgress(100, maxOf(p, 0), p < 0)
                .addAction(button("Pause", android.R.drawable.ic_media_pause, action("pause", i.id, 10000 + i.id)))
                .addAction(button("Abbrechen", android.R.drawable.ic_menu_close_clear_cancel, action("cancel", i.id, 20000 + i.id)))
        } else {
            val total = running.sumOf { it.total }
            val done = running.sumOf { it.done }
            b.setContentTitle("${running.size} Downloads")
                .setProgress(100, if (total > 0) (done * 100 / total).toInt() else 0, total <= 0)
            if (running.isNotEmpty()) b.addAction(button("Alle anhalten", android.R.drawable.ic_media_pause, action("pauseAll", -1, 3)))
        }
        if (Build.VERSION.SDK_INT >= 29) startForeground(8, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(8, b.build())
        if (running.isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return false
        }
        return true
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        super.onDestroy()
    }
}
