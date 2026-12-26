# YouPlay v1.3.0

Feature and polish release following **v1.2.0**, introducing the opt-in **Lock Screen Player**, expanded animated seekbar customization, a refreshed **Comments** experience, organic **AutoMix** visuals, **SponsorBlock** auto/manual skip modes, and play/pause pop-wave fixes.

---

### What's New

- **Lock Screen Player (Opt-In)**
  - Full-screen player over the keyguard featuring an album-art-matched liquid glass dock, centered track credits, top-right lyrics toggle, stacked large or compact clock modes, tall/square artwork framing, animated Canvas artwork support, optional flashlight & app quick actions, keep-awake toggle, and in-window **Audio Output / Cast** overlays.
  - Added a dedicated **Lock Screen** settings sub-page with independent seekbar customization (plus a **Same as player** option) and added the **Lock Screen Player** toggle with permission flow to first-run onboarding.
  - Added a tactile **Play/Pause pop wave**, spring press rebound, and smooth icon morph animation on the Lock Screen control orb.

- **Expanded Seekbar & Podcast Player Polish**
  - Added two new animated artwork-reactive seekbar styles across the player, compact sliders, Settings live previews, and Lock Screen (bringing the picker to **5** styles total, with refreshed display labels).
  - Updated the default seekbar on both the **Lock Screen** and **Podcast / Audiobook** player (keeping subtle quartile chapter markers on spoken-word tracks).

- **Modernized Comments Sheet**
  - Redesigned the read-only YouTube comments sheet with frosted-glass comment cards, an artwork-tinted header, shimmer loading placeholders, and nested reply thread rails.

- **AutoMix & SponsorBlock Enhancements**
  - Added an organic **AutoMix** cover reveal transition during transitions and unified **Advanced Automix** into the main Automix settings (removing the duplicate Apple Music AutoMix toggle).
  - Added selectable **Auto Skip / Manual Skip** behavior for opt-in **SponsorBlock** segments.

### Fixes & Cleanup

- **Smooth Circular Play/Pause Pop Wave**
  - Fixed the square clipping artifact around the main player and podcast Play/Pause ripple waves by keeping the outer `86.dp` container at `alpha = 1f` and applying paused dimming directly to the core orb draws and icons (preventing HWUI from clipping expanding ripples inside an offscreen `saveLayer`).
- **Logging Cleanup**
  - Standardized internal playback/resolver log tags under `YouPlay`.

---

# YouPlay v1.2.0

Feature release following **v1.0.2**, adding read-only YouTube comments right inside the Now Playing screen and smarter cold-start source prioritization with manual **Switch to HQ** upgrades.

---

### What's New

- **YouTube Comments in Now Playing (Read-Only)**
  - Added an icon-only **Comments** button right beside ❤️ inside the player action capsule (`videoDockGlassPill`) for online tracks (`song.localUri == null`), staying accessible even when lyrics are open or comments are disabled.
  - Added a frosted-glass **CommentsSheet** with drag-to-dismiss synced to the comment list, **Top / Newest** sorting, automatic pagination, **Read more / Show less** expansion, expandable reply threads (*Show more replies*), pinned/verified/creator badges, creator heart indicator, like counts, and a 20-track in-memory LRU cache.
  - Added a clear **Comments are turned off** state when comments are disabled on YouTube (e.g., Topic / Art Track uploads), distinct from retryable network errors.
  - Backed by a new KMP `CommentsRepository` using InnerTube `WEB` `/youtubei/v1/next` (modern `commentEntityPayload` + legacy `commentRenderer` fallback) and covered by `CommentsParserTest`.

- **Smarter Source Startup & Manual `Switch to HQ` Pill**
  - On cold starts with higher-priority audio sources enabled (such as JioSaavn or addon sources), playback now waits up to **2.5 s** (`SOURCE_WAIT_START_MS`) before falling back to YouTube instead of switching abruptly mid-song. Prefetched queued tracks continue to start immediately.
  - When YouTube starts after a timeout and a higher-quality copy arrives later, the upgrade is shelved behind a tappable **`Switch to HQ` / `<bitrate>` / `Lossless` / `Hi-Res` / `Atmos`** pill beside the codec badge (`SwitchToUpgradePill` / `QualityUpgradeBridge`) so users choose when to crossfade over (`320 ms`).
  - Clears pending upgrade offers cleanly on revert, downgrade, or completed swap.

---

# YouPlay v1.0.2

Hotfix release following **v1.0.1**, fixing mid-song quality upgrade transitions, Audio Pipeline source telemetry, the Sources double-back glitch, Premium Glass toggle rapid-tap handling, app-wide predictive back, and the default AMOLED setting.

