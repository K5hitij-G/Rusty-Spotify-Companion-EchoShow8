# Changelog

## v2.0.0 - SpotiWrap (final planned feature release)

- Renamed to SpotiWrap with a matte grey launcher icon.
- High-quality queue cover thumbnails, bounded caching and retry handling.
- Improved exact-track artwork fallback and stricter LRCLIB matching for featured artists and Smart Shuffle metadata.
- Background artwork processing and queue retrieval moved off the UI thread; shared image loader.
- No custom Spotify Connect selector or account authorization; official Spotify handles device selection.
- Final planned feature release for now; future updates are limited to fixes and compatibility maintenance.
- Short device benchmarks showed mixed frame smoothness results; not a guaranteed speedup.

## v1.16.0 — Initial release

First release of Rusty Spotify Companion for unlocked Echo Show 8 devices, derived from Rusty 2.8.2.

- Official Spotify Android playback integration.
- Landscape player with immersive artwork and adjustable background blur.
- Synced lyrics and live queue, subject to provider and session availability.
- Audio-reactive particles and ambient clock screensavers.
- Local video loops and display controls.
- Signed ARM APK, source archive, installation guides and device screenshots.

The original Rusty project has a separate [release history](https://github.com/SerafiniJose/rusty/releases). Its wider smart-display integrations are outside this edition's supported scope.
