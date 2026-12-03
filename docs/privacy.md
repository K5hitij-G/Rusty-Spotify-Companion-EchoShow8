# Privacy and permissions

Spotify authentication and music playback happen in the official Spotify application. Companion asks Android for notification listener access to find local MediaSession controllers, filtering for the official Spotify package. Android grants broad notification access, although the Companion monitor does not read notification contents.

The lyrics lookup sends track title, artist, album and duration to LRCLIB over HTTPS. Artwork lookup may contact Spotify-provided artwork hosts. Audio capture permission enables the visualizer; audio is processed locally for display, not intentionally recorded or transmitted by the visualizer.

Inherited optional services can involve local networking, camera, storage, brightness, overlays or other permissions. These inherited features are outside the supported scope of this music-focused edition; only enable services you need. Do not expose the remote control service to the public internet. Consult the inherited documentation for those services, noting that they have not been validated for this adaptation.

Do not include Spotify credentials, device identifiers, private network addresses or personal logs in issues. This is a description of the Companion path, not a comprehensive independent security audit of all inherited code.
