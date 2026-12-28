<div align="center">

<a href="https://sayan201.github.io/YouPlay/">
  <img src="assets/showcase.jpg" alt="YouPlay — Modern YouTube Music client for Android (BitChord & ChordPlay fork)" width="100%" />
</a>

<br/>

# YouPlay

**YouTube Music Reimagined**

A modern, open-source YouTube Music client for Android — an actively maintained fork & alternative to **BitChord** and **ChordPlay**.

*Crystal Liquid Glass UI · Home Widgets · Lock Screen Player · YouTube Comments · Synced Lyrics · SponsorBlock · Lossless Multi-Source Audio*

<br/>

[![Latest Release](https://img.shields.io/github/v/release/Sayan201/YouPlay?style=flat-square&label=Release&color=FF2D55&logo=github)](https://github.com/Sayan201/YouPlay/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Sayan201/YouPlay/total?style=flat-square&label=Downloads&color=6E56CF)](https://github.com/Sayan201/YouPlay/releases)
[![Stars](https://img.shields.io/github/stars/Sayan201/YouPlay?style=flat-square&color=FFB020)](https://github.com/Sayan201/YouPlay/stargazers)
[![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/Sayan201/YouPlay/releases/latest)
[![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin-Compose%20%2F%20KMP-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-2F81F7?style=flat-square)](LICENSE)

<br/>

**[⬇️ Download Latest APK](https://github.com/Sayan201/YouPlay/releases/latest)** &nbsp;·&nbsp; **[🌐 Website](https://sayan201.github.io/YouPlay/)** &nbsp;·&nbsp; **[📝 Release Notes](RELEASE_NOTES.md)** &nbsp;·&nbsp; **[☕ Support](#support-youplay)**

[Overview](#overview) · [Highlights](#highlights-v140) · [Why YouPlay?](#why-youplay-bitchord--chordplay-alternative) · [Features](#features) · [Downloads](#downloads) · [Acknowledgments](#acknowledgments) · [License](#license)

</div>

---

## Overview

> [!IMPORTANT]
> YouPlay is an independent third-party client and is **not affiliated with, endorsed by, or connected to YouTube, Google, or Spotify**. Use it at your own discretion.

**YouPlay** is a fast, privacy-conscious **YouTube Music client for Android** built with Jetpack Compose and Kotlin Multiplatform. If you are looking for an actively maintained **BitChord fork**, **BitChord alternative**, **ChordPlay fork**, or **ChordPlay alternative**, YouPlay builds directly on both open-source foundations and adds adaptive glass home-screen widgets, built-in opt-in lossless audio with seamless prefetching, an opt-in Lock Screen Player, modernized YouTube comments, opt-in SponsorBlock with auto/manual skipping, Premium Glass visuals, customizable animated seekbars, a monochrome cold-launch splash, a vector Material 3 themed icon, and 1-tap first-run Google Drive restore.

> [!NOTE]
> **Lineage:** YouPlay (`com.music.youplay`) is a downstream fork of **[ChordPlay](https://github.com/code4nigel/ChordPlay)** by **Shivanshu ([@code4nigel](https://github.com/code4nigel))**, which builds on the open-source audio & streaming core of **[BitChord](https://github.com/kushagrasinghx/BitChord)** by **Kushagra Singh ([@kushagrasinghx](https://github.com/kushagrasinghx))**.

---

## Highlights (v1.4.0)

- **Adaptive Glass Home-Screen Widgets** — Choose from **Vinyl Sleeve** (2×2 & 4×2 resizable with a peeking vinyl disc, inline audio quality badge & progress bar), **Lyric Peek** (4×2 with live synced lyrics trio & quality badge), and **Listening Bento** (4×2 with a 7-day listening sparkline, quick-mix shortcuts & Resume bar), tuned with render coalescing and automatic bitmap cleanup.
- **Built-In Opt-In Lossless & Seamless Upgrades** — Enable built-in **Tidal / Qobuz** lossless sources (off by default, powered by **[Mornye](https://github.com/mornyeapp/Mornye)**) with one-time browser verification, live remaining-time status, automatic renewal, and patient upcoming-track read-ahead. **Auto-switch HQ audio** is on by default (`320 ms` equal-power crossfade), with a direct **Audio sources** shortcut in Audio options.
- **Refined Audio Options & Live Stats** — **6 s Crossfade** is now on by default right alongside Automix inside **Audio options**, and the **Stats for nerds** toggle sits directly inside the Audio Pipeline dialog (opened from the codec badge).
- **Kinetic Punch Splash & Material 3 Themed Icon** — A monochrome OLED cold-launch splash plays once per process (including first launch into onboarding, never repeating on warm reopens or song changes), paired with a crisp vector Material 3 themed launcher icon.
- **1-Tap First-Run Google Drive Restore** — Restore your settings and playlists directly from the welcome screen on first install via private hidden `drive.appdata` storage.
- **Hardening, Privacy & Performance** — Lossless encrypted preferences excluded from cloud backup, origin-scoped API headers & bounded metadata reads, async leak/race fixes, lighter DSP/Compose/widget memory usage, and release CI verification gates.

---

## Why YouPlay? (BitChord & ChordPlay Alternative)

| Area | What YouPlay Adds & Improves |
| --- | --- |
| **Home-Screen Widgets** | Adaptive glass **Vinyl Sleeve** (2×2 & 4×2), **Lyric Peek** (live synced lyrics + quality badge), and **Listening Bento** (7-day sparkline & quick-mix shortcuts) |
| **Lock Screen Player** | Opt-in full-screen player over the keyguard with an album-art liquid glass dock, clock styles, lyrics, quick actions, tactile play/pause feedback, and in-window Audio Output/Cast overlays |
| **YouTube Comments** | Modernized read-only in-player comments sheet with frosted-glass cards, shimmer loading, reply thread rails, `Top` / `Newest` sorting, pagination & *"Comments are turned off"* state |
| **Smarter Quality Upgrades** | Built-in opt-in **Tidal / Qobuz lossless** with verification timer, patient upcoming read-ahead, **auto-switch HQ** toggle (`320 ms` crossfade), **6 s** default crossfade alongside Automix, and direct **Audio sources** access |
| **Crystal & Premium Glass** | Default frosted **Liquid Glass** with `Haze` + opt-in **Premium Glass** (Android 13+) featuring prism refraction, glass-droplet switches, interactive touch sheen, and predictive back gestures |
| **Splash & Themed Icon** | Process-scoped monochrome OLED cold-launch splash (plays once, including first install) and a crisp vector Material 3 themed launcher icon |
| **Live Audio Pipeline Stats** | Accurate real-time **Stats for Nerds** telemetry (toggled inside the codec badge dialog) tracking active source, decoder, sample rate, bitrate, and DSP output across upgrades and downgrades |
| **Opt-In SponsorBlock** | Choose **Auto Skip** or **Manual Skip** for `intro`, `outro`, `sponsor`, `selfpromo`, `interaction`, `preview`, `filler`, and `music_offtopic` segments via hash-prefix lookups |
| **Algorithm & Backup** | Optional original **YouTube Music algorithm** toggle for Up Next queues + private **Google Drive (`drive.appdata`)** backup with 1-tap first-run welcome restore |
| **Playback Reliability** | Latest **Kotlin `2.4.21`**, **InnerTubeX `v0.14.0`**, IPv4 fallback, connection-pool resilience, privacy/backup hardening, and regular stable releases with in-app ABI-matched updates |

---

## Features

<table>
<tr>
<td width="50%" valign="top">

### 🎨 Design, Lock Screen & Liquid Glass
- **Crystal Liquid Glass UI** powered by `Haze` with specular rims & touch glow
- **Opt-in Premium Glass** (Android 13+): rainbow prism refraction & refracting glass switches (off by default)
- **Opt-in Lock Screen Player** with album-art liquid glass dock, clock modes, lyrics, quick actions & Audio Output/Cast overlays (available in Settings & onboarding)
- Dynamic artwork palette tinting, optional **Pure Black (AMOLED)** mode (off by default), and *Preserve Style* saved palettes
- **App-wide predictive back** card-lift gestures, crisp **vector Material 3 themed icon**, cold-launch splash screen, and modular live-preview Settings

</td>
<td width="50%" valign="top">

### 🎛️ Player, Lyrics & Comments
- **Customizable animated seekbars** across the player, podcasts, Lock Screen (independent override), and MiniPlayer timeline
- **Modernized YouTube Comments** sheet (read-only) with glass cards, artwork header, shimmer loading, reply thread rails, sorting & pagination
- **29 lyrics providers** (`TTML` / `LRC`), word-by-word sync, `[bg:]` vocals, translation, custom fonts & offline caching
- Tactile Play/Pause pop wave & morph animations, 3-line scrolling lyrics mode, portrait & landscape layouts, and adjustable motion speed

</td>
</tr>
<tr>
<td width="50%" valign="top">

### 🔊 Multi-Source & Audio Engine
- Stream from **YouTube Music** (incl. 256 kbps Opus for Premium), opt-in built-in **Tidal / Qobuz lossless**, HTTP **Addon** servers (`FLAC` / `Lossless` / `Hi-Res` / `Atmos`), optional **JioSaavn**, local files, **SMB** & **WebDAV**
- Patient next-track read-ahead, **auto-switch HQ** toggle (on by default) or manual **`Switch to HQ`** crossfade pill (`320 ms`), and **6 s** default crossfade alongside Automix
- Gapless playback, configurable crossfade curves, **Smart & Advanced Automix** with organic cover reveal, skip silence, multiband EQ, loudness normalization, `PrecisionAudioSink` & USB DAC preference
- Accurate live **Audio Pipeline / Stats for Nerds** dialog & offline downloads

</td>
<td width="50%" valign="top">

### 🌍 Discovery, Ecosystem & Privacy
- Personalized Home & Explore, **Your Space**, **Live Stations**, **Lucky Radio**, **Replay** recap, **Melody / Tuner**, and AI-music filtering
- Opt-in **SponsorBlock** skipping with **Auto Skip / Manual Skip** modes (hash-prefix API, 8 categories)
- **Spotify** connect, playlist import & Canvas loops
- **Discord** Rich Presence, **Listen Together** rooms, **Last.fm** & **ListenBrainz**, Chromecast, **Google Drive** hidden app-data backup (incl. first-run welcome restore), glass home-screen widgets & **18 languages**

</td>
</tr>
</table>

---

## Downloads

Download the latest signed production APK from **[GitHub Releases](https://github.com/Sayan201/YouPlay/releases/latest)** — full changelogs are in **[RELEASE_NOTES.md](RELEASE_NOTES.md)**.

| Build Variant | Best For |
| --- | --- |
| **`arm64-v8a`** *(Recommended)* | Almost all modern Android phones & tablets (smallest download) |
| **`armeabi-v7a`** | Older 32-bit ARM Android devices |
| **`x86_64`** | Android emulators & x86_64 devices |
| **`universal`** | Single combined APK covering all supported ABIs |

> [!TIP]
> YouPlay includes a built-in GitHub Releases update checker with ABI matching and SHA-256 / signing-certificate verification.

---

## Support YouPlay

YouPlay is free, open-source, and ad-free. If you enjoy using it and want to support ongoing development, server costs, and maintenance:

- **Star this repository** on GitHub to help others discover YouPlay as an open-source YouTube Music / BitChord / ChordPlay alternative.
- **Share feedback or bug reports** via [GitHub Issues](https://github.com/Sayan201/YouPlay/issues).
- **Donate via UPI (India):**

<div align="center">
  <img src="assets/donate-upi.jpg" alt="Support Sayan Chakraborty via UPI — chakraborty-1998@yescred" width="260" />
  <br/>
  <strong>Sayan Chakraborty</strong><br/>
  <code>chakraborty-1998@yescred</code>
</div>

---

## Acknowledgments

- **[ChordPlay](https://github.com/code4nigel/ChordPlay)** by **Shivanshu ([@code4nigel](https://github.com/code4nigel))** — direct upstream project (Liquid Glass design system, Replay Year, Live Stations, Melody / Tuner, Automix Studio, Onboarding, Your Space, and modular live-preview settings).
- **[BitChord](https://github.com/kushagrasinghx/BitChord)** by **Kushagra Singh ([@kushagrasinghx](https://github.com/kushagrasinghx))** — upstream open-source baseline (audio service, streaming, download pipeline, and multiplatform core).
- **[InnerTubeX](https://github.com/MetrolistGroup/innertubex)** & **[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)** — YouTube Music catalog, cipher tiers, and stream extraction engines.
- **[Mornye](https://github.com/mornyeapp/Mornye)** (`LGPL-3.0`) — built-in opt-in **Tidal / Qobuz** lossless session signing & provider flow (`ZarzSession`, `LosslessProviders`).
- **[SponsorBlock](https://sponsor.ajay.app/)** — crowdsourced segment skip API used for opt-in SponsorBlock skipping.
- **[Dial](https://github.com/steeben/Dial)** by [@steeben](https://github.com/steeben) — adapted UI/filter components (AI music filtering via [Flow AI music list](https://ailist.flow-tube.org/v1/aimusic/) CC BY 4.0, [Spotify AI Blocker](https://github.com/CennoxX/spotify-ai-blocker) MIT, and [aimusic-blocklist](https://github.com/mankidev/aimusic-blocklist) MIT, plus content country, segmented controls, switches, glass alert, and docking search).

Full third-party notices, libraries, vendored UI, fonts, ML models, ported components, and license texts are available in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [LICENSES/](LICENSES/).

---

## Disclaimer & Legal Notice

YouPlay is an independent third-party audio player and client. It is not affiliated with, endorsed by, or connected to Google LLC, YouTube, YouTube Music, Spotify AB, Dolby Laboratories, Discord, or any of their parent companies.

- **No Media Hosting**: YouPlay does not host, upload, or store copyrighted music files. It operates strictly as an interface to play local device storage or stream media directly from public or user-authenticated APIs.
- **Fair Use & API Usage**: This software is provided for personal, educational, and fair-use purposes. Users are responsible for ensuring their usage complies with local copyright laws and applicable Terms of Service.

---

## License

YouPlay is licensed under the **GNU General Public License v3.0 (GPLv3)**.

- **YouPlay**: Copyright (C) 2026 Sayan Chakraborty ([@Sayan201](https://github.com/Sayan201)).
- **ChordPlay (Upstream)**: Copyright (C) 2026 Shivanshu ([@code4nigel](https://github.com/code4nigel)).
- **BitChord (Upstream)**: Copyright (C) 2024-2026 Kushagra Singh and BitChord contributors.
- **Redistribution & Attribution**: Any fork or derivative reusing this code must remain open-source under GPLv3, preserve all copyright and attribution notices, and clearly mark modifications.
- **Branding & Trademarks (GPLv3 §7e)**: Original upstream branding and trademarks (such as ChordPlay's name, logo, and banners) and YouPlay's own branding and assets are not granted for impersonation or redistribution under another project's identity.

See [LICENSE](LICENSE), [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), and [LICENSES/](LICENSES/) for full license texts and third-party notices.

<br/>

<div align="center">
  <sub>Made with Jetpack Compose & Kotlin Multiplatform · <a href="https://sayan201.github.io/YouPlay/">sayan201.github.io/YouPlay</a></sub>
</div>
