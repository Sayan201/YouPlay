<div align="center">

<a href="https://sayan201.github.io/YouPlay/">
  <img src="assets/showcase.jpg" alt="YouPlay — Modern YouTube Music client for Android (BitChord & ChordPlay fork)" width="100%" />
</a>

<br/>

# YouPlay

**A modern, open-source YouTube Music client for Android — an actively maintained fork & alternative to BitChord and ChordPlay.**

*Crystal Liquid Glass UI · YouTube Comments · Synced Lyrics · SponsorBlock · Multi-Source & Lossless Audio · Original YT Music Algorithm*

<br/>

[![Latest Release](https://img.shields.io/github/v/release/Sayan201/YouPlay?style=flat-square&label=Release&color=FF2D55&logo=github)](https://github.com/Sayan201/YouPlay/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Sayan201/YouPlay/total?style=flat-square&label=Downloads&color=6E56CF)](https://github.com/Sayan201/YouPlay/releases)
[![Stars](https://img.shields.io/github/stars/Sayan201/YouPlay?style=flat-square&color=FFB020)](https://github.com/Sayan201/YouPlay/stargazers)
[![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/Sayan201/YouPlay/releases/latest)
[![Kotlin Multiplatform](https://img.shields.io/badge/Kotlin-Compose%20%2F%20KMP-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-2F81F7?style=flat-square)](LICENSE)

<br/>

**[⬇️ Download Latest APK](https://github.com/Sayan201/YouPlay/releases/latest)** &nbsp;·&nbsp; **[🌐 Website](https://sayan201.github.io/YouPlay/)** &nbsp;·&nbsp; **[📝 Release Notes](RELEASE_NOTES.md)** &nbsp;·&nbsp; **[☕ Support](#support-youplay)**

[Overview](#overview) · [Why YouPlay?](#why-youplay-bitchord--chordplay-alternative) · [Features](#features) · [Downloads](#downloads) · [Acknowledgments](#acknowledgments) · [License](#license)

</div>

---

## Overview

> [!IMPORTANT]
> YouPlay is an independent third-party client and is **not affiliated with, endorsed by, or connected to YouTube, Google, or Spotify**. Use it at your own discretion.

**YouPlay** is a fast, privacy-conscious **YouTube Music client for Android** built with Jetpack Compose and Kotlin Multiplatform. If you are looking for an actively maintained **BitChord fork**, **BitChord alternative**, **ChordPlay fork**, or **ChordPlay alternative**, YouPlay builds directly on both open-source foundations and adds regular fixes, smoother upgrades, YouTube comments, opt-in SponsorBlock, Premium Glass visuals, and smarter multi-source audio switching.

> [!NOTE]
> **Lineage:** YouPlay (`com.music.youplay`) is a downstream fork of **[ChordPlay](https://github.com/code4nigel/ChordPlay)** by **Shivanshu ([@code4nigel](https://github.com/code4nigel))**, which builds on the open-source audio & streaming core of **[BitChord](https://github.com/kushagrasinghx/BitChord)** by **Kushagra Singh ([@kushagrasinghx](https://github.com/kushagrasinghx))**.

---

## Why YouPlay? (BitChord & ChordPlay Alternative)

| Area | What YouPlay Adds & Improves |
| --- | --- |
| **YouTube Comments** | Read-only in-player comments sheet (`Top` / `Newest`, replies, pagination, pinned/verified badges & *"Comments are turned off"* state) right beside ❤️ |
| **Smarter Quality Upgrades** | Waits up to **2.5 s** on cold start for higher-ranked sources (JioSaavn / addon FLAC), then shelves late finds behind a manual **`Switch to HQ`** pill with a **320 ms** equal-power crossfade |
| **Crystal & Premium Glass** | Default frosted **Liquid Glass** with `Haze` + opt-in **Premium Glass** (Android 13+) featuring prism refraction, glass-droplet switches, interactive touch sheen, and predictive back gestures |
| **Live Audio Pipeline Stats** | Accurate real-time **Stats for Nerds** telemetry tracking active source, decoder, sample rate, bitrate, and DSP output across upgrades and downgrades |
| **Opt-In SponsorBlock** | Skip `intro`, `outro`, `sponsor`, `selfpromo`, `interaction`, `preview`, `filler`, and `music_offtopic` segments via hash-prefix lookups |
| **Algorithm & Backup** | Optional original **YouTube Music algorithm** toggle for Up Next queues + private **Google Drive (`drive.appdata`)** settings & playlist backup |
| **Playback Reliability** | Latest **Kotlin `2.4.21`**, **InnerTubeX `v0.14.0`**, IPv4 fallback, connection-pool resilience, and regular stable releases with in-app ABI-matched updates |

---

## Features

<table>
<tr>
<td width="50%" valign="top">

### 🎨 Design & Liquid Glass
- **Crystal Liquid Glass UI** powered by `Haze` with specular rims & touch glow
- **Opt-in Premium Glass** (Android 13+): rainbow prism refraction & refracting glass switches (off by default)
- Dynamic artwork palette tinting, optional **Pure Black (AMOLED)** mode (off by default), and *Preserve Style* saved palettes
- **App-wide predictive back** card-lift gestures & modular live-preview Settings

</td>
<td width="50%" valign="top">

### 🎛️ Player, Lyrics & Comments
- **Samy Wave**, **Aurora Silk**, and **iOS** seekbars + Aurora Silk MiniPlayer timeline
- **In-player YouTube Comments** sheet (read-only) with sorting, pagination & reply threads
- **29 lyrics providers** (`TTML` / `LRC`), word-by-word sync, `[bg:]` vocals, translation, custom fonts & offline caching
- 3-line scrolling lyrics mode, portrait & landscape layouts, and adjustable motion speed

</td>
</tr>
<tr>
<td width="50%" valign="top">

### 🔊 Multi-Source & Audio Engine
- Stream from **YouTube Music** (incl. 256 kbps Opus for Premium), HTTP **Addon** servers (`FLAC` / `Lossless` / `Hi-Res` / `Atmos`), optional **JioSaavn**, local files, **SMB** & **WebDAV**
- **2.5 s wait-and-start** source prioritization + tappable **`Switch to HQ`** crossfade pill (`320 ms`)
- Gapless playback, configurable crossfade curves, **Smart Automix**, skip silence, multiband EQ, loudness normalization, `PrecisionAudioSink` & USB DAC preference
- Accurate live **Audio Pipeline / Stats for Nerds** sheet & offline downloads

</td>
<td width="50%" valign="top">

### 🌍 Discovery, Ecosystem & Privacy
- Personalized Home & Explore, **Your Space**, **Live Stations**, **Lucky Radio**, **Replay** recap, **Melody / Tuner**, and AI-music filtering
- Opt-in **SponsorBlock** skipping (hash-prefix API, 8 categories)
- **Spotify** connect, playlist import & Canvas loops
- **Discord** Rich Presence, **Listen Together** rooms, **Last.fm** & **ListenBrainz**, Chromecast, **Google Drive** hidden app-data backup & **18 languages**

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
