package de.raphtor.browser

import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/** Zwei kleine Knoepfe unten am Videoplayer: Bild-in-Bild und Herunterladen. Erscheinen beim Antippen eines Videos. */
object Media {
    val supported: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    // Ohne innerHTML: Seiten wie YouTube verbieten das (Trusted Types)
    private const val JS = """(function(){
if(window.__rmb||!window.RaphtorMedia)return;window.__rmb=1;
// Manche Player (YouTube) beenden das Vollbild und halten an, sobald das Fenster klein wird. Beides hier abfangen,
// sonst stuende der ganze Browser im Bild-in-Bild-Fenster bzw. ein Standbild. Anhalten ueber Medientasten (Kopfhoerer) bleibt moeglich.
var key=0;function tiny(){return innerHeight<260&&innerWidth<420&&!!(document.fullscreenElement||document.webkitFullscreenElement)}
if(navigator.mediaSession&&window.MediaSession){var reg=MediaSession.prototype.setActionHandler;MediaSession.prototype.setActionHandler=function(a,h){
return reg.call(this,a,h&&function(){key=Date.now();return h.apply(this,arguments)})}}
['exitFullscreen','webkitExitFullscreen','webkitCancelFullScreen'].forEach(function(n){var o=Document.prototype[n];if(!o)return;
Document.prototype[n]=function(){if(tiny())return Promise.resolve();return o.apply(this,arguments)}});
var halt=HTMLMediaElement.prototype.pause;HTMLMediaElement.prototype.pause=function(){if(this.tagName==='VIDEO'&&tiny()&&document.visibilityState==='visible'&&Date.now()-key>1500)return;return halt.apply(this,arguments)};
var NS='http://www.w3.org/2000/svg',bar=null,video=null,until=0,timer=0;
var noLoad=/(^|\.)(youtube\.com|youtube-nocookie\.com|youtu\.be)$/.test(location.hostname);
function icon(d){var s=document.createElementNS(NS,'svg');s.setAttribute('viewBox','0 0 24 24');s.setAttribute('width','20');s.setAttribute('height','20');
var p=document.createElementNS(NS,'path');p.setAttribute('d',d);p.setAttribute('fill','none');p.setAttribute('stroke','#fff');p.setAttribute('stroke-width','2');p.setAttribute('stroke-linecap','round');p.setAttribute('stroke-linejoin','round');s.appendChild(p);return s}
function button(label,d,act){var b=document.createElement('button');b.type='button';b.setAttribute('aria-label',label);
b.style.cssText='all:initial;box-sizing:border-box;width:38px;height:38px;border-radius:19px;background:rgba(20,18,31,.82);display:flex;align-items:center;justify-content:center;pointer-events:auto;box-shadow:0 2px 8px rgba(0,0,0,.4)';
b.appendChild(icon(d));
['touchstart','touchend','pointerdown','pointerup','mousedown','mouseup'].forEach(function(n){b.addEventListener(n,function(e){e.stopPropagation()},{passive:true})});
b.addEventListener('click',function(e){e.preventDefault();e.stopPropagation();if(e.isTrusted)act()});return b}
function build(){bar=document.createElement('div');bar.style.cssText='all:initial;position:fixed;display:flex;gap:8px;z-index:2147483647;pointer-events:none;opacity:0;transition:opacity .18s';
bar.appendChild(button('Bild-in-Bild','M3 5h18v14H3z M12 12h7v5h-7z',function(){var v=video;if(!v)return;try{var r=v.requestFullscreen?v.requestFullscreen():v.webkitRequestFullscreen();if(r&&r.catch)r.catch(function(){})}catch(x){}RaphtorMedia.postMessage('pip')}));
if(!noLoad)bar.appendChild(button('Video herunterladen','M12 4v11 M7 11l5 5 5-5 M5 20h14',function(){if(video)RaphtorMedia.postMessage('dl|'+(video.currentSrc||video.src||''))}))}
function big(v){var r=v.getBoundingClientRect();return r.width>=200&&r.height>=110&&r.bottom>60&&r.top<innerHeight-40}
function hide(){clearInterval(timer);timer=0;if(bar){bar.style.opacity='0';var b=bar;setTimeout(function(){if(!timer&&b.parentNode)b.parentNode.removeChild(b)},220)}}
function place(){if(!video||!video.isConnected||!big(video)||Date.now()>until){hide();return}
var f=document.fullscreenElement,host=f&&f.tagName!=='VIDEO'?f:document.documentElement;if(bar.parentNode!==host)host.appendChild(bar);
var r=video.getBoundingClientRect(),w=noLoad?38:84;
bar.style.left=Math.max(4,Math.min(innerWidth-w-4,r.right-w-10))+'px';bar.style.top=Math.max(4,Math.min(innerHeight-44,r.bottom-38-68))+'px';bar.style.opacity='1'}
function show(v){if(!big(v))return;if(!bar)build();video=v;until=Date.now()+3000;if(!timer)timer=setInterval(place,120);place()}
function at(x,y){var l=document.querySelectorAll('video');for(var i=0;i<l.length;i++){var r=l[i].getBoundingClientRect();if(x>=r.left&&x<=r.right&&y>=r.top&&y<=r.bottom)return l[i]}return null}
// Nur ein echter Tipp auf das Bild zeigt die Knoepfe: nicht auf Bedienelemente und nicht auf Menues, die darueber liegen
var control='button,a,input,select,label,[role=button],[role=menu],[role=menuitem],[role=menuitemradio],[role=slider],[role=switch],[role=dialog],[role=listbox],[role=option]';
function picture(t,v){if(t===v)return true;if(!t||!t.getBoundingClientRect||(t.closest&&t.closest(control)))return false;
var a=t.getBoundingClientRect(),b=v.getBoundingClientRect();if(document.fullscreenElement)return a.width>=b.width*.9&&a.height>=b.height*.9;
return a.width>=b.width*.9&&a.width<=b.width*1.15&&a.height>=b.height*.75&&a.height<=b.height*1.35}
var down=null;addEventListener('pointerdown',function(e){down=e.isTrusted&&e.isPrimary?{x:e.clientX,y:e.clientY,t:Date.now()}:null},true);
addEventListener('pointerup',function(e){var d=down;down=null;if(!d||!e.isTrusted||(bar&&bar.contains(e.target)))return;
if(Math.abs(e.clientX-d.x)>12||Math.abs(e.clientY-d.y)>12||Date.now()-d.t>400)return;
var v=at(e.clientX,e.clientY),t=e.composedPath?e.composedPath()[0]:e.target;
if(v&&picture(t,v)&&!(timer&&video===v))show(v);else hide()},true);
})();"""

    fun attach(w: WebView, onAction: (WebView, String, Boolean) -> Unit) {
        if (!supported) return
        try {
            WebViewCompat.addWebMessageListener(w, "RaphtorMedia", setOf("*")) { view, message, _, isMainFrame, _ -> onAction(view, message.data ?: "", isMainFrame) }
            WebViewCompat.addDocumentStartJavaScript(w, JS, setOf("*"))
        } catch (e: Exception) { /* ohne Knoepfe */ }
    }
}
