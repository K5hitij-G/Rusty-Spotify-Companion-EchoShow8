package dev.rusty.app

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Permission marker only: do not read or retain notification contents. */
class SpotifySessionAccess : NotificationListenerService()

/** Observes only the installed official Spotify app; it never handles Spotify credentials or audio. */
class OfficialSpotifySession(private val context: Context, private val store: ReceiverStateStore) {
    private val handler = Handler(Looper.getMainLooper())
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val component = ComponentName(context, SpotifySessionAccess::class.java)
    private var closed = false
    private var artKey: String? = null
    private var artUrl: String? = null
    private var artSequence = 0L
    private val artworkWorker = Executors.newSingleThreadExecutor()
    private var artworkJob: java.util.concurrent.Future<*>? = null
    private var artGeneration = 0L
    private var artAttemptAt = 0L
    private var lastEvent: ReceiverDashboardPlaybackEvent? = null
    private var lastPermission: Boolean? = null
    private val tick = object : Runnable {
        override fun run() {
            if (closed) return
            try { refresh() } catch (e: RuntimeException) {
                android.util.Log.w("OfficialSpotifySession", "Media session unavailable", e)
                current = null
                publishIdle()
            } finally { if (!closed) handler.postDelayed(this, 1500L) }
        }
    }

    fun start() { handler.post(tick) }
    fun close() {
        closed = true; handler.removeCallbacks(tick); current = null
        artworkJob?.cancel(true); artworkWorker.shutdownNow()
    }

