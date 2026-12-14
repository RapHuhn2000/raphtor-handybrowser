package de.raphtor.browser

import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * YouTube-Werbung: 1) die Werbe-Angaben aus den Player-Daten entfernen, bevor der Player sie sieht,
 * 2) falls doch eine Werbung laeuft, stumm ans Ende springen und "Ueberspringen" druecken, 3) Anzeigenkaesten ausblenden.
 */
object YtAds {
    private val ORIGINS = setOf("https://www.youtube.com", "https://m.youtube.com", "https://youtube.com", "https://music.youtube.com", "https://www.youtube-nocookie.com")

    private const val JS = """(function(){
if(window.__rya)return;window.__rya=1;
var K=['adPlacements','adSlots','playerAds','adBreakHeartbeatParams'];
function prune(o){try{if(o&&typeof o==='object'){for(var i=0;i<K.length;i++)if(K[i] in o)delete o[K[i]];if(o.playerResponse)prune(o.playerResponse);
if(Array.isArray(o))for(var j=0;j<o.length;j++)if(o[j]&&o[j].playerResponse)prune(o[j].playerResponse)}}catch(e){}return o}
var op=JSON.parse;JSON.parse=function(){return prune(op.apply(this,arguments))};
try{var rj=Response.prototype.json;Response.prototype.json=function(){return rj.apply(this,arguments).then(prune)}}catch(e){}
['ytInitialPlayerResponse','playerResponse'].forEach(function(n){try{var v;Object.defineProperty(window,n,{configurable:true,get:function(){return v},set:function(x){v=prune(x)}})}catch(e){}});
var css='ytm-promoted-sparkles-web-renderer,ytm-promoted-sparkles-text-search-renderer,ytm-companion-ad-renderer,ytm-companion-slot,ytm-promoted-video-renderer,ad-slot-renderer,ytm-ad-slot-renderer,'+
'ytm-rich-item-renderer:has(ad-slot-renderer),#masthead-ad,#player-ads,ytd-ad-slot-renderer,ytd-in-feed-ad-layout-renderer,ytd-banner-promo-renderer,'+
'.ytp-ad-overlay-container,.ytp-ad-image-overlay,ytm-statement-banner-renderer,ytm-mealbar-promo-renderer{display:none!important}';
function style(){var h=document.head||document.documentElement;if(!h||document.getElementById('rya'))return;var s=document.createElement('style');s.id='rya';s.textContent=css;h.appendChild(s)}
var muted=null,rate=1;
setInterval(function(){style();
var v=document.querySelector('video.html5-main-video')||document.querySelector('video');
if(!v)return;
var ad=document.querySelector('.html5-video-player.ad-showing,.html5-video-player.ad-interrupting');
if(ad){if(muted===null){muted=v.muted;rate=v.playbackRate}v.muted=true;
var b=document.querySelector('.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-ad-skip-button-container button,.ytm-skip-ad-button');if(b)try{b.click()}catch(e){}
try{if(isFinite(v.duration)&&v.duration>0&&v.currentTime<v.duration-0.2)v.currentTime=v.duration-0.1}catch(e){}
try{v.playbackRate=16}catch(e){}}
else if(muted!==null){v.muted=muted;try{v.playbackRate=rate}catch(e){}muted=null}},100);
})();"""

    private val active = java.util.WeakHashMap<WebView, androidx.webkit.ScriptHandler>()

    /** Ein- oder ausschalten; wirkt ab dem naechsten Laden der Seite. */
    fun set(w: WebView, on: Boolean) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        try {
            if (!on) active.remove(w)?.remove()
            else if (w !in active) active[w] = WebViewCompat.addDocumentStartJavaScript(w, JS, ORIGINS)
        } catch (e: Exception) { /* ohne Filter */ }
    }
}
