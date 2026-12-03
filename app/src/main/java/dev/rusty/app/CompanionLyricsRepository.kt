package dev.rusty.app

import org.json.JSONObject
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

    @Synchronized fun fetch(track: CompanionTrack): LyricsResult {
        cache[track.id]?.let { return it }
        if (track.title.isBlank() || track.artist.isBlank()) return LyricsResult(LyricsKind.NONE)
        if (android.os.SystemClock.elapsedRealtime() < retryAfterMs) return LyricsResult(LyricsKind.ERROR)
        val delayMs = 350L - (android.os.SystemClock.elapsedRealtime() - lastRequestMs)
        if (delayMs > 0) {
            try { Thread.sleep(delayMs) } catch (_: InterruptedException) { return LyricsResult(LyricsKind.ERROR) }
        }
        val params = linkedMapOf("track_name" to track.title, "artist_name" to track.artist)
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
                setRequestProperty("User-Agent", "Rusty-Spotify-Companion/1.16.0 (https://github.com/K5hitij-G/Rusty-Spotify-Companion-EchoShow8)")
            }
            val result = when (connection.responseCode) {
                200 -> parse(connection.inputStream.bufferedReader().use { it.readText() }, track.durationMs)
                404 -> LyricsResult(LyricsKind.NONE)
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
