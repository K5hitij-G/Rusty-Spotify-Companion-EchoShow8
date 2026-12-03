# Performance and validation

The working development build underlying v1.16.0 was exercised on an unlocked Echo Show 8. Recorded visualizer performance was around 27–28 FPS with approximately 20.8 ms worker time per frame in one observation. Playback memory PSS was roughly 126–132 MiB in another sample. These are observational values, not controlled benchmarks.

Future improvements may reduce redundant rendering, artwork processing and queue queries while preserving the existing visuals and playback behavior. Changes should be measured on hardware with comparable playback states, permissions and screen settings.

Test the player, lyrics, queue, screensavers, transitions and lifecycle. A successful build and automated tests alone do not establish long-term stability.
