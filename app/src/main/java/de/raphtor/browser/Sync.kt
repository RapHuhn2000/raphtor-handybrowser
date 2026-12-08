package de.raphtor.browser

import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** WLAN-Abgleich der Passwoerter mit Raphtor am PC (Protokoll v1). Das Handy ist der Client. */
object Sync {
    const val DEFAULT_PORT = 47831
    private const val PAIR_SALT = "raphtor-pair-v1"
    private const val NO_CONNECTION = "Keine Verbindung zum PC. Am PC Raphtor öffnen, den Passwortmanager entsperren und im selben WLAN sein."

    fun normCode(s: String) = s.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

    /** Nur Adressen im Heimnetz: Klartext-HTTP bleibt dadurch auf das lokale Netz beschraenkt. */
    fun isHomeHost(h: String): Boolean {
        val host = h.trim().lowercase()
        val m = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(host)
        if (m != null) {
            val a = m.groupValues.drop(1).map { it.toInt() }
            if (a.any { it > 255 }) return false
            return a[0] == 10 || (a[0] == 172 && a[1] in 16..31) || (a[0] == 192 && a[1] == 168) || (a[0] == 169 && a[1] == 254)
        }
        return Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)*\\.(local|lan|fritz\\.box|home\\.arpa)$").matches(host) || host == "fritz.box"
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.DEFAULT)

    private fun enc(key: ByteArray, aad: String, plain: JSONObject): JSONObject {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val out = c.doFinal(plain.toString().toByteArray(Charsets.UTF_8))
        return JSONObject().put("iv", b64(iv)).put("ct", b64(out.copyOfRange(0, out.size - 16))).put("tag", b64(out.copyOfRange(out.size - 16, out.size)))
    }

    private fun dec(key: ByteArray, aad: String, body: JSONObject): JSONObject {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, unb64(body.getString("iv"))))
        c.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return JSONObject(String(c.doFinal(unb64(body.getString("ct")) + unb64(body.getString("tag"))), Charsets.UTF_8))
    }

    private class Resp(val code: Int, val text: String)

    private fun http(host: String, port: Int, path: String, body: JSONObject?): Resp {
        if (!isHomeHost(host)) throw IllegalArgumentException("Nur Adressen im Heimnetz sind erlaubt (z. B. 192.168.178.20)")
        try {
            val c = URL("http://${host.trim()}:$port$path").openConnection() as HttpURLConnection
            c.connectTimeout = 6000; c.readTimeout = 20000
            if (body != null) {
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            return Resp(code, text)
        } catch (e: java.io.IOException) {
            throw IllegalStateException(NO_CONNECTION)
        }
    }

    private fun failFor(code: Int): Nothing = throw IllegalStateException(when (code) {
        400 -> "Die Uhrzeit von Handy und PC weicht zu stark ab (mehr als 5 Minuten)."
        403 -> "Abgelehnt: falscher oder abgelaufener Code bzw. das Handy wurde am PC entfernt. Bitte neu koppeln."
        413 -> "Zu viele Daten für den PC."
        429 -> "Zu viele Versuche. Bitte kurz warten."
        else -> "Der PC hat mit Fehler $code geantwortet."
    })

    /** Einmalige Kopplung mit Adresse, Port und 12-stelligem Code vom PC. Gibt den PC-Namen zurueck. */
    fun pair(host: String, port: Int, code: String, phoneName: String): String {
        val norm = normCode(code)
        if (norm.length != 12) throw IllegalArgumentException("Der Code hat 12 Zeichen (XXXX-XXXX-XXXX).")
        val k0 = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(norm.toCharArray(), PAIR_SALT.toByteArray(Charsets.UTF_8), 300000, 256)).encoded
        val body = enc(k0, "raphtor-pair-v1", JSONObject().put("ts", System.currentTimeMillis()).put("name", phoneName))
        val r = http(host, port, "/pair", body)
        if (r.code != 200) failFor(r.code)
        val plain = try { dec(k0, "raphtor-pair-v1-resp", JSONObject(r.text)) } catch (e: Exception) { throw IllegalStateException("Antwort des PCs ist ungültig.") }
        val key = unb64(plain.getString("key"))
        if (key.size != 32) throw IllegalStateException("Antwort des PCs ist ungültig.")
        val pcName = plain.optString("pcName", "PC")
        Vault.saveSync(JSONObject().put("host", host.trim()).put("port", port).put("deviceId", plain.getString("deviceId"))
            .put("key", b64(key)).put("pcName", pcName).put("last", 0L))
        return pcName
    }

    /** Gesamten lokalen Stand senden und den zusammengefuehrten Stand uebernehmen. Gibt eine Statusmeldung zurueck. */
    fun sync(): String {
        val cfg = Vault.syncInfo() ?: throw IllegalStateException("Noch nicht mit einem PC gekoppelt.")
        val host = cfg.getString("host"); val port = cfg.getInt("port"); val id = cfg.getString("deviceId")
        val key = unb64(cfg.getString("key"))
        val before = Vault.count()
        val (e, d) = Vault.snapshot()
        val body = enc(key, "raphtor-sync-v1:$id", JSONObject().put("ts", System.currentTimeMillis()).put("entries", e).put("deleted", d))
        body.put("d", id)
        val r = http(host, port, "/sync", body)
        if (r.code != 200) failFor(r.code)
        val plain = try { dec(key, "raphtor-sync-v1-resp:$id", JSONObject(r.text)) } catch (ex: Exception) { throw IllegalStateException("Antwort des PCs ist ungültig.") }
        Vault.applyMerged(plain.getJSONArray("entries"), plain.getJSONArray("deleted"))
        cfg.put("last", System.currentTimeMillis())
        Vault.saveSync(cfg)
        val after = Vault.count()
        return "Abgleich fertig: $after Einträge" + (if (after != before) " (vorher $before)" else "") + "."
    }

    /** Verbindungstest ohne Geheimnisse. */
    fun hello(host: String, port: Int): Boolean = try {
        val r = http(host, port, "/hello", null)
        r.code == 200 && JSONObject(r.text).optString("app") == "raphtor-sync"
    } catch (e: Exception) { false }
}
