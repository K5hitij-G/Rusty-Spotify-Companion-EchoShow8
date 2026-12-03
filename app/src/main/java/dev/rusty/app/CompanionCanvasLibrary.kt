package dev.rusty.app

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import java.io.File

/** Only user-provided local video files. No private Spotify endpoints or authentication. */
class CompanionCanvasLibrary(private val context: Context) {
    fun resolve(state: ReceiverDashboardState): CanvasState = runCatching {
        val base = context.getExternalFilesDir(null) ?: return@runCatching CanvasState.None
        val dir = File(base, "canvas").apply { mkdirs() }
        val localId = state.trackId?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }
        val imported = localId?.let { File(dir, "$it.mp4") }
        if (imported != null && imported.isFile && imported.length() > 0) {
            return@runCatching CanvasState.Found(Uri.fromFile(imported).toString())
        }
        val config = File(dir, "tracks.json")
        var selected: File? = null
        if (config.isFile && config.length() <= 256_000L) {
            val entries = JSONArray(config.readText())
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                if (!entry.optString("title").trim().equals(state.trackTitle.trim(), true)) continue
                if (!entry.optString("artist").trim().equals(state.trackArtist.trim(), true)) continue
                val album = entry.optString("album").trim()
                if (album.isNotEmpty() && !album.equals(state.trackAlbum?.trim(), true)) continue
                val name = entry.optString("file")
                if (name.isBlank() || name != File(name).name || !name.endsWith(".mp4", true)) continue
                val candidate = File(dir, name).canonicalFile
                if (candidate.parentFile == dir.canonicalFile && candidate.isFile) { selected = candidate; break }
            }
        }
        val clip = selected ?: File(dir, "default.mp4").canonicalFile
        if (clip.parentFile != dir.canonicalFile || !clip.isFile || clip.length() == 0L) CanvasState.None
        else CanvasState.Found(Uri.fromFile(clip).toString())
    }.getOrElse {
        android.util.Log.w("CompanionCanvas", "Local loop not available", it)
        CanvasState.None
    }
}
