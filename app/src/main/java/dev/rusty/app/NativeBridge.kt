package dev.rusty.app

import android.content.Context

/** Companion build: no native playback or Spotify token access. */
object NativeBridge {
    fun initAndroidContext(context: Context, cacheDir: String) = Unit
    fun initLogger() = Unit
    fun startDevice(deviceName: String, deviceId: String, bitrateKbps: Int, startupVolumePercent: Int) = Unit
    fun stopDevice() = Unit
    fun play() { OfficialSpotifySession.transport { play() } }
    fun pause() { OfficialSpotifySession.transport { pause() } }
    fun nextTrack() { OfficialSpotifySession.transport { skipToNext() } }
    fun previousTrack() { OfficialSpotifySession.transport { skipToPrevious() } }
    fun seek(positionMs: Int) { OfficialSpotifySession.transport { seekTo(positionMs.toLong()) } }
    fun setSpotifyAttenuation(factor: Float, fadeMs: Int) = Unit
    const val DUCK_FACTOR = 0.2f
    fun renameDevice(deviceName: String) = Unit
    fun setStartupVolume(percent: Int) = Unit
    fun setCrossfadeSeconds(seconds: Int) = Unit
    fun requestAccessToken() = Unit
}
