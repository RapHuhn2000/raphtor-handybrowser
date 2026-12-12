package de.raphtor.browser

import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Ueberspringt gesponserte Abschnitte in YouTube-Videos (Daten: SponsorBlock, sponsor.ajay.app).
 * An den Dienst gehen nur die ersten vier Zeichen eines Pruefwerts der Video-Kennung, nicht die Kennung selbst.
 */
object Sponsor {
    private val ORIGINS = setOf("https://www.youtube.com", "https://m.youtube.com", "https://youtube.com")

    private const val JS = """(function(){
if(window.__rsb||!window.RaphtorSB)return;window.__rsb=1;var cur='',segs=[],done={};
function vid(){var m=location.search.match(/[?&]v=([\w-]{11})/)||location.pathname.match(/^\/(?:shorts|embed|live)\/([\w-]{11})/);return m?m[1]:''}
RaphtorSB.onmessage=function(e){try{var d=JSON.parse(e.data);if(d.v===cur)segs=d.s}catch(x){}};
function note(){var n=document.createElement('div');n.textContent='Gesponserten Abschnitt übersprungen';
n.style.cssText='position:fixed;left:50%;bottom:80px;transform:translateX(-50%);background:#1b1830;color:#fff;padding:10px 16px;border-radius:20px;font:14px sans-serif;z-index:2147483647;white-space:nowrap';
(document.fullscreenElement||document.body).appendChild(n);setTimeout(function(){n.remove()},2500)}
setInterval(function(){var v=vid();if(v!==cur){cur=v;segs=[];done={};if(v)RaphtorSB.postMessage(v)}
if(!segs.length)return;var p=document.querySelector('video');if(!p||p.paused||document.querySelector('.ad-showing'))return;
var t=p.currentTime;for(var i=0;i<segs.length;i++){var a=segs[i][0],b=segs[i][1];if(!done[i]&&t>=a&&t<b-0.5){done[i]=1;p.currentTime=b;note();break}}},300);
})();"""

    fun attach(w: WebView, enabled: () -> Boolean) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        try {
            WebViewCompat.addWebMessageListener(w, "RaphtorSB", ORIGINS) { _, message, _, isMain, reply ->
                val id = message.data ?: return@addWebMessageListener
                if (!isMain || !enabled() || !Regex("[A-Za-z0-9_-]{11}").matches(id)) return@addWebMessageListener
                Thread {
                    val segments = load(id)
                    w.post {
                        try { reply.postMessage(JSONObject().put("v", id).put("s", segments).toString()) } catch (e: Exception) { /* Seite schon weg */ }
                    }
                }.start()
            }
            WebViewCompat.addDocumentStartJavaScript(w, JS, ORIGINS)
        } catch (e: Exception) { /* ohne Sponsor-Filter */ }
    }

    private fun load(id: String): JSONArray {
        val out = JSONArray()
        try {
            val hash = MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
            val c = URL("https://sponsor.ajay.app/api/skipSegments/" + hash.take(4) +
                "?categories=%5B%22sponsor%22%2C%22selfpromo%22%2C%22interaction%22%5D&actionTypes=%5B%22skip%22%5D").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "Raphtor")
            if (c.responseCode != 200) return out   // 404 = nichts bekannt
            val all = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
            for (k in 0 until all.length()) {
                val video = all.getJSONObject(k)
                if (video.optString("videoID") != id) continue
                val segs = video.getJSONArray("segments")
                for (s in 0 until segs.length()) out.put(segs.getJSONObject(s).getJSONArray("segment"))
            }
        } catch (e: Exception) { /* ohne Netz: nichts ueberspringen */ }
        return out
    }
}
