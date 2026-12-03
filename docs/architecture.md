# Architecture

```mermaid
flowchart TD
    P[Spotify phone or desktop] -->|Spotify Connect| S[Official Spotify on Echo Show]
    S -->|Android MediaSession| M[OfficialSpotifySession]
    M --> R[ReceiverStateStore]
    R --> U[Spotify companion interface]
    U --> L[LRCLIB lyrics lookup]
    S -->|Audio output| V[Particle visualizer]
    U -->|Transport commands| S
```

The official Spotify application handles login, streaming, Connect and sound. Companion reads media metadata and exposes supported transport actions; it does not register a separate Spotify Connect receiver. The local audio output capture drives particles when Android permits it. Lyrics use a separate network lookup. Album artwork and UI are managed locally; local video loops are optional. This edition focuses on enhancing the Spotify display. The original Rust receiver, smart-home, camera and other inherited code remain for provenance and compatibility with the existing implementation; these are outside the supported scope.
