package de.raphtor.browser

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

/** DNS-Werbeblocker: fragt AdGuard DNS ab; Antwort 0.0.0.0 / NXDOMAIN = gesperrt (wie blocker.js am PC). */
object Blocker {
    @Volatile var enabled = true
    @Volatile var blockedCount = 0
    private const val DNS_IP = "94.140.14.14"
    private class Entry(val blocked: Boolean, val t: Long)
    private val cache = ConcurrentHashMap<String, Entry>()
    private val ip4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    fun isBlocked(hostRaw: String): Boolean {
        if (!enabled) return false
        val host = hostRaw.lowercase().trimEnd('.')
        if (!host.contains('.') || ip4.matches(host) || host.contains(':') ||
            host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".localhost")) return false
        val c = cache[host]
        if (c != null) {
            val age = System.currentTimeMillis() - c.t
            if (age < FRESH) return c.blocked
            // Seiten nicht warten lassen: altes Ergebnis gilt, im Hintergrund wird neu gefragt
            if (age < STALE) { if (refreshing.add(host)) refresher.execute { try { ask(host) } finally { refreshing.remove(host) } }; return c.blocked }
        }
        val b = ask(host)
        if (b) blockedCount++
        return b
    }

    private const val FRESH = 30 * 60 * 1000L
    private const val STALE = 24 * 60 * 60 * 1000L
    private val refreshing = ConcurrentHashMap.newKeySet<String>()
    private val refresher = java.util.concurrent.Executors.newFixedThreadPool(2)

    private fun ask(host: String): Boolean {
        val b = lookup(host)
        cache[host] = Entry(b, System.currentTimeMillis())
        return b
    }

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 255

    private fun lookup(host: String): Boolean {
        try {
            val q = java.io.ByteArrayOutputStream()
            val id = (Math.random() * 65535).toInt()
            q.write(id shr 8); q.write(id and 255)
            q.write(1); q.write(0)          // Standardabfrage, rekursiv
            q.write(0); q.write(1)          // 1 Frage
            for (i in 0 until 6) q.write(0)
            for (label in host.split('.')) {
                val b = label.toByteArray(Charsets.US_ASCII)
                if (b.isEmpty() || b.size > 63) return false
                q.write(b.size); q.write(b)
            }
            q.write(0); q.write(0); q.write(1); q.write(0); q.write(1) // Typ A, Klasse IN
            val data = q.toByteArray()
            DatagramSocket().use { s ->
                val server = InetAddress.getByName(DNS_IP)
                s.send(DatagramPacket(data, data.size, server, 53))
                val buf = ByteArray(1500)
                val p = DatagramPacket(buf, buf.size)
                // ein verlorenes Paket schnell wiederholen, statt die Seite lange aufzuhalten
                try { s.soTimeout = 350; s.receive(p) }
                catch (e: java.net.SocketTimeoutException) { s.send(DatagramPacket(data, data.size, server, 53)); s.soTimeout = 600; s.receive(p) }
                val len = p.length
                if (len < 12 || ((u8(buf, 0) shl 8) or u8(buf, 1)) != id) return false
                val rcode = u8(buf, 3) and 15
                if (rcode == 3) return true                 // NXDOMAIN
                if (rcode != 0) return false
                val an = (u8(buf, 6) shl 8) or u8(buf, 7)
                var pos = 12
                // Frage ueberspringen
                while (pos < len) {
                    val l = u8(buf, pos)
                    if (l == 0) { pos++; break }
                    if ((l and 0xC0) == 0xC0) { pos += 2; break }
                    pos += l + 1
                }
                pos += 4
                var seen = 0; var allZero = true
                for (i in 0 until an) {
                    // Name (Zeiger oder Labels) ueberspringen
                    while (pos < len) {
                        val l = u8(buf, pos)
                        if (l == 0) { pos++; break }
                        if ((l and 0xC0) == 0xC0) { pos += 2; break }
                        pos += l + 1
                    }
                    if (pos + 10 > len) break
                    val type = (u8(buf, pos) shl 8) or u8(buf, pos + 1)
                    val rdlen = (u8(buf, pos + 8) shl 8) or u8(buf, pos + 9)
                    pos += 10
                    if (pos + rdlen > len) break
                    if (type == 1 && rdlen == 4) {
                        seen++
                        if (u8(buf, pos) != 0 || u8(buf, pos + 1) != 0 || u8(buf, pos + 2) != 0 || u8(buf, pos + 3) != 0) allZero = false
                    }
                    pos += rdlen
                }
                return seen > 0 && allZero
            }
        } catch (e: Exception) {
            return false // im Zweifel nicht blockieren
        }
    }
}

