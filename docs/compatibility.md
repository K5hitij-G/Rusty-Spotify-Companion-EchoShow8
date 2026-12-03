# Compatibility and scope

Rusty Spotify Companion is a Spotify-focused adaptation of [Rusty](https://github.com/SerafiniJose/rusty) for unlocked Echo Show 8 devices. Tested hardware: Echo Show 8 (crown), Android 11 / LineageOS, ARM, 1280 × 800. The working development build underlying v1.16.0 was exercised on this device. Other generations, stock firmware, phones and tablets are unverified. API 26 is the minimum build requirement, not a compatibility guarantee.

The official Spotify app handles playback. Queue, seek and transport actions depend on its local MediaSession capabilities. Lyrics depend on LRCLIB availability. Audio capture availability depends on Android and the device. Local video loops are not official Spotify Canvas.

Home Assistant dashboards, camera sharing, DLNA and other broader original Rusty functionality are outside this edition's supported scope. Related inherited code may still exist; use the original project if you want its broader feature set. This project does not provide unlocking, flashing or Spotify modifications.
