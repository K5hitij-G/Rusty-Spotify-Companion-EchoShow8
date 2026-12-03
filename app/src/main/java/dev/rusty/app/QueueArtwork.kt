package dev.rusty.app

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

/** Only exact Spotify track IDs and published artwork references are accepted.
 * No account token, title search, or unofficial Spotify endpoint is needed. */
internal object QueueArtwork {
    private val trackId = Regex("[A-Za-z0-9]{22}")
    private val imageId = Regex("[a-fA-F0-9]{40}")
    private val imageHosts = setOf("i.scdn.co", "image-cdn.spotifycdn.com",
        "image-cdn-ak.spotifycdn.com", "image-cdn-fa.spotifycdn.com")
    // Store references, not bitmaps. Reopening the queue can reuse previous lookups.
    private val cache = ReferenceCache()

    internal class ReferenceCache(private val capacity: Int = 256,
        private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }) {
        private data class Entry(val urls: List<String>, val expires: Long)
        private val entries = LinkedHashMap<String, Entry>(16, .75f, true)
        @Synchronized fun get(track: String): List<String>? {
            val entry = entries[track] ?: return null
            if (clockMs() >= entry.expires) {
                entries.remove(track)
                return null
            }
            return entry.urls
        }
        @Synchronized fun put(track: String, urls: List<String>) {
            entries[track] = Entry(urls.toList(), clockMs() +
                if (urls.isEmpty()) 30_000L else 3_600_000L)
            while (entries.size > capacity) entries.remove(entries.keys.first())
        }
    }

    fun trackReference(value: String?): String? {
        if (value.isNullOrBlank()) return null
        val id = when {
            value.startsWith("spotify:track:") -> value.removePrefix("spotify:track:")
            trackId.matches(value) -> value
            else -> {
                val uri = runCatching { URI(value) }.getOrNull() ?: return null
                if (uri.scheme != "https" || uri.host != "open.spotify.com" ||
                    uri.userInfo != null || uri.port != -1) return null
                uri.path?.removePrefix("/track/") ?: return null
            }
        }
        return id.takeIf(trackId::matches)?.let { "https://open.spotify.com/track/$it" }
    }

    fun candidates(reference: String?): List<String> {
        if (reference.isNullOrBlank()) return emptyList()
        val id = if (reference.startsWith("spotify:image:")) {
            reference.removePrefix("spotify:image:")
        } else {
            val uri = runCatching { URI(reference) }.getOrNull() ?: return emptyList()
            if (uri.scheme != "https" || uri.host !in imageHosts ||
                uri.userInfo != null || uri.port != -1 ||
                uri.query != null || uri.fragment != null) return emptyList()
            uri.path?.removePrefix("/image/") ?: return emptyList()
        }
        if (!imageId.matches(id)) return emptyList()
        val larger = if (id.startsWith("ab67616d0000") &&
            id.substring(12,16) in setOf("1e02", "4851"))
            id.replaceRange(12,16,"b273") else id
        return listOf(larger,id).distinct().map { "https://i.scdn.co/image/$it" }
    }

    /** Documented public Spotify oEmbed endpoint. Used only if no direct artwork succeeds. */
    fun lookup(track: String): List<String> {
        val url = trackReference(track) ?: return emptyList()
        cache.get(url)?.let { return it }
        val result = runCatching {
            val query = URLEncoder.encode(url, "UTF-8")
            val connection = URL("https://open.spotify.com/oembed?url=$query")
                .openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "application/json")
                if (connection.responseCode != 200) return@runCatching emptyList()
                val output = java.io.ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(4096)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (output.size() + n > 65536) return@runCatching emptyList()
                        output.write(buffer, 0, n)
                    }
                }
                candidates(JSONObject(output.toString("UTF-8")).optString("thumbnail_url"))
            } finally { connection.disconnect() }
        }.getOrDefault(emptyList())
        cache.put(url, result)
        return result
    }
}