/** Phishing-Schutz: taeuschend aehnliche Adressen erkennen (Kotlin-Fassung von phish.js). */
object Phish {
    private val BRANDS: Map<String, List<String>> = linkedMapOf(
        "paypal" to listOf("paypal.com", "paypal.me", "paypalobjects.com"),
        "google" to listOf("google.com", "google.de", "google.at", "google.ch", "google.co.uk", "googleapis.com", "googleusercontent.com", "googlevideo.com", "googletagmanager.com",
            "google-analytics.com", "googlesyndication.com", "googleadservices.com", "gstatic.com", "ggpht.com", "withgoogle.com", "googlesource.com", "googledrive.com", "google.dev"),
        "youtube" to listOf("youtube.com", "youtu.be", "youtube-nocookie.com", "ytimg.com"),
        "amazon" to listOf("amazon.com", "amazon.de", "amazon.co.uk", "amazon.at", "amazon.fr", "amazon.it", "amazon.es", "amazonaws.com", "amazon-adsystem.com", "media-amazon.com",
            "ssl-images-amazon.com", "amazonpay.com", "amazon.jobs", "a2z.com", "amazonwebservices.com"),
        "microsoft" to listOf("microsoft.com", "microsoftonline.com", "microsoft365.com", "microsoftstore.com", "live.com", "office.com", "windows.com", "windows.net", "bing.com", "msn.com",
            "outlook.com", "sharepoint.com", "azure.com", "azurewebsites.net", "onedrive.com", "skype.com", "xbox.com", "visualstudio.com"),
        "apple" to listOf("apple.com", "icloud.com", "apple.news", "mzstatic.com", "cdn-apple.com"),
        "facebook" to listOf("facebook.com", "facebook.net", "fb.com", "fbcdn.net", "messenger.com"),
        "instagram" to listOf("instagram.com", "cdninstagram.com"),
        "whatsapp" to listOf("whatsapp.com", "whatsapp.net"),
        "netflix" to listOf("netflix.com", "nflxvideo.net", "nflximg.net", "nflxext.com"),
        "twitter" to listOf("twitter.com", "x.com", "twimg.com", "t.co"),
        "linkedin" to listOf("linkedin.com", "licdn.com"),
        "dropbox" to listOf("dropbox.com", "dropboxusercontent.com"),
        "github" to listOf("github.com", "github.io", "githubusercontent.com", "githubassets.com"),
        "discord" to listOf("discord.com", "discord.gg", "discordapp.com", "discordapp.net", "discordstatic.com"),
        "steamcommunity" to listOf("steamcommunity.com", "steampowered.com", "steamstatic.com", "steamcontent.com"),
        "steam" to listOf("steampowered.com", "steamcommunity.com", "steamstatic.com", "steamcontent.com"),
        "roblox" to listOf("roblox.com", "rbxcdn.com"),
        "spotify" to listOf("spotify.com", "scdn.co", "spotifycdn.com"),
        "ebay" to listOf("ebay.com", "ebay.de", "ebay.co.uk", "ebaystatic.com", "ebayimg.com", "ebay-kleinanzeigen.de"),
        "twitch" to listOf("twitch.tv", "ttvnw.net", "jtvnw.net"),
        "binance" to listOf("binance.com", "binance.us"),
        "coinbase" to listOf("coinbase.com"),
        "sparkasse" to listOf("sparkasse.de", "s-kreditpartner.de"),
        "volksbank" to listOf("volksbank.de"),
        "postbank" to listOf("postbank.de"),
        "commerzbank" to listOf("commerzbank.de"),
        "telekom" to listOf("telekom.de", "telekom.com", "t-online.de"),
        "dhl" to listOf("dhl.de", "dhl.com"),
        "deutschepost" to listOf("deutschepost.de", "post.de"),
        "chatgpt" to listOf("chatgpt.com", "openai.com"),
        "anthropic" to listOf("anthropic.com", "claude.ai", "claude.com")
    )
    private val OFFICIAL: Set<String> = BRANDS.values.flatten().toSet()
    private val SECOND = setOf("co", "com", "org", "net", "gov", "ac", "edu")

    private fun regDomain(host: String): String {
        val p = host.split('.').filter { it.isNotEmpty() }
        if (p.size <= 2) return p.joinToString(".")
        val n = p.size
        return if (p[n - 1].length == 2 && p[n - 2] in SECOND) p.takeLast(3).joinToString(".") else p.takeLast(2).joinToString(".")
    }

    private fun variants(s: String): Set<String> {
        val base = s.replace("rn", "m").replace("vv", "w").replace('0', 'o').replace('3', 'e').replace('5', 's').replace('$', 's').replace('@', 'a').replace('4', 'a')
        return setOf(s, base, base.replace('1', 'l'), base.replace('1', 'i'), base.replace('!', 'i'))
    }

    private fun dist(a: String, b: String): Int {
        val m = a.length; val n = b.length
        if (Math.abs(m - n) > 2) return 9
        var prev = IntArray(n + 1) { it }
        for (i in 1..m) {
            val cur = IntArray(n + 1); cur[0] = i
            for (j in 1..n) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[n]
    }

    /** Name der nachgeahmten Marke oder null. */
    fun lookalike(hostRaw: String): String? {
        val host = hostRaw.lowercase().trimEnd('.')
        if (host.isEmpty() || Regex("^[\\d.]+$").matches(host) || host.contains(':') || !host.contains('.')) return null
        val reg = regDomain(host)
        if (reg in OFFICIAL) return null
        val label = reg.substringBefore('.')
        val tokens = host.split(Regex("[.\\-_]"))
        for (brand in BRANDS.keys) {
            for (v in variants(label)) {
                if (v == brand && label != brand) return brand
                if (brand.length >= 6 && v != brand && dist(v, brand) == 1 && label.length >= 5) return brand
            }
            if (brand.length >= 3 && tokens.contains(brand) && label != brand) return brand
        }
        return null
    }
}
