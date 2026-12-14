package de.raphtor.browser

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.net.URL
import java.nio.ByteBuffer

/** Gestreamte Videos (HLS, .m3u8): Liste lesen und die Stuecke zu einer MP4-Datei zusammensetzen. Verschluesselte Streams werden nicht geladen. */
object Hls {
    class Variant(val url: String, val label: String, val audio: String)
    class Part(val url: String, val offset: Long, val length: Long)   // length 0 = ganze Datei
    class Playlist(val parts: List<Part>, val fragmented: Boolean)

    private fun attr(line: String, name: String): String =
        Regex("(?:^|[:,])" + name + "=(\"[^\"]*\"|[^,]*)").find(line)?.groupValues?.get(1)?.trim('"') ?: ""

    private fun abs(base: String, ref: String) = URL(URL(base), ref).toString()

    /** Qualitaetsstufen einer Hauptliste, beste zuerst; leer, wenn es schon die Stueckliste ist. */
    fun variants(base: String, text: String): List<Variant> {
        val lines = text.lines().map { it.trim() }
        val audio = HashMap<String, String>()
        for (l in lines) if (l.startsWith("#EXT-X-MEDIA:") && attr(l, "TYPE") == "AUDIO" && attr(l, "URI").isNotEmpty()) {
            val g = attr(l, "GROUP-ID")
            if (g !in audio || attr(l, "DEFAULT") == "YES") audio[g] = abs(base, attr(l, "URI"))
        }
        val out = ArrayList<Pair<Long, Variant>>()
        for ((i, l) in lines.withIndex()) {
            if (!l.startsWith("#EXT-X-STREAM-INF:")) continue
            val uri = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: continue
            val res = attr(l, "RESOLUTION").substringAfter('x', "")
            val rate = attr(l, "BANDWIDTH").toLongOrNull() ?: 0L
            val label = (if (res.isNotEmpty()) res + "p" else "Stufe") + (if (rate > 0) " · " + String.format("%.1f", rate / 1_000_000.0) + " Mbit/s" else "")
            out.add(rate to Variant(abs(base, uri), label, audio[attr(l, "AUDIO")] ?: ""))
        }
        return out.sortedByDescending { it.first }.map { it.second }.distinctBy { it.label.substringBefore(' ') }
    }

    fun playlist(base: String, text: String): Playlist {
        if (!text.trimStart().startsWith("#EXTM3U")) throw Exception("Keine Stream-Liste")
        val parts = ArrayList<Part>()
        var fragmented = false
        var length = 0L; var offset = -1L; var next = 0L; var expect = false
        for (raw in text.lines()) {
            val l = raw.trim()
            if (l.startsWith("#EXT-X-KEY:") && attr(l, "METHOD") != "NONE") throw Exception("Geschützter (verschlüsselter) Stream")
            else if (l.startsWith("#EXT-X-MAP:")) {
                fragmented = true
                val r = attr(l, "BYTERANGE")
                parts.add(Part(abs(base, attr(l, "URI")), r.substringAfter('@', "0").toLongOrNull() ?: 0L, r.substringBefore('@').toLongOrNull() ?: 0L))
            } else if (l.startsWith("#EXT-X-BYTERANGE:")) {
                val r = l.substringAfter(':')
                length = r.substringBefore('@').toLongOrNull() ?: 0L
                offset = if (r.contains('@')) r.substringAfter('@').toLongOrNull() ?: 0L else next
            } else if (l.startsWith("#EXTINF")) expect = true
            else if (expect && l.isNotEmpty() && !l.startsWith("#")) {
                parts.add(Part(abs(base, l), if (length > 0) offset else 0L, length))
                if (length > 0) next = offset + length
                length = 0L; offset = -1L; expect = false
            }
        }
        if (parts.isEmpty()) throw Exception("Stream-Liste ist leer")
        if (!text.contains("#EXT-X-ENDLIST")) throw Exception("Livestreams lassen sich nicht laden")
        return Playlist(parts, fragmented)
    }

    /** Bild und Ton (aus einer oder zwei Dateien) verlustfrei in eine MP4-Datei umpacken. */
    fun toMp4(sources: List<File>, target: File) {
        val muxer = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val inputs = ArrayList<Pair<MediaExtractor, HashMap<Int, Int>>>()
        var started = false
        try {
            val used = HashSet<String>()
            var size = 4 * 1024 * 1024
            for (file in sources) {
                val ex = MediaExtractor()
                ex.setDataSource(file.path)
                val map = HashMap<Int, Int>()
                for (t in 0 until ex.trackCount) {
                    val format = ex.getTrackFormat(t)
                    val kind = (format.getString(MediaFormat.KEY_MIME) ?: "").substringBefore('/')
                    if ((kind != "video" && kind != "audio") || !used.add(kind)) continue
                    map[t] = muxer.addTrack(format)
                    ex.selectTrack(t)
                    if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) size = maxOf(size, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
                inputs.add(ex to map)
            }
            if ("video" !in used && "audio" !in used) throw Exception("Kein Bild und kein Ton erkannt")
            muxer.start(); started = true
            val buffer = ByteBuffer.allocate(size)
            val info = MediaCodec.BufferInfo()
            for ((ex, map) in inputs) {
                var base = -1L
                while (map.isNotEmpty()) {
                    val n = ex.readSampleData(buffer, 0)
                    if (n < 0) break
                    if (base < 0) base = ex.sampleTime
                    val flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    info.set(0, n, maxOf(0L, ex.sampleTime - base), flags)
                    map[ex.sampleTrackIndex]?.let { muxer.writeSampleData(it, buffer, info) }
                    ex.advance()
                }
            }
            muxer.stop(); started = false
        } finally {
            inputs.forEach { it.first.release() }
            if (started) try { muxer.stop() } catch (e: Exception) { /* schon kaputt */ }
            muxer.release()
        }
    }
}
