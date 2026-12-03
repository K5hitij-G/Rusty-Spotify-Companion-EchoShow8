package dev.rusty.app

import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.palette.graphics.Palette
import coil.dispose
import coil.load
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen, playback-synced lyrics. Opened by tapping the album art. Reads the current track id
 * + metadata from the official Spotify session, fetches LRCLIB lyrics, and highlights the active line using
 * an anchored playback clock fed by the same broadcasts the now-playing screen uses.
 *
 * Tap anywhere to dismiss. The background is a solid, darkened color (so the always-white lyrics
 * stay readable) pulled from the lyrics API, falling back to a per-track artwork accent this screen
 * derives itself — so it refreshes on every track change without depending on the now-playing screen.
 */
class LyricsActivity : AppCompatActivity() {

    private lateinit var root: View
    private lateinit var scroll: ScrollView
    private lateinit var container: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var trackText: TextView
    private lateinit var providerText: TextView
    private lateinit var coverProbe: ImageView
    private lateinit var wash: ImageView
    private lateinit var artistText: TextView
    private lateinit var playButton: android.widget.ImageButton
    private var manualScrollUntil = 0L
    private var needsRecenter = false
    private var touchStartY = 0f
    private val resumeScroll = Runnable {
        manualScrollUntil=0L
        needsRecenter=false
        if(activeIndex in lineViews.indices)scrollToCenter(lineViews[activeIndex])
    }

    private lateinit var bricolageBold: Typeface
    private lateinit var hankenRegular: Typeface

    private val handler = Handler(Looper.getMainLooper())

    private var result: LyricsResult? = null
    private var lineViews: List<TextView> = emptyList()
    private var startTimes: List<Long> = emptyList()
    private var activeIndex = -1

    // Anchored playback clock.
    private var anchorElapsedMs = 0L
    private var anchorRealtime = 0L
    private var playing = false

    private var currentTrackId: String? = null
    private var currentCoverUrl: String? = null
    private var fetchJob: Job? = null
    private var fetchGeneration = 0L

    // Monotonic id incremented before each Coil artwork load; the Palette callback captures the
    // value at request time and bails out if a newer request has superseded it or the activity is
    // no longer at least STARTED.
    private var artworkRequestId = 0
    private var washJob: Job? = null

    // Background: a per-track artwork accent this screen derives itself (so it is never stale),
    // overridden by the lyrics API's own background color when the response carries one.
    private var artworkAccent: Int? = null
    private var hasApiBg = false
    private var bgColor = darkenForReadability(AccentHolder.accent)
    private val highlightColor = Color.WHITE
    private val dimColor = ColorUtils.setAlphaComponent(Color.WHITE, 120)

    // Tap the artwork side to close, without stealing playback buttons or lyric seeking.
    private val tapBounds = android.graphics.Rect()
    private fun hits(v: View, e: MotionEvent): Boolean =
        v.getGlobalVisibleRect(tapBounds) && tapBounds.contains(e.rawX.toInt(),e.rawY.toInt())

    private fun isDismissTap(e: MotionEvent): Boolean {
        val protectedIds = intArrayOf(R.id.lyricsPrev,R.id.lyricsPlay,R.id.lyricsNext,R.id.lyricsClose,R.id.lyricsReadingPane)
        if(protectedIds.any { hits(findViewById(it),e) }) return false
        if(resources.configuration.orientation!=android.content.res.Configuration.ORIENTATION_LANDSCAPE)
            return hits(findViewById(R.id.lyricsPlayer),e)
        if(!root.getGlobalVisibleRect(tapBounds))return false
        return e.rawX<tapBounds.exactCenterX()
    }

