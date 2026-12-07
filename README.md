# YUTA MUSIC

Premium Android music player built with Java, AndroidX Media3 and GitHub Actions.

## Product decisions
- Online catalog: Audius read-only discovery and streaming first.
- Local library: on-device audio.
- Playback: Media3 foreground service, media notification and lock-screen controls.
- Overlays: Android Dynamic Island-style pill and movable floating mini-player.
- UI: premium iOS-inspired design, dark-first; Bangla and English planned.
- Build: GitHub Actions debug APK artifact.

## Audius
Most read-only Audius endpoints can be explored without credentials; API keys increase rate limits. Create a developer app at https://api.audius.co/plans or Audius Settings when needed. Never commit an API secret. Reference: https://docs.audius.co/api/

## Build
Push to main or run Actions > YUTA MUSIC Android APK > Run workflow. The workflow uploads YUTA-MUSIC-debug-apk.

## Roadmap
1. Project foundation and build pipeline
2. Audius discovery, search and stream integration
3. Offline media scanner and library
4. Media3 playback service and notification controls
5. Dynamic Island and floating overlay services
6. Playlists, favorites, equalizer, lyrics, widgets and polish

Android overlays and background behavior require user-granted permissions and may be restricted by device battery management.