    private fun refresh() {
        val permitted = hasAccess(context)
        if (lastPermission != permitted) {
            lastPermission = permitted
            store.transitionService(ReceiverServiceState.RUNNING)
        }
        if (!permitted) { current = null; publishIdle(); return }
        val controllers = manager?.getActiveSessions(component).orEmpty().filter { it.packageName == SPOTIFY }
        val controller = controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controllers.firstOrNull()
        current = controller
        val metadata = controller?.metadata
        val state = controller?.playbackState
        if (metadata == null || state == null) { publishIdle(); return }
        val playback = when (state.state) {
            PlaybackState.STATE_PLAYING -> ReceiverDashboardPlaybackEvent.PlaybackState.PLAYING
            PlaybackState.STATE_PAUSED -> ReceiverDashboardPlaybackEvent.PlaybackState.PAUSED
            PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING -> ReceiverDashboardPlaybackEvent.PlaybackState.LOADING
            else -> { publishIdle(); return }
        }
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        val album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM)
        val duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
        val key = listOf(metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID), title, artist,
            album, duration.toString()).joinToString("|")
        // A stable local identity is sufficient for lyric reloads and clip selection.
        // This is NOT a Spotify ID, and is never submitted to Spotify endpoints.
        val trackId = if (title.isNullOrBlank()) null else CompanionTrack.key(key)
        if (key != artKey || (artUrl == null && SystemClock.elapsedRealtime()-artAttemptAt>15000L)) {
            artKey = key
            artAttemptAt = SystemClock.elapsedRealtime()
            loadArtwork(metadata, key)
            // Probe exposed metadata only; no private Spotify endpoints or credentials.
            android.util.Log.d("CompanionCanvas", "Media metadata keys: " + metadata.keySet().sorted().joinToString())
            android.util.Log.d("CompanionCanvas", "Media extras keys: " + controller?.extras?.keySet()?.sorted()?.joinToString())
        }
        val delta = if (playback == ReceiverDashboardPlaybackEvent.PlaybackState.PLAYING && state.lastPositionUpdateTime > 0)
            ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime).coerceAtLeast(0L) * state.playbackSpeed).toLong() else 0L
        val position = (state.position.coerceAtLeast(0L) + delta).let { if (duration > 0) it.coerceAtMost(duration) else it }
        emit(ReceiverDashboardPlaybackEvent(receiverName = "Official Spotify", playbackState = playback,
            trackTitle = title, trackArtist = artist, coverArtUrl = artUrl, trackId = trackId,
            trackAlbum = album, sessionUser = "Official Spotify",
            elapsedMs = position, durationMs = duration, queueUnavailable = true))
    }

    private fun loadArtwork(metadata: MediaMetadata, key: String) {
        artworkJob?.cancel(true)
        val generation = ++artGeneration
        val bitmap = listOf(MediaMetadata.METADATA_KEY_ART,MediaMetadata.METADATA_KEY_ALBUM_ART,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON).mapNotNull { metadata.getBitmap(it) }
            .maxByOrNull { it.width.toLong()*it.height }
        val fallbackSize = bitmap?.let { minOf(it.width,it.height) } ?: 0
        artUrl = bitmap?.let { saveArtwork(it) }
        val references = listOf("com.spotify.music.extra.ART_HTTPS_URI",MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            .mapNotNull { metadata.getString(it) }.distinct()
        val urls = references.flatMap { artworkCandidates(it) }.distinct()
        android.util.Log.d("CompanionArt","Image reference types: "+references.joinToString { val u=Uri.parse(it); "${u.scheme}://${u.host ?: ""}" })
        android.util.Log.d("CompanionArt","Session artwork ${bitmap?.width ?: 0}x${bitmap?.height ?: 0}; published CDN candidates=${urls.size}")
        if(urls.isEmpty() || fallbackSize>=1024)return
        artworkJob=artworkWorker.submit {
            for(url in urls){
                if(Thread.currentThread().isInterrupted)break
                val full=fetchArtwork(url) ?: continue
                if(minOf(full.width,full.height)>fallbackSize || fallbackSize==0){
                    handler.post {
                        try{
                            if(!closed && artKey==key && generation==artGeneration){
                                val upgraded=saveArtwork(full)
                                if(upgraded!=null){
                                    artUrl=upgraded
                                    android.util.Log.d("CompanionArt","Using CDN artwork ${full.width}x${full.height}")
                                    runCatching { refresh() }
                                }
                            }
                        }finally{full.recycle()}
                    }
                    break
                }else{
                    android.util.Log.d("CompanionArt","CDN artwork ${full.width}x${full.height}; keeping session image")
                    full.recycle()
                }
            }
        }
    }

    private fun artworkCandidates(reference:String):List<String>{
        val uri=Uri.parse(reference)
        val hosts=setOf("i.scdn.co","image-cdn.spotifycdn.com","image-cdn-ak.spotifycdn.com","image-cdn-fa.spotifycdn.com","open.spotify.com")
        val id=when{
            reference.startsWith("spotify:image:")->reference.substringAfterLast(':')
            uri.scheme=="https" && uri.host in hosts && uri.path?.startsWith("/image/")==true -> uri.lastPathSegment
            else -> null
        } ?: return emptyList()
        if(!id.matches(Regex("[a-fA-F0-9]{40}")))return emptyList()
        // Public album art variants: the same image ID has standard 64/300/640px forms.
        val larger=if(id.startsWith("ab67616d0000") && id.substring(12,16) in setOf("1e02","4851"))
            id.replaceRange(12,16,"b273") else id
        val host=uri.host?.takeIf { it in hosts && it!="open.spotify.com" } ?: "i.scdn.co"
        return listOf(larger,id).distinct().map { "https://$host/image/$it" }
    }

    private fun fetchArtwork(url:String):Bitmap? = runCatching {
        val connection=URL(url).openConnection() as HttpURLConnection
        try{
            connection.connectTimeout=5000;connection.readTimeout=5000
            connection.instanceFollowRedirects=false
            check(connection.responseCode==200)
            val output=java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer=ByteArray(16384)
                while(true){
                    val n=input.read(buffer);if(n<0)break
                    check(output.size()+n<=5*1024*1024)
                    output.write(buffer,0,n)
                }
            }
            val data=output.toByteArray()
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeByteArray(data,0,data.size,bounds)
            check(bounds.outWidth>0 && bounds.outHeight>0 && bounds.outWidth<=4096 && bounds.outHeight<=4096)
            val opts=BitmapFactory.Options()
            while(maxOf(bounds.outWidth,bounds.outHeight)/opts.inSampleSize.coerceAtLeast(1)>1280)
                opts.inSampleSize=opts.inSampleSize.coerceAtLeast(1)*2
            BitmapFactory.decodeByteArray(data,0,data.size,opts)
        }finally{connection.disconnect()}
    }.getOrNull()

    private fun saveArtwork(bitmap: Bitmap): String? {
        return runCatching {
            CompanionPalette.update(bitmap)
            val dir = File(context.cacheDir, "companion-art").apply { mkdirs() }
            val file = File(dir, "art-${SystemClock.elapsedRealtime()}-${artSequence++}.png")
            val ratio = minOf(1f, 1024f / maxOf(bitmap.width, bitmap.height))
            val scaled = if (ratio < 1f) Bitmap.createScaledBitmap(bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1), (bitmap.height * ratio).toInt().coerceAtLeast(1), true) else bitmap
            try { file.outputStream().use { check(scaled.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
            finally { if (scaled !== bitmap) scaled.recycle() }
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(8)?.forEach { it.delete() }
            android.net.Uri.fromFile(file).toString()
        }.getOrNull()
    }

    private fun publishIdle() {
        artworkJob?.cancel(true);artGeneration++
        artKey = null; artUrl = null
        emit(ReceiverDashboardPlaybackEvent("Official Spotify", ReceiverDashboardPlaybackEvent.PlaybackState.STOPPED,
            trackTitle = "Waiting for Spotify", trackArtist = "Open the official Spotify app", queueUnavailable = true))
    }
    private fun emit(event: ReceiverDashboardPlaybackEvent) {
        if (event == lastEvent) return
        lastEvent = event
        store.dispatch(ReceiverEvent.Playback(event), ReceiverServiceState.RUNNING)
        if (event.playbackState == ReceiverDashboardPlaybackEvent.PlaybackState.STOPPED) {
            store.dispatch(ReceiverEvent.Status(ReceiverDashboardStatusEvent("Official Spotify",
                ReceiverDashboardStatusEvent.Lifecycle.STOPPED)), ReceiverServiceState.RUNNING)
        }
    }
    companion object {
        private const val SPOTIFY = "com.spotify.music"
        @Volatile private var current: MediaController? = null
        fun hasAccess(context: Context): Boolean =
            androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        fun transport(action: MediaController.TransportControls.() -> Unit) {
            runCatching { current?.transportControls?.action() }
        }
        fun openSessionActivity(): Boolean = runCatching {
            val intent=current?.sessionActivity ?: return false
            intent.send()
            true
        }.getOrDefault(false)
        data class QueueSong(val id: Long, val title: String, val artist: String)
        data class QueueSnapshot(val activeId: Long?, val songs: List<QueueSong>)
        fun supportsQueueJump(): Boolean =
            ((current?.playbackState?.actions ?: 0L) and PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM) != 0L
        fun jumpToQueueItem(id: Long): Boolean = runCatching {
            val c = current ?: return false
            if (!supportsQueueJump() || c.queue?.none { it.queueId == id } != false) return false
            c.transportControls.skipToQueueItem(id)
            true
        }.getOrDefault(false)
        fun queueSnapshot(): QueueSnapshot? = runCatching {
            val controller = current ?: return null
            val items = controller.queue ?: return null
            QueueSnapshot(controller.playbackState?.activeQueueItemId, items.map { item ->
                val description = item.description
                QueueSong(item.queueId, description.title?.toString().orEmpty(),
                    description.subtitle?.toString().orEmpty().ifBlank { description.description?.toString().orEmpty() })
            })
        }.getOrNull()
    }
}
