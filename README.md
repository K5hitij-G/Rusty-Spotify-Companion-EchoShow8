<div align="center">

# SpotiWrap

### Enhance your Spotify experience on Echo Show 8.

[![MIT License](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
![Android](https://img.shields.io/badge/Android-8%2B-3DDC84)
![Echo Show](https://img.shields.io/badge/Tested-Echo%20Show%208-blue)
![Source version](https://img.shields.io/badge/Source-v2.0.0-orange)

An unofficial Spotify display companion for unlocked Echo Show 8 devices running Android.

**[Previous signed APK (v1.16.0)](../../releases/tag/v1.16.0) · [Installation](#installation) · [Screenshots](#screenshots) · [Credits](#credits)**

</div>

![Now playing on Echo Show 8](screenshots/now-playing.png)

## About

SpotiWrap (formerly Rusty Spotify Companion) gives an already-unlocked Echo Show 8 a dedicated, immersive Spotify interface. The official Spotify Android app handles login, streaming, audio and Spotify Connect; this companion adds a purpose-built landscape music display using Android's MediaSession APIs.

This is a **music-focused adaptation of [Rusty by SerafiniJose](https://github.com/SerafiniJose/rusty)**, not the full Rusty application. The original project has a much broader feature set, including smart-home dashboards, cameras and network media playback. If you want those features or an independent Spotify Connect receiver, visit the original Rusty repository.

This adaptation was **vibe-coded with ChatGPT**, through iterative prompting and testing on physical Echo Show hardware. The original Rusty author and contributors deserve credit for the foundation, interface and substantial inherited code.

## Project status

**v2.0.0 is the final planned feature release for now.** Future updates are limited to bug fixes, security fixes and Spotify or Android compatibility maintenance. No new features are planned. The v2.0.0 source is available; a signed v2.0.0 APK is not yet published. The previous v1.16.0 APK remains available. Performance gains are not guaranteed on every interaction.

![SpotiWrap icon](app/src/main/res/mipmap-xxxhdpi/ic_launcher.png)

## Screenshots

Historical v1.16.0 captures from the working application on a 1280 × 800 Echo Show 8, showing the NCS release Everything by Diamond Eyes and the existing interface. No simulated interface images are used.

| Synchronized lyrics | Live Spotify queue |
| --- | --- |
| ![Lyrics](screenshots/synced-lyrics.png) | ![Queue](screenshots/spotify-queue.png) |

| Audio-reactive visualizer | Album-gradient clock |
| --- | --- |
| ![Visualizer](screenshots/live-visualizer.png) | ![Clock](screenshots/clock-screensaver.png) |

| OLED-style clock | Screensaver settings |
| --- | --- |
| ![OLED clock](screenshots/oled-screensaver.png) | ![Screensaver settings](screenshots/screensaver-settings.png) |

[More screenshots](screenshots/README.md).

Featured track: [Diamond Eyes - Everything (NCS Release)](https://ncs.io/Everything), released by NoCopyrightSounds. Album artwork, songs and lyrics belong to their respective rights holders. Screenshots demonstrate the interface; their media content is not covered by this project's MIT license.

## Features

- **Immersive now playing:** album artwork, adaptive colors, adjustable background blur and playback controls.
- **Official Spotify integration:** use your existing Spotify account and control the device through Spotify Connect.
- **Synced lyrics:** LRCLIB lookup, automatic scrolling, current-line highlighting and tap-to-seek when supported.
- **Live queue:** upcoming tracks with high-quality cover thumbnails when exposed by Spotify; edit the queue in Spotify itself.
- **Audio-reactive visualizer:** NCS-inspired circular particle display.
- **Ambient screensavers:** album-gradient clock, OLED-style clock and live visualizer.
- **Local video loops:** optional MP4 artwork animations; not official Spotify Canvas retrieval.
- **Display controls:** fullscreen, keep-awake, startup monitoring, clock format and speaker volume.

## Scope

| Capability | This edition |
| --- | --- |
| Spotify display, lyrics and visualizer | Supported focus |
| Independent Spotify Connect receiver | No; uses official Spotify |
| Home Assistant, camera feeds, DLNA and other original Rusty integrations | Outside supported scope; inherited implementation may remain |
| Unlocking or flashing Echo Show firmware | Not provided |
| Spotify account or subscription modifications | Not provided |

## Compatibility

| Item | Details |
| --- | --- |
| Tested hardware | Unlocked Echo Show 8 (crown), Android 11 / LineageOS |
| Display | 1280 × 800 landscape |
| Android minimum | API 26 (Android 8.0); other devices unverified |
| APK architecture | ARM64 and ARMv7 |
| Application ID | `dev.rusty.app.companion` |
| Version | 2.0.0 |
| Stock Amazon firmware | Unsupported / unverified |

## Installation

1. Install the official Spotify Android app on your already-unlocked Echo Show and sign in there.
2. For v2.0.0, build from source as described below. The previous signed v1.16.0 APK remains in [Releases](../../releases/tag/v1.16.0). Once a signed v2.0.0 APK is available, use the following installation command.
3. Install it using Android Platform Tools:

```sh
adb devices
adb install -r SpotiWrap-v2.0.0.apk
```

4. Launch SpotiWrap and grant notification access.
5. Start playback in Spotify, then return to the companion. Grant audio capture permission if you want the visualizer.

See the [installation guide](docs/installation.md) and [troubleshooting](docs/troubleshooting.md). Earlier debug-signed development builds cannot be updated directly with a differently signed release APK.

## Building from source

Android Studio, JDK 17 or 21, Android SDK 36 and the included Gradle wrapper (8.13).

```sh
git clone https://github.com/K5hitij-G/Rusty-Spotify-Companion-EchoShow8.git
cd Rusty-Spotify-Companion-EchoShow8
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

On Windows use `gradlew.bat`. APK output: `app/build/outputs/apk/debug/app-debug.apk`. The original Rust receiver does not need to be compiled for this companion build.

## Documentation

- [Installation](docs/installation.md) · [Compatibility](docs/compatibility.md) · [Troubleshooting](docs/troubleshooting.md)
- [Architecture](docs/architecture.md) · [Privacy and permissions](docs/privacy.md)
- [Build and release](docs/build.md) · [Performance and validation](docs/performance.md)
- [Changelog](CHANGELOG.md) · [Contributing](CONTRIBUTING.md) · [Third-party notices](THIRD_PARTY_NOTICES.md)

## Credits

- **[SerafiniJose / Rusty](https://github.com/SerafiniJose/rusty)** — original application, architecture, design and substantial source code. Please support the original project.
- [Konsl / Spicetify Visualizer](https://github.com/Konsl/spicetify-visualizer) — particle visualizer inspiration and source adaptation.
- [LRCLIB](https://lrclib.net/) — synchronized lyrics lookup.
- ChatGPT by OpenAI — AI-assisted development of this adaptation.
- All upstream and dependency contributors.

The original MIT copyright and license remain intact in [LICENSE](LICENSE). Third-party components retain their own licenses.

## Disclaimer

An independent community project. Not affiliated with, endorsed by or sponsored by Spotify, Amazon or the original Rusty maintainer. Spotify and Echo Show are trademarks of their respective owners. The official Spotify application is obtained separately.
