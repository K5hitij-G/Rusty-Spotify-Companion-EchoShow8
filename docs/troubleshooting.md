# Troubleshooting

- **No device in adb:** confirm USB debugging, approve the computer and check `adb devices`.
- **Nothing playing:** open official Spotify, play a track locally and enable Companion notification access and monitor.
- **Queue empty / unavailable:** Spotify may not expose queue items or actions.
- **Lyrics missing:** LRCLIB may not have a match; check internet connectivity and try another song.
- **Visualizer static:** grant audio permission, verify local playback, and check whether the device exposes an audio output signal.
- **App update fails:** check package and signing certificate compatibility. Do not remove the app until you understand the settings-loss implications.
- **Slow animations:** choose the clock temporarily; performance improvements are on the roadmap.

For diagnosis: `adb logcat -s OfficialSpotifySession CompanionLyrics CompanionSpectrum AndroidRuntime`. Redact personal data and private URLs before sharing logs. File a bug report with device, ROM, Rusty Spotify Companion version, steps and relevant evidence.
