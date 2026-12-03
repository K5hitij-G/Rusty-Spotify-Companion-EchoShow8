package dev.rusty.app

import org.json.JSONObject
import org.json.JSONArray
import java.util.Locale
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.roundToLong

/** On-demand lookup only when the lyrics screen is opened. No Spotify token is used. */
object CompanionLyricsRepository {
    private val cache = object : LinkedHashMap<String, LyricsResult>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LyricsResult>) = size > 64
    }
    private var retryAfterMs = 0L
    private var lastRequestMs = 0L
    private val featureSuffix = Regex("""(?i)\s*[\(\[]\s*(?:feat\.?|ft\.?|featuring)\s+[^)\]]+[\)\]]""")
    private val featureTail = Regex("""(?i)\s+(?:feat\.?|ft\.?|featuring)\s+.*$""")
    private fun cleanArtist(s:String)=s.replace(Regex("""(?i)\s*[•·]\s*From Smart Shuffle\s*$"""),"").trim()
    private fun baseTitle(s:String)=featureTail.replace(featureSuffix.replace(s,""),"").trim()
    private fun primary(s:String)=featureTail.replace(cleanArtist(s),"").substringBefore(',').substringBefore('/').trim()
    private fun norm(s:String)=s.trim().lowercase(Locale.ROOT).replace(Regex("\\s+")," ")

    @Synchronized fun fetch(track: CompanionTrack): LyricsResult {
        cache[track.id]?.let { return it }
        if (track.title.isBlank() || track.artist.isBlank()) return LyricsResult(LyricsKind.NONE)
        if (android.os.SystemClock.elapsedRealtime() < retryAfterMs) return LyricsResult(LyricsKind.ERROR)
        val delayMs = 350L - (android.os.SystemClock.elapsedRealtime() - lastRequestMs)
        if (delayMs > 0) {
            try { Thread.sleep(delayMs) } catch (_: InterruptedException) { return LyricsResult(LyricsKind.ERROR) }
        }
        val params = linkedMapOf("track_name" to track.title, "artist_name" to cleanArtist(track.artist))
        track.album?.takeIf { it.isNotBlank() }?.let { params["album_name"] = it }
        if (track.durationMs > 0) params["duration"] = (track.durationMs / 1000.0).roundToLong().toString()
        val query = params.entries.joinToString("&") { (k,v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        var connection: HttpURLConnection? = null
        return try {
            lastRequestMs = android.os.SystemClock.elapsedRealtime()
            connection = (URL("https://lrclib.net/api/get?$query").openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 8000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Rusty-Companion/2.8.2 (fork of https://github.com/SerafiniJose/rusty)")
            }
            val result = when (connection.responseCode) {
                200 -> {
                    val body=connection.inputStream.bufferedReader().use { it.readText() }
                    val strict=parse(body,track.durationMs)
                    if(strict.kind==LyricsKind.NONE && !JSONObject(body).optBoolean("instrumental")) {
                        connection.disconnect(); search(track)
                    } else strict
                }
                404 -> { connection.disconnect(); search(track) }
                429 -> {
                    val seconds = (connection.getHeaderField("Retry-After")?.toLongOrNull() ?: 60L).coerceIn(1L, 3600L)
                    retryAfterMs = android.os.SystemClock.elapsedRealtime() + seconds * 1000
                    LyricsResult(LyricsKind.ERROR)
                }
                else -> LyricsResult(LyricsKind.ERROR)
            }
            if (result.kind == LyricsKind.SYNCED || result.kind == LyricsKind.UNSYNCED) cache[track.id] = result
            result
        } catch (e: Exception) {
            android.util.Log.w("CompanionLyrics", "Lyrics lookup failed", e)
            LyricsResult(LyricsKind.ERROR)
        } finally { connection?.disconnect() }
    }

    private fun search(track:CompanionTrack):LyricsResult {
        if(track.durationMs<=0 || Thread.currentThread().isInterrupted)return LyricsResult(LyricsKind.NONE)
        val delay=350L-(android.os.SystemClock.elapsedRealtime()-lastRequestMs)
        if(delay>0)Thread.sleep(delay)
        val query=URLEncoder.encode(baseTitle(track.title)+" "+primary(track.artist),"UTF-8")
        lastRequestMs=android.os.SystemClock.elapsedRealtime()
        val conn=(URL("https://lrclib.net/api/search?q="+query).openConnection() as HttpURLConnection).apply {
            connectTimeout=8000;readTimeout=8000;instanceFollowRedirects=false
            setRequestProperty("Accept","application/json")
            setRequestProperty("User-Agent","Rusty-Companion/2.8.2 (fork of https://github.com/SerafiniJose/rusty)")
        }
        try {
            when(conn.responseCode) {
                200 -> {
                    val out=java.io.ByteArrayOutputStream()
                    conn.inputStream.use { input ->
                        val buffer=ByteArray(4096)
                        while(true){
                            val n=input.read(buffer)
                            if(n<0)break
                            if(out.size()+n>2*1024*1024)return LyricsResult(LyricsKind.ERROR)
                            out.write(buffer,0,n)
                        }
                    }
                    return selectMatch(out.toString("UTF-8"),track)
                }
                404 -> return LyricsResult(LyricsKind.NONE)
                429 -> {
                    val seconds=(conn.getHeaderField("Retry-After")?.toLongOrNull()?:60L).coerceIn(1L,3600L)
                    retryAfterMs=android.os.SystemClock.elapsedRealtime()+seconds*1000
                }
            }
            return LyricsResult(LyricsKind.ERROR)
        } finally {conn.disconnect()}
    }

    internal fun selectMatch(json:String,track:CompanionTrack):LyricsResult {
        if(track.durationMs<=0)return LyricsResult(LyricsKind.NONE)
        val array=JSONArray(json)
        val matches=(0 until minOf(array.length(),100)).mapNotNull { i ->
            val obj=array.optJSONObject(i)?:return@mapNotNull null
            val title=obj.optString("trackName");val artist=obj.optString("artistName")
            val duration=obj.optDouble("duration",-1.0)
            val delta=abs(duration-track.durationMs/1000.0)
            if(norm(baseTitle(title))!=norm(baseTitle(track.title)) ||
                norm(primary(artist))!=norm(primary(track.artist)) ||
                duration<=0 || !duration.isFinite() || delta>3.0)return@mapNotNull null
            val result=parse(obj.toString(),track.durationMs)
            if(result.kind!=LyricsKind.SYNCED && result.kind!=LyricsKind.UNSYNCED)return@mapNotNull null
            val score=(if(result.kind==LyricsKind.SYNCED)100 else 0)+
                (if(track.album?.isNotBlank()==true && norm(obj.optString("albumName"))==norm(track.album))20 else 0)+
                (if(norm(title)==norm(track.title))5 else 0)+
                (if(norm(artist)==norm(cleanArtist(track.artist)))5 else 0)
            Triple(result,score,delta)
        }
        return matches.sortedWith(compareByDescending<Triple<LyricsResult,Int,Double>>{it.second}.thenBy{it.third})
            .firstOrNull()?.first?:LyricsResult(LyricsKind.NONE)
    }

    fun parse(json: String, durationMs: Long): LyricsResult {
        val obj = JSONObject(json)
        val duration = obj.optDouble("duration", -1.0)
        if (durationMs > 0 && duration > 0 && abs(duration - durationMs / 1000.0) > 3.0)
            return LyricsResult(LyricsKind.NONE)
        if (obj.optBoolean("instrumental")) return LyricsResult(LyricsKind.NONE)
        fun text(key: String) = if (obj.isNull(key)) "" else obj.optString(key, "")
        val synced = CompanionLrc.parse(text("syncedLyrics"))
        if (synced.isNotEmpty()) return LyricsResult(LyricsKind.SYNCED, synced, provider = "LRCLIB")
        val plain = text("plainLyrics").lineSequence().filter { it.isNotBlank() }.map { LyricLine(0, it) }.toList()
        return if (plain.isEmpty()) LyricsResult(LyricsKind.NONE) else LyricsResult(LyricsKind.UNSYNCED, plain, provider = "LRCLIB")
    }
}