---

### Fixes & Improvements

- **Smooth Quality Upgrades (YouTube → JioSaavn / Lossless)**
  - Replaced the in-place `replaceMediaItem` hard cut in `swapIn()` with a dual-player **320 ms equal-power crossfade** on the standby player (`crossfadeIntoQualityUpgrade` / `adoptPlayerForQualityUpgrade`), syncing queue & live position with `LoudnessProcessor.setBlendTrim` headroom balancing and falling back cleanly if standby cannot prepare.
- **Accurate Live Audio Pipeline & NerdStats Telemetry**
  - Fixed Automix's background analysis-only YouTube Opus fetch overwriting `NerdStats`'s active source label (e.g. showing `Source: YouTube` over a `341 kbps` JioSaavn AAC stream).
  - Updated `NerdStats` snapshots immediately via `refreshNerdStatsFor` / `publishNerdStats` whenever a track's source is upgraded, fetched, reverted, or downgraded (`swapIn`, `watchUpgrade`, `revertCurrentToOriginal`, and `ResolvingDataSource`).
- **Navigation & Predictive Back**
  - Fixed the double-back glitch when leaving **Sources** (and other overlays) opened from inside a **Settings** sub-section (`SettingsSheet` only owns its `BackHandler` when standalone; `MainActivity` guards sub-section back behind `!settingsSubOverlayOpen`).
  - Added reusable `HandlePredictiveBack` card-lift gestures app-wide across detail pages, tabs, Settings sub-sections, Settings root, and overlays using separate `backCardState` / `overlayBackCardState`.
- **Premium Glass Toggle & Default Theme**
  - Fixed rapid-tap flicker and self-unmount snapping on the **Premium Glass** toggle by deferring `LocalPremiumSwitchRenderer` swaps (`260 ms` ON / `360 ms` OFF) and removing competing release animations from `AndroidLiquidToggle`'s cancellation `finally` block.
  - Turned **Pure Black (AMOLED)** dark mode **OFF** by default for new installs.

---

# YouPlay v1.0.1

A polish, performance, and reliability update following **v1.0.0**, featuring opt-in **Premium Glass**, smoother Home scrolling, upstream **BitChord v1.11.1** hotfixes, and updated core dependencies.

---

### What's New

- **Premium Glass (Opt-in, Off by Default · Android 13+)**
  - Added a **Premium Glass** toggle in **Settings → Liquid Glass**, **Appearance**, and **first-launch Onboarding** (localized across all 18 languages).
  - Enables vivid rainbow prism refraction on floating bars and controls (`chromaticAberrationAmount`), a clearer glass surface slab, and real `1.5×` refracting glass-droplet switches (`AndroidLiquidToggle`) with drag-to-toggle physics and seamless overlapped glide/deflate animations.
  - Stays off by default so standard Liquid Glass remains lightweight; automatically falls back to the upgraded `IosSwitch` when off or on Android 12 and below.

- **Liquid Glass & Motion Polish**
  - Added finger-tracking interactive sheen and touch glow on glass bars (`GlassNavBar`, `FloatingBottomBar`, `FrostedTopBar`, `AccountProfileSelector`), tilt-reactive specular rim lighting (`GlassLight`), fluid pill spring physics, and predictive back card-lift animations on detail pages.
  - Upgraded the default `IosSwitch` with drag-to-toggle, damped spring travel, squash/stretch, and press swell.

- **Home Scroll Performance Fixes**
  - Fixed per-frame recompositions during Home scroll caused by reading `homeBrandCollapse` in composition and inside `remember` keys.
  - Added a bounded LRU outline cache to `SmoothCornerShape` to eliminate repeated squircle path math during scrolling.
  - Disabled continuous `MeshGradientBackground` re-blurring on Home/Library entry cards (`MelodyHomeEntryCard` and `ServiceCard`).

- **Playback, Network & Lyrics Reliability (BitChord v1.11.1 Hotfixes)**
  - Upgraded **Kotlin `2.4.21`** and **InnerTubeX `v0.14.0`**.
  - Added `ProcessLifetimeExecutor` (prevents shared OkHttp dispatcher shutdown), automatic IPv4 trial fallback (`YouTubeAddressFamily` + off-main-thread `Http.evictConnections()`), `PlayabilityLog`, and hedged `VISIONOS_0_1` client fallback while preserving YouPlay's STS recovery and tokenized fallback.
  - Added `[bg:]` background vocals and closing-stamp parsing improvements in lyrics.

- **Project Site & Legal Docs**
  - Published the YouPlay GitHub Pages site (`https://sayan201.github.io/YouPlay/`) with updated Privacy Policy and Terms of Service.

---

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
