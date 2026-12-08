package de.raphtor.browser

import android.util.Base64
import org.bouncycastle.crypto.generators.SCrypt
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class Entry(val id: String, var site: String, var user: String, var pass: String, var notes: String, var updated: Long)

/** Verschluesselter Tresor, Dateiformat identisch zu vault.js am PC (scrypt -> AES-256-GCM). */
object Vault {
    private const val N = 1 shl 17
    private const val R = 8
    private const val P = 1
    private val AAD = "raphtor-vault-v1".toByteArray()
    private val AAD_LEGACY = listOf(hex("6d65696e2d62726f777365722d7661756c742d7631"))

    private lateinit var dir: File
    private var key: ByteArray? = null
    private var salt: ByteArray? = null
    private var entries: MutableList<Entry>? = null
    private var hint = ""
    // Grabsteine (geloeschte Eintraege) und Kopplungsdaten fuer den PC-Abgleich liegen verschluesselt im Tresor
    private var deleted = ArrayList<Pair<String, Long>>()
    private var syncCfg: JSONObject? = null
    private var failCount = 0
    private var lockedUntil = 0L

    fun init(d: File) { dir = d; protect() }
    private val file get() = File(dir, "vault.bin")
    private val bak get() = File(dir, "vault.bak")
    private val prev get() = File(dir, "vault.prev")

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.DEFAULT)

    fun valid(f: File): Boolean = try {
        val d = JSONObject(f.readText()); d.has("salt") && d.has("iv") && d.has("tag") && d.has("ct")
    } catch (e: Exception) { false }

    // Fehlt der Tresor oder ist er beschaedigt, wird die letzte gute Kopie zurueckgeholt
    private fun protect() {
        try {
            if (!file.exists() || !valid(file)) {
                val src = listOf(bak, prev).firstOrNull { it.exists() && valid(it) }
                if (src != null) {
                    if (file.exists()) file.renameTo(File(dir, "vault-beschaedigt-${System.currentTimeMillis()}.bin"))
                    src.copyTo(file, true)
                }
            }
        } catch (e: Exception) { /* darf den Start nie verhindern */ }
    }

    fun exists() = file.exists()
    fun isUnlocked() = key != null
    fun getHint(): String = try { JSONObject(file.readText()).optString("hint", "") } catch (e: Exception) { "" }

    private fun derive(pw: String, s: ByteArray, n: Int = N, r: Int = R, p: Int = P): ByteArray =
        SCrypt.generate(pw.toByteArray(Charsets.UTF_8), s, n, r, p, 32)

    private fun need() { if (key == null) throw IllegalStateException("Tresor ist gesperrt") }

    private fun write() {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(AAD)
        val arr = JSONArray()
        entries!!.forEach {
            arr.put(JSONObject().put("id", it.id).put("site", it.site).put("user", it.user)
                .put("pass", it.pass).put("notes", it.notes).put("updated", it.updated))
        }
        val cut = System.currentTimeMillis() - 180L * 24 * 3600 * 1000
        deleted.removeAll { it.second < cut }
        val del = JSONArray()
        deleted.forEach { del.put(JSONObject().put("id", it.first).put("t", it.second)) }
        val root = JSONObject().put("entries", arr).put("deleted", del)
        syncCfg?.let { root.put("sync", it) }
        val out = c.doFinal(root.toString().toByteArray(Charsets.UTF_8))
        val ct = out.copyOfRange(0, out.size - 16)
        val tag = out.copyOfRange(out.size - 16, out.size)
        val doc = JSONObject().put("v", 1).put("kdf", "scrypt").put("N", N).put("r", R).put("p", P)
            .put("salt", b64(salt!!)).put("iv", b64(iv)).put("tag", b64(tag)).put("ct", b64(ct))
        if (hint.isNotEmpty()) doc.put("hint", hint)
        val tmp = File(dir, "vault.bin.tmp")
        tmp.writeText(doc.toString())
        if (!valid(tmp)) throw IllegalStateException("Tresor konnte nicht sicher geschrieben werden")
        if (file.exists() && valid(file)) try { file.copyTo(prev, true) } catch (e: Exception) { /* egal */ }
        if (!tmp.renameTo(file)) { tmp.copyTo(file, true); tmp.delete() }
        try { file.copyTo(bak, true) } catch (e: Exception) { /* egal */ }
    }

    fun create(pw: String, hintText: String) {
        if (exists()) throw IllegalStateException("Tresor existiert bereits")
        if (pw.length < 10) throw IllegalArgumentException("Master-Passwort: mindestens 10 Zeichen")
        val h = hintText.replace(Regex("\\s+"), " ").trim().take(200)
        if (h.isNotEmpty() && h.lowercase().contains(pw.lowercase())) throw IllegalArgumentException("Der Hinweis darf das Passwort nicht enthalten")
        hint = h
        salt = ByteArray(32).also { SecureRandom().nextBytes(it) }
        key = derive(pw, salt!!)
        entries = ArrayList()
        write()
    }

    fun unlock(pw: String) {
        val wait = lockedUntil - System.currentTimeMillis()
        if (wait > 0) throw IllegalStateException("Bitte ${(wait + 999) / 1000} s warten")
        val doc = JSONObject(file.readText())
        val s = unb64(doc.getString("salt"))
        val k = derive(pw, s, doc.optInt("N", N), doc.optInt("r", R), doc.optInt("p", P))
        var plain: ByteArray? = null
        var legacy = false
        for (a in listOf(AAD) + AAD_LEGACY) {
            try {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, unb64(doc.getString("iv"))))
                c.updateAAD(a)
                plain = c.doFinal(unb64(doc.getString("ct")) + unb64(doc.getString("tag")))
                legacy = a !== AAD
                break
            } catch (e: Exception) { /* naechste Kennung */ }
        }
        if (plain == null) {
            k.fill(0); failCount++
            lockedUntil = System.currentTimeMillis() + minOf(30000L, 1000L * failCount)
            throw IllegalArgumentException("Falsches Master-Passwort")
        }
        val list = ArrayList<Entry>()
        val root = JSONObject(String(plain, Charsets.UTF_8))
        val arr = root.getJSONArray("entries")
        val dl = ArrayList<Pair<String, Long>>()
        root.optJSONArray("deleted")?.let { d -> for (i in 0 until d.length()) { val o = d.getJSONObject(i); dl.add(o.getString("id") to o.optLong("t")) } }
        deleted = dl
        syncCfg = root.optJSONObject("sync")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(Entry(o.optString("id", UUID.randomUUID().toString()), o.optString("site"), o.optString("user"), o.optString("pass"), o.optString("notes"), o.optLong("updated")))
        }
        key = k; salt = s; entries = list; failCount = 0; hint = doc.optString("hint", "")
        if (legacy) try { write() } catch (e: Exception) { /* spaeter erneut */ }
    }

    fun lock() { key?.fill(0); key = null; entries = null; salt = null; deleted = ArrayList(); syncCfg = null }

    fun list(): List<Entry> { need(); return entries!!.sortedBy { it.site.lowercase() } }

    fun save(id: String?, site: String, user: String, pass: String, notes: String) {
        need()
        val e = entries!!.firstOrNull { it.id == id }
        if (e != null) {
            e.site = normSite(site).take(200); e.user = user.take(200); if (pass.isNotEmpty()) e.pass = pass.take(500)
            e.notes = notes.take(2000); e.updated = System.currentTimeMillis()
        } else entries!!.add(Entry(UUID.randomUUID().toString(), normSite(site).take(200), user.take(200), pass.take(500), notes.take(2000), System.currentTimeMillis()))
        write()
    }

    fun remove(id: String) {
        need()
        entries!!.removeAll { it.id == id }
        deleted.removeAll { it.first == id }
        deleted.add(id to System.currentTimeMillis()) // Grabstein, damit der Eintrag beim Abgleich nicht wiederkommt
        write()
    }

    // ---- PC-Abgleich: lokaler Stand, Uebernahme des zusammengefuehrten Stands, Kopplungsdaten
    fun snapshot(): Pair<JSONArray, JSONArray> {
        need()
        val e = JSONArray(); val d = JSONArray()
        entries!!.forEach { e.put(JSONObject().put("id", it.id).put("site", it.site).put("user", it.user).put("pass", it.pass).put("notes", it.notes).put("updated", it.updated)) }
        deleted.forEach { d.put(JSONObject().put("id", it.first).put("t", it.second)) }
        return e to d
    }

    fun count(): Int { need(); return entries!!.size }

    fun applyMerged(e: JSONArray, d: JSONArray) {
        need()
        val list = ArrayList<Entry>()
        for (i in 0 until e.length()) {
            val o = e.getJSONObject(i)
            val id = o.getString("id")
            if (id.isEmpty() || id.length > 64) continue
            list.add(Entry(id, o.optString("site").take(200), o.optString("user").take(200), o.optString("pass").take(500), o.optString("notes").take(2000), o.optLong("updated")))
        }
        val dl = ArrayList<Pair<String, Long>>()
        for (i in 0 until d.length()) { val o = d.getJSONObject(i); dl.add(o.getString("id") to o.optLong("t")) }
        entries = list; deleted = dl
        write()
    }

    fun syncInfo(): JSONObject? { need(); return syncCfg?.let { JSONObject(it.toString()) } }
    fun saveSync(cfg: JSONObject?) { need(); syncCfg = cfg; write() }

    private fun normSite(s: String) = s.lowercase().replace(Regex("^[a-z]+://"), "").replace(Regex("[/?#].*$"), "").replace(Regex(":\\d+$"), "").replace(Regex("^www\\."), "")
    private fun matches(site: String, host: String): Boolean { val s = normSite(site); val h = normSite(host); return s.isNotEmpty() && (h == s || h.endsWith(".$s")) }
    fun findForHost(host: String): List<Entry> { need(); return entries!!.filter { matches(it.site, host) } }

    /** Tresor-Datei vom PC uebernehmen (nach Pruefung); der bisherige Stand wird gesichert. */
    fun importFile(bytes: ByteArray): Boolean {
        val tmp = File(dir, "vault.import.tmp")
        tmp.writeBytes(bytes)
        if (!valid(tmp)) { tmp.delete(); return false }
        if (file.exists()) file.copyTo(File(dir, "vault-vorher-${System.currentTimeMillis()}.bak"), true)
        lock()
        tmp.copyTo(file, true); tmp.delete()
        try { file.copyTo(bak, true) } catch (e: Exception) { /* egal */ }
        return true
    }
}
