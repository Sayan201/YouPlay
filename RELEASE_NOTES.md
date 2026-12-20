# YouPlay v1.0.0 — First Stable Release

Welcome to **YouPlay v1.0.0** — the first official stable release of YouPlay (`com.music.youplay`)!

Built on Jetpack Compose and Kotlin Multiplatform, YouPlay pairs the YouTube Music catalog with a refined Crystal Liquid Glass interface, lossless/multi-source support, customizable player controls, and privacy-preserving playback enhancements.

---

### Highlights

- **Official YouPlay Identity & Package (`com.music.youplay`)**
  - Independent production Android application ID (`com.music.youplay`) and side-by-side dev flavor (`com.music.youplay.dev`), complete with YouPlay branding, adaptive icons, and signed `prodRelease` APKs.
  - Built-in GitHub Releases update checker with ABI-aware APK selection and SHA-256 / signing-certificate verification.

- **Crystal Liquid Glass Player & Redesigned Settings**
  - Translucent frosted-glass surfaces powered by `Haze` with NexText-inspired crystal liquid glass transport controls, adaptive artwork palettes, OLED black theme, and *Preserve Style* custom color presets.
  - **Seekbar & MiniPlayer Styles**: Choose between **Samy Wave**, **Aurora Silk**, and **iOS** player seekbars plus the **Aurora Silk** MiniPlayer timeline.
  - **Lyrics & Telemetry**: Crisp above-title lyrics preview, 3-line scrolling lyrics view, **Stats for Nerds** audio telemetry pill, portrait & landscape layouts, and reduce-motion / custom animation speed controls.
  - **Modular Live-Preview Settings**: Searchable settings with live pinned previews for Appearance, Player, Seekbar Wave Style, MiniPlayer, Lyrics, and Cover Motion.

- **SponsorBlock Integration**
  - Opt-in SponsorBlock segment skipping with per-category controls (`sponsor`, `selfpromo`, `interaction`, `intro`, `outro`, `preview`, `filler`, `music_offtopic`) and an interactive skip prompt using privacy-preserving 4-character SHA-256 hash-prefix lookups.

- **YouTube Music Autoplay, Playback & Extraction Reliability**
  - Matches YouTube Music *Up Next* automix order and buffering behavior, with an optional YouTube Music algorithm toggle in playback settings.
  - Updated **InnerTubeX v0.13.2** resolver with 8-digit STS recovery, session-scope synchronization, and tokenized `WEB_REMIX` / `TVHTML5` fallback.
  - Gapless playback, configurable crossfade curves, Smart Automix transitions, skip silence, loudness normalization, multiband equalizer, `PrecisionAudioSink`, USB DAC preference, and Dolby Atmos / Spatial Audio support.

- **Multi-Source, Synced Lyrics & Integrations**
  - Support for YouTube Music, HTTP **Addon** sources (`FLAC` / `Lossless` / `Hi-Res` / `Atmos`), optional JioSaavn, local device audio, and **SMB** / **WebDAV** shares, plus offline downloads.
  - 29 lyrics providers with word-by-word / line-by-line synced lyrics (`TTML` / `LRC`), custom fonts, in-player translation, and optional offline synced lyrics.
  - YouTube Music account sync (including 256kbps Opus for YouTube Premium), **Spotify** connect & playlist import + Canvas, **Discord** Rich Presence, **Listen Together**, **Last.fm**, **ListenBrainz**, Chromecast, and 18 languages.

---

### Package & Installation Notes

- **Android Production ID:** `com.music.youplay`
- **Available APKs:** `arm64-v8a` (recommended for most modern Android phones), `armeabi-v7a`, `x86_64`, and `universal`.
- **Upgrading from ChordPlay / BitChord / Dev builds:** Because YouPlay uses its own `com.music.youplay` package ID and release signing key, install this cleanly as a fresh app (it can coexist alongside `.dev` or upstream packages).