    private val tapDetector by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            private var startedOnDismissSide=false
            override fun onDown(e: MotionEvent): Boolean {
                startedOnDismissSide=isDismissTap(e)
                return true
            }
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                if(startedOnDismissSide && isDismissTap(e)){finish();return true}
                if (statusRetry && statusText.visibility == View.VISIBLE && hits(statusText,e)) { startFetch();return true }
                return false
            }
        })
    }

    private val tick = object : Runnable {
        override fun run() {
            updateActiveLine()
            if (playing && result?.kind == LyricsKind.SYNCED) handler.postDelayed(this, 150L)
        }
    }

    private val store: ReceiverStateStore by lazy { RustyApp.from(this) }

    // Playback now comes from the store (Task 12): the same close/re-anchor/reload/play-pause
    // logic the old ACTION_PLAYBACK receiver ran, decided by the pure LyricsPlaybackReaction.
    private val storeListener = ReceiverStateStore.Listener { snapshot -> onSnapshot(snapshot) }

    /**
     * The same "someone is watching" glyph [HomeActivity] shows — see [CameraShareGlyph] for what
     * it tracks and why this separate, opaque, full-screen Activity needs its own copy rather than
     * relying on Home's. Held as a field so [onDestroy] removes this exact instance.
     */
    private val cameraShareGlyphListener: (CameraShareStatus.State) -> Unit =
        CameraShareGlyph.listener { findViewById(R.id.ivCameraShareGlyph) }

    /** This screen's own announcement card — see [AnnouncementCard], and [cameraShareGlyphListener]
     *  above for why a second copy exists at all. */
    private lateinit var announcementCard: AnnouncementCard

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_lyrics)
        // Registered here (not lazily) so the glyph reflects reality the instant a viewer attaches,
        // for as long as this screen can be in front. Removed first thing in onDestroy — see there.
        CameraShareStatus.addListener(cameraShareGlyphListener)
        val prefs = getSharedPreferences("spotify_receiver_prefs", MODE_PRIVATE)
        announcementCard = AnnouncementCard(
            findViewById(R.id.announcementCard), findViewById(R.id.tvAnnouncement),
            enabled = { ControlSettings.isAnnouncementCardEnabled(prefs) },
        ).also { it.attach() }
        root = findViewById(R.id.lyricsRoot)
        scroll = findViewById(R.id.lyricsScroll)
        container = findViewById(R.id.lyricsContainer)
        statusText = findViewById(R.id.tvLyricsStatus)
        trackText = findViewById(R.id.tvLyricsTrack)
        providerText = findViewById(R.id.tvLyricsProvider)
        coverProbe = findViewById(R.id.lyricsCoverProbe)
        wash=findViewById(R.id.lyricsWash)
        artistText=findViewById(R.id.tvLyricsArtist)
        playButton=findViewById(R.id.lyricsPlay)
        findViewById<View>(R.id.lyricsClose).setOnClickListener { finish() }
        findViewById<View>(R.id.lyricsPrev).setOnClickListener { NativeBridge.previousTrack() }
        findViewById<View>(R.id.lyricsNext).setOnClickListener { NativeBridge.nextTrack() }
        playButton.setOnClickListener { if(playing) NativeBridge.pause() else NativeBridge.play() }
        scroll.setOnTouchListener { _,event ->
            when(event.actionMasked){
                MotionEvent.ACTION_DOWN -> touchStartY=event.y
                MotionEvent.ACTION_MOVE -> if(kotlin.math.abs(event.y-touchStartY)>dp(8f)){
                    manualScrollUntil=SystemClock.elapsedRealtime()+3500L
                    needsRecenter=true
                    handler.removeCallbacks(resumeScroll)
                    handler.postDelayed(resumeScroll,3500L)
                }
            }
            false
        }
        val landscape=resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE
        if(!landscape){
            val split=findViewById<LinearLayout>(R.id.lyricsSplit)
            split.orientation=LinearLayout.VERTICAL
            val player=findViewById<LinearLayout>(R.id.lyricsPlayer)
            player.layoutParams=LinearLayout.LayoutParams(-1,-2)
            findViewById<View>(R.id.lyricsArtCard).layoutParams=LinearLayout.LayoutParams(dp(120f),dp(120f))
            findViewById<View>(R.id.lyricsReadingPane).layoutParams=LinearLayout.LayoutParams(-1,0,1f)
        }

        bricolageBold = ResourcesCompat.getFont(this, R.font.bricolage_bold) ?: Typeface.DEFAULT_BOLD
        hankenRegular = ResourcesCompat.getFont(this, R.font.hanken_regular) ?: Typeface.DEFAULT

        setupFullscreen()
        applyBackground()

        // Seed from the store snapshot. The position comes from the ground-truth anchor (not the
        // possibly-stale snapshot elapsed) so a re-opened screen stays in sync with the song.
        val state = store.snapshot.state
        currentTrackId = state.trackId
        currentCoverUrl = state.coverArtUrl
        trackText.text=state.trackTitle
        artistText.text=state.trackArtist
        anchorElapsedMs = store.liveElapsedMs()
        anchorRealtime = SystemClock.elapsedRealtime()
        playing = store.snapshot.anchor.playing
        updateTransport()
        loadArtworkAccent(currentCoverUrl)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val handled=tapDetector.onTouchEvent(ev)
        if(handled && ev.actionMasked==MotionEvent.ACTION_UP){
            val cancel=MotionEvent.obtain(ev)
            cancel.action=MotionEvent.ACTION_CANCEL
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    /**
     * Remote support: transport keys control playback from the lyrics view, and OK/Enter mirrors a
     * screen tap — retrying in the error state, otherwise dismissing — so the touch-only retry path
     * is reachable with a D-pad. BACK already closes the screen via the framework default.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (TvRemote.dispatchTransportKey(
                event,
                onPlayPause = { if (playing) NativeBridge.pause() else NativeBridge.play() },
                onNext = { NativeBridge.nextTrack() },
                onPrevious = { NativeBridge.previousTrack() },
            )
        ) return true
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    if (statusRetry && statusText.visibility == View.VISIBLE) startFetch() else finish()
                }
                return true // consume down AND up so the key never falls through
            }
        }
        return super.dispatchKeyEvent(event)
    }

    /** TVs have no soft keyboard prompt to "tap"; phrase the retry hint for the active input. */
    private val retryHint: String
        get() = if (packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK))
            "Press OK to retry" else "Tap to retry"

    override fun finish() {
        super.finish()
        // Slide the lyrics back down as the now-playing screen returns.
        @Suppress("DEPRECATION")
        overridePendingTransition(R.anim.now_playing_return_in, R.anim.lyrics_slide_down_out)
    }

    override fun onStart() {
        super.onStart()
        // addListener delivers the current snapshot immediately; onSnapshot's reaction re-anchors
        // from it (the seed in onCreate already set currentTrackId, so this won't spuriously reload).
        store.addListener(storeListener)
        startFetch()
    }

    override fun onStop() {
        handler.removeCallbacks(tick)
        handler.removeCallbacks(resumeScroll)
        cancelFetch()
        store.removeListener(storeListener)
        super.onStop()
    }

    // ---- Fetch ----

    private var statusRetry = false

    private fun cancelFetch() {
        fetchGeneration++
        fetchJob?.cancel()
        fetchJob = null
    }

    private fun startFetch() {
        val state = store.snapshot.state
        val trackId = currentTrackId
        if (trackId.isNullOrBlank() || trackId != state.trackId) { showStatus("No track playing"); return }
        if (fetchJob?.isActive == true) return
        val generation = ++fetchGeneration
        val track = CompanionTrack(trackId, state.trackTitle, state.trackArtist, state.trackAlbum, state.durationMs)
        showStatus("Loading lyrics from LRCLIB…")
        fetchJob = lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) { CompanionLyricsRepository.fetch(track) }
            if (generation != fetchGeneration || trackId != currentTrackId) return@launch
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@launch
            onLyricsLoaded(res)
        }
    }

    private fun onLyricsLoaded(res: LyricsResult) {
        result = res
        applyBackgroundFor(res)

        when (res.kind) {
            LyricsKind.SYNCED, LyricsKind.UNSYNCED -> {
                hideStatus()
                providerText.text = res.provider?.let { "Lyrics provided by ${it.replaceFirstChar { c -> c.uppercase() }}" } ?: ""
                renderLines(res)
            }
            LyricsKind.NONE -> showStatus("No lyrics available for this track")
            LyricsKind.ERROR -> showStatus("Couldn't load lyrics. $retryHint.", retry = true)
        }
    }

    // ---- Rendering ----

    private fun renderLines(res: LyricsResult) {
        container.removeAllViews()
        startTimes = res.lines.map { it.startMs }
        val pad = dp(13f)
        val views = ArrayList<TextView>(res.lines.size)
        for ((index,line) in res.lines.withIndex()) {
            val tv = TextView(this).apply {
                text = line.words.ifBlank { "♪" }
                textSize = 30f
                setTextColor(Color.WHITE)
                alpha=if(res.kind==LyricsKind.SYNCED) .45f else .9f
                typeface = bricolageBold
                setPadding(dp(6f), pad, dp(18f), pad)
                setLineSpacing(0f, 1.04f)
                if(res.kind==LyricsKind.SYNCED){
                    isFocusable=true
                    setOnClickListener {
                        NativeBridge.seek(line.startMs.coerceIn(0L,Int.MAX_VALUE.toLong()).toInt())
                        anchorElapsedMs=line.startMs
                        anchorRealtime=SystemClock.elapsedRealtime()
                        manualScrollUntil=0L;needsRecenter=false
                        handler.removeCallbacks(resumeScroll)
                        updateActiveLine()
                    }
                }
            }
            container.addView(tv, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            views.add(tv)
        }
        lineViews = views
        // Top/bottom breathing room so first/last lines can sit centered.
        scroll.post {
            val half = scroll.height / 2
            container.setPadding(0, if(res.kind==LyricsKind.SYNCED)half else dp(12f), 0, if(res.kind==LyricsKind.SYNCED)half else dp(12f))
            scroll.scrollTo(0, 0)
            if (result?.kind == LyricsKind.SYNCED) {
                activeIndex = -1
                handler.removeCallbacks(tick)
                handler.post(tick)
            }
        }
    }

    private fun updateActiveLine() {
        if (result?.kind != LyricsKind.SYNCED || lineViews.isEmpty()) return
        val idx = LyricSync.activeIndex(startTimes, positionMs())
        if (idx == activeIndex) return
        activeIndex = idx
        lineViews.forEachIndexed { i,v -> styleLine(v, i==idx, kotlin.math.abs(i-idx)) }
        if (idx in lineViews.indices) {
            if(SystemClock.elapsedRealtime()>=manualScrollUntil)scrollToCenter(lineViews[idx])
            else needsRecenter=true
        }
    }

    private fun styleLine(tv: TextView, active: Boolean, distance:Int) {
        val opacity=if(active)1f else when(distance){1->.53f;2->.36f;else->.25f}
        tv.pivotX=0f
        tv.pivotY=tv.height*.5f
        tv.animate().cancel()
        if(distance>3 && tv.alpha<=.26f && tv.scaleX==1f)return
        tv.animate().alpha(opacity).scaleX(if(active)1.035f else 1f)
            .scaleY(if(active)1.035f else 1f).translationY(if(active)-dp(2f).toFloat() else 0f)
            .setDuration(260L).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        if(active)tv.setShadowLayer(dp(7f).toFloat(),0f,0f,0x66ffffff)
        else tv.setShadowLayer(0f,0f,0f,Color.TRANSPARENT)
    }

    private fun scrollToCenter(view: View) {
        val target = view.top - (scroll.height - view.height) / 2
        scroll.smoothScrollTo(0, target.coerceAtLeast(0))
    }

    private fun positionMs(): Long =
        if (playing) anchorElapsedMs + (SystemClock.elapsedRealtime() - anchorRealtime) else anchorElapsedMs

    // ---- Live updates ----

    /**
     * Reacts to a store snapshot exactly as the old ACTION_PLAYBACK receiver did, with the
     * close/re-anchor/reload/play-pause split decided by the pure [LyricsPlaybackReaction].
     */
    private fun onSnapshot(snapshot: ReceiverSnapshot) {
        val decision = LyricsPlaybackReaction.decide(snapshot, currentTrackId)
        if (decision.close) { finish(); return }

        // Re-anchor the clock from the ground-truth live position (extrapolated), not the
        // possibly-stale snapshot elapsed, so the lyrics stay in sync with the song.
        anchorElapsedMs = store.liveElapsedMs()
        anchorRealtime = SystemClock.elapsedRealtime()
        playing = decision.playing
        updateTransport()

        val state = snapshot.state
        // Track changed → reload lyrics and refresh the background for the new track.
        if (decision.reloadTrack) {
            val trackId = state.trackId
            val cover = state.coverArtUrl
            cancelFetch()
            currentTrackId = trackId
            currentCoverUrl = cover
            wash.setImageDrawable(null)
            result = null
            activeIndex = -1
            container.removeAllViews()
            lineViews = emptyList()
            startTimes = emptyList()
            providerText.text = ""
            // Clear the previous track's color immediately so it never lingers; the new
            // artwork accent / API color replaces it as each resolves.
            artworkAccent = null
            hasApiBg = false
            bgColor = darkenForReadability(AccentHolder.accent)
            applyBackground()
            loadArtworkAccent(cover)
            trackText.text=state.trackTitle
            artistText.text=state.trackArtist
            startFetch()
            return
        }
        // The higher-resolution cover can arrive a moment after the initial session bitmap.
        if(state.coverArtUrl!=currentCoverUrl){
            currentCoverUrl=state.coverArtUrl
            loadArtworkAccent(currentCoverUrl)
        }
        // Same track: keep ticking if synced + playing.
        if (playing && result?.kind == LyricsKind.SYNCED) {
            handler.removeCallbacks(tick); handler.post(tick)
        } else {
            handler.removeCallbacks(tick)
            updateActiveLine()
        }
    }

    // ---- Status + chrome ----

    private fun showStatus(message: String, retry: Boolean = false) {
        providerText.text = ""
        statusRetry = retry
        statusText.text = message
        statusText.visibility = View.VISIBLE
        scroll.visibility = View.INVISIBLE
    }

    private fun hideStatus() {
        statusRetry = false
        statusText.visibility = View.GONE
        scroll.visibility = View.VISIBLE
    }

    private fun applyBackground() {
        root.setBackgroundColor(forceOpaque(bgColor))
        scroll.setBackgroundColor(Color.TRANSPARENT)
    }

    private fun updateTransport(){
        playButton.setImageResource(if(playing)R.drawable.ic_pause else R.drawable.ic_play)
    }

    /** Background priority: lyrics API color → this track's artwork accent → last-known accent. All darkened. */
    private fun applyBackgroundFor(res: LyricsResult) {
        val apiBg = res.bgColor
        if (apiBg != null) {
            hasApiBg = true
            bgColor = darkenForReadability(apiBg)
        } else {
            hasApiBg = false
            bgColor = darkenForReadability(artworkAccent ?: AccentHolder.accent)
        }
        applyBackground()
    }

    /** Derives this track's accent straight from its cover so the fallback color is never stale. */
    private fun loadArtworkAccent(url: String?) {
        washJob?.cancel()
        val req = ++artworkRequestId
        if (url.isNullOrBlank()) return
        val requestedFor = currentTrackId
        coverProbe.load(url) {
            allowHardware(false)
            size(coil.size.Size.ORIGINAL)
            listener(onSuccess = { _, result ->
                val bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@listener
                if(req!=artworkRequestId)return@listener
                val blur=ArtworkProcessor.blurLevel(getSharedPreferences("spotify_receiver_prefs",MODE_PRIVATE))
                washJob?.cancel()
                washJob=lifecycleScope.launch {
                    val blurred=withContext(Dispatchers.Default){ArtworkProcessor.blurredWash(bitmap,blur)}
                    if(req==artworkRequestId && !isDestroyed && requestedFor==currentTrackId)
                        wash.setImageBitmap(blurred)
                }
                Palette.from(bitmap).generate { palette ->
                    // Bail if a newer artwork request has superseded this one or the activity is gone.
                    if (req != artworkRequestId) return@generate
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@generate
                    if (requestedFor != currentTrackId) return@generate   // track moved on
                    val raw = palette?.vibrantSwatch?.rgb
                        ?: palette?.darkVibrantSwatch?.rgb
                        ?: palette?.dominantSwatch?.rgb
                        ?: return@generate
                    artworkAccent = raw
                    // Only recolor if we are not already showing the API's own background color.
                    if (!hasApiBg) {
                        bgColor = darkenForReadability(raw)
                        applyBackground()
                    }
                }
            })
        }
    }

    override fun onDestroy() {
        // Unregistered first: this Activity's root view is the listener's only reference back to
        // it, and a leaked listener on a destroyed Activity's view leaks the Activity.
        CameraShareStatus.removeListener(cameraShareGlyphListener)
        announcementCard.detach()
        coverProbe.dispose()
        washJob?.cancel()
        wash.setImageDrawable(null)
        artworkRequestId++   // invalidate any in-flight Palette callback
        super.onDestroy()
    }

    private fun setupFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val content = findViewById<View>(R.id.lyricsContent)
        val cameraShareGlyph = findViewById<View>(R.id.ivCameraShareGlyph)
        val basePadV = dp(12f)
        val basePadH = dp(24f)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            content.setPadding(basePadH + bars.left, basePadV + bars.top, basePadH + bars.right, basePadV + bars.bottom)
            // See CameraShareGlyph for the margin-vs-padding rationale (shared verbatim with
            // HomeActivity's own copy).
            CameraShareGlyph.applyInsetMargin(cameraShareGlyph, bars, resources.displayMetrics.density)
            announcementCard.applyInsetMargin(bars, resources.displayMetrics.density)
            insets
        }
        val fullscreen = getSharedPreferences("spotify_receiver_prefs", MODE_PRIVATE)
            .getBoolean("fullscreen_enabled", false)
        if (KeepScreenOnSettings.isEnabled(getSharedPreferences("spotify_receiver_prefs", MODE_PRIVATE))) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val controller = WindowCompat.getInsetsController(window, root)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (fullscreen) controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun forceOpaque(color: Int): Int = color or 0xFF000000.toInt()
    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    /** Blends a color toward black until it is dark enough for white lyrics to stay legible. */
    private fun darkenForReadability(color: Int): Int {
        var c = color or 0xFF000000.toInt()
        var guard = 0
        while (AccentPicker.luminance(c) > MAX_BG_LUMINANCE && guard < 24) {
            c = ColorUtils.blendARGB(c, Color.BLACK, 0.12f)
            guard++
        }
        return c
    }

    companion object {
        /** Keeps white-on-background contrast comfortably above ~4.5:1 for the large lyric text. */
        private const val MAX_BG_LUMINANCE = 0.15
    }
}
