# Build and release

Install JDK 17 or 21 and Android SDK Platform 36. Set ANDROID_HOME or let Android Studio create local.properties. Use the included Gradle 8.13 wrapper.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Windows: `gradlew.bat :app:assembleDebug`. Output: app/build/outputs/apk/debug/app-debug.apk. Use a dedicated device for instrumentation tests, which may change app state. The inherited Rust receiver source is retained for provenance, but compiling it is not necessary for the Spotify companion.

## Release signing

The release APK uses a dedicated signing certificate. Keep the key and recovery credentials securely outside Git. Supply SIGNING_KEYSTORE_FILE, SIGNING_KEYSTORE_PASSWORD, SIGNING_KEY_ALIAS and SIGNING_KEY_PASSWORD through the local environment or repository Actions secrets. Build with `assembleRelease`, verify the APK signature, generate SHA-256 checksums and attach the APK and a source archive for the tagged commit to the release.

A differently signed debug build cannot be upgraded in place. The manual CI workflow builds and tests without automatically publishing a release.

## Validation

The signed baseline release built successfully and passed release lint. Of 2,143 unit tests, 2,140 passed. Three failures in ControlPanelsTest and VisualStateTest also reproduce on the unchanged development baseline. They remain documented rather than changing the existing music experience. The release-signed build has not been installed on the working development device.
