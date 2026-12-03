# Installation

**v2.0.0 source is available. A signed v2.0.0 APK is not yet published.** Build from source or use the previous signed v1.16.0 release. The command below applies once the signed v2.0.0 APK is available. on Echo Show 8

You need an already-unlocked Echo Show 8 running compatible Android (tested on Android 11 / LineageOS, crown), and the separately installed official Spotify Android app. Sign in inside Spotify.

Download the signed APK from the [latest release](../../../releases/latest). With Android Platform Tools and USB debugging enabled:

```sh
adb devices
adb install -r SpotiWrap-v2.0.0.apk
adb shell am start -n dev.rusty.app.companion/dev.rusty.app.HomeActivity
```

Grant notification access to SpotiWrap, ensure its Spotify monitor is running, and start Spotify playback. Use the player, lyrics and queue controls. Tap the clock to preview the selected screensaver. Settings → Screensaver offers Album gradient, OLED and Visualizer. The visualizer needs audio capture permission.

Optional local MP4 loops can be imported from Spotify settings; use media you have permission to use. Official Spotify Canvas is viewed in Spotify itself.

Earlier debug-signed development builds cannot be updated directly with the release-signed APK. Before removing an existing installation, record its preferences; uninstalling clears app data. No firmware change or Spotify uninstall is required.
