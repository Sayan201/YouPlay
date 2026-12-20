<div align="center">

<img src="assets/banner.png" alt="YouPlay" width="520" />

# YouPlay

**A modern, aesthetic YouTube Music client for Android.**

<br/>

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg?style=flat-square)](LICENSE)
[![Latest Release](https://img.shields.io/github/v/release/Sayan201/YouPlay?style=flat-square&label=Release&color=FF2D55)](https://github.com/Sayan201/YouPlay/releases/latest)
[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84.svg?style=flat-square)](https://github.com/Sayan201/YouPlay/releases/latest)
[![Kotlin Multiplatform](https://img.shields.io/badge/Architecture-Kotlin%20Compose-7F52FF.svg?style=flat-square)](https://kotlinlang.org/)

<br/>

[Overview](#overview) • [Key Features](#key-features) • [Downloads](#downloads) • [Acknowledgments](#acknowledgments) • [Disclaimer](#disclaimer--legal-notice) • [License](#license)

</div>

---

## Overview

> [!IMPORTANT]
> YouPlay is not affiliated with, endorsed by, or connected to YouTube or Google in any way. Use it at your own discretion.

YouPlay is a modern, high-performance music client designed for listeners who care about both audio quality and visual craft. Built with Jetpack Compose and Kotlin Multiplatform, YouPlay pairs the streaming catalog of YouTube Music with a tactile **Crystal Liquid Glass** interface, customizable playback, multi-source audio, and privacy-conscious integrations.

> [!NOTE]
> YouPlay is a fork of **[ChordPlay](https://github.com/code4nigel/ChordPlay)** by **Shivanshu ([@code4nigel](https://github.com/code4nigel))**, which itself was built on top of the open-source audio and streaming baseline of **[BitChord](https://github.com/kushagrasinghx/BitChord)** by **Kushagra Singh ([@kushagrasinghx](https://github.com/kushagrasinghx))**.

---

## Key Features

- **Crystal Liquid Glass UI & Themes**
  - Translucent frosted-glass cards and NexText-inspired crystal liquid glass transport controls powered by `Haze`.
  - Dynamic artwork palette tinting, true `#000000` OLED black theme, *Preserve Style* custom saved palettes, and modular live-preview Settings.
- **Customizable Player & Seekbars**
  - Switch between **Samy Wave**, **Aurora Silk**, and **iOS** seekbars, paired with the **Aurora Silk** MiniPlayer timeline.
  - Crisp above-title lyrics preview, 3-line scrolling lyrics mode, **Stats for Nerds** audio pipeline telemetry pill, portrait & landscape layouts, and adjustable animation speed / reduce-motion controls.
- **Synced Lyrics & Translation**
  - 29 lyrics providers with word-by-word and line-by-line synchronized lyrics (`TTML` / `LRC`), customizable typography (Poppins, Parkinsans, or custom font files), in-player translation, and optional offline synced lyrics storage.
- **Opt-In SponsorBlock Skipping**
  - Skip non-music segments automatically or via an interactive skip prompt with per-category toggles (`sponsor`, `selfpromo`, `interaction`, `intro`, `outro`, `preview`, `filler`, `music_offtopic`) using privacy-preserving hash-prefix lookups.
- **Smart Playback, Autoplay & Audio Engine**
  - YouTube Music *Up Next* automix order & buffering with an optional YouTube Music algorithm toggle, gapless playback, configurable crossfade curves, Smart Automix transitions, and skip silence.
  - Multiband equalizer, loudness normalization, `PrecisionAudioSink`, USB DAC preference, and Dolby Atmos / Spatial Audio support when supported by device & source.
- **Multi-Source & Local Library**
  - Stream from YouTube Music, external HTTP **Addon** servers (`FLAC` / `Lossless` / `Hi-Res` / `Atmos`), optional JioSaavn, local device storage, and **SMB** / **WebDAV** network shares, plus offline downloads for songs, albums, and playlists.
- **Discovery & Extras**
  - Personalized Home & Explore feeds, **Your Space** speed dial, **Live Stations**, **Lucky Radio**, **Replay** listening recap, **Melody / Tuner**, and AI-music filtering.
- **Account & Ecosystem Integrations**
  - YouTube Music account sync (including 256kbps Opus for YouTube Premium), **Spotify** connect & playlist import + Canvas loops, **Discord** Rich Presence, **Listen Together** rooms, **Last.fm** & **ListenBrainz** scrobbling, Chromecast, and 18 languages.

---

## Downloads

Download the latest signed production APK from the **[Releases](https://github.com/Sayan201/YouPlay/releases/latest)** page (see **[RELEASE_NOTES.md](RELEASE_NOTES.md)** for full changelogs):

- **`arm64-v8a`** — Recommended for most modern Android devices (smallest download).
- **`armeabi-v7a`** / **`x86_64`** — ABI-specific builds for older ARM or x86_64 devices.
- **`universal`** — Combined APK for all supported architectures.

YouPlay also includes a built-in GitHub Releases update checker with ABI matching and SHA-256 / signing-certificate verification.

---

## Acknowledgments

- **[ChordPlay](https://github.com/code4nigel/ChordPlay)** by **Shivanshu ([@code4nigel](https://github.com/code4nigel))** — direct upstream project from which YouPlay is forked (Liquid Glass design system, Replay Year, Live Stations, Melody / Tuner, Automix Studio, Onboarding, Your Space, and modular live-preview settings).
- **[BitChord](https://github.com/kushagrasinghx/BitChord)** by **Kushagra Singh ([@kushagrasinghx](https://github.com/kushagrasinghx))** — upstream open-source baseline (audio service, streaming, download pipeline, and multiplatform core).
- **[InnerTubeX](https://github.com/MetrolistGroup/innertubex)** & **[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)** — YouTube Music catalog, cipher tiers, and stream extraction engines.
- **[SponsorBlock](https://sponsor.ajay.app/)** — crowdsourced segment skip API used for opt-in SponsorBlock skipping.
- **[Dial](https://github.com/steeben/Dial)** by [@steeben](https://github.com/steeben) — adapted UI/filter components (AI music filtering using the [Flow AI music list](https://ailist.flow-tube.org/v1/aimusic/) CC BY 4.0, [Spotify AI Blocker](https://github.com/CennoxX/spotify-ai-blocker) MIT, and [aimusic-blocklist](https://github.com/mankidev/aimusic-blocklist) MIT, plus content country, segmented controls, switches, glass alert, and docking search).

Full third-party notices, libraries, vendored UI, fonts, ML models, ported components, and license texts are available in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [LICENSES/](LICENSES/).

---

## Disclaimer & Legal Notice

YouPlay is an independent third-party audio player and client. It is not affiliated with, endorsed by, or connected to Google LLC, YouTube, YouTube Music, Spotify AB, Dolby Laboratories, Discord, or any of their parent companies.

- **No Media Hosting**: YouPlay does not host, upload, or store copyrighted music files. It operates strictly as an interface to play local device storage or stream media directly from public or user-authenticated APIs.
- **Fair Use & API Usage**: This software is provided for personal, educational, and fair-use purposes. Users are responsible for ensuring their usage complies with local copyright laws and applicable Terms of Service.

---

## License

YouPlay is licensed under the **GNU General Public License v3.0 (GPLv3)**.

- **YouPlay**: Copyright (C) 2026 Sayan ([@Sayan201](https://github.com/Sayan201)).
- **ChordPlay (Upstream)**: Copyright (C) 2026 Shivanshu ([@code4nigel](https://github.com/code4nigel)).
- **BitChord (Upstream)**: Copyright (C) 2024-2026 Kushagra Singh and BitChord contributors.
- **Redistribution & Attribution**: Any fork or derivative reusing this code must remain open-source under GPLv3, preserve all copyright and attribution notices, and clearly mark modifications.
- **Branding & Trademarks (GPLv3 §7e)**: Original upstream branding and trademarks (such as ChordPlay's name, logo, and banners) and YouPlay's own branding and assets are not granted for impersonation or redistribution under another project's identity.

See [LICENSE](LICENSE), [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), and [LICENSES/](LICENSES/) for full license texts and third-party notices.
