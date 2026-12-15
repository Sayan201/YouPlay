<div align="center">

<img src="assets/banner.png" alt="YouPlay" width="520" />

# YouPlay

**A modern, aesthetic YouTube Music client for Android.**

<br/>

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg?style=flat-square)](LICENSE)
[![Latest Release](https://img.shields.io/github/v/release/Sayan201/YouPlay?style=flat-square&label=Release&color=FF2D55)](https://github.com/Sayan201/YouPlay/releases)
[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84.svg?style=flat-square)](https://github.com/Sayan201/YouPlay/releases)
[![Kotlin Multiplatform](https://img.shields.io/badge/Architecture-Kotlin%20Compose-7F52FF.svg?style=flat-square)](https://kotlinlang.org/)

<br/>

[Overview](#overview) • [Key Features](#key-features) • [Downloads](#downloads) • [Acknowledgments](#acknowledgments) • [Disclaimer](#disclaimer--legal-notice) • [License](#license)

</div>

---

## Overview

> [!IMPORTANT]
> YouPlay is not affiliated with, endorsed by, or connected to YouTube or Google in any way. Use it at your own discretion.

YouPlay is a modern, high-performance music client designed for listeners who care about both audio quality and visual craft. Built with Jetpack Compose and Kotlin Multiplatform, YouPlay pairs the streaming catalog of YouTube Music with a clean, tactile Liquid Glass interface.

> [!NOTE]
> YouPlay is a fork of **[ChordPlay](https://github.com/code4nigel/ChordPlay)** by **Shivanshu ([@code4nigel](https://github.com/code4nigel))**, which itself was built on top of the open-source audio and streaming baseline of **[BitChord](https://github.com/kushagrasinghx/BitChord)** by **Kushagra Singh ([@kushagrasinghx](https://github.com/kushagrasinghx))**.

---

## Key Features

- **Liquid Glass Player & Settings**: Translucent frosted-glass cards, pill transport controls, real-time audio quality badges (`OPUS` / `AAC` / `Lossless`), and adaptive artwork palettes.
- **Synced Lyrics & Offline Playback**: Word-by-word and line-by-line synchronized lyrics, background playback, and offline downloads for songs, albums, and playlists.
- **High-Bitrate Streaming**: Supports Opus and AAC playback with gapless playback and crossfade.
- **Integrations**: YouTube Music account sync, Spotify Canvas & lyrics, Discord Rich Presence, Listen Together, Last.fm, and ListenBrainz.

---

## Downloads

Pre-built APKs will be available on the [Releases](https://github.com/Sayan201/YouPlay/releases) page once the first YouPlay release is published.

---

## Acknowledgments

- **[ChordPlay](https://github.com/code4nigel/ChordPlay)** by **Shivanshu ([@code4nigel](https://github.com/code4nigel))** — direct upstream project from which YouPlay is forked (Liquid Glass design system, Replay Year, Live Stations, Melody / Tuner, Automix Studio, Onboarding, Your Space, and modular live-preview settings).
- **[BitChord](https://github.com/kushagrasinghx/BitChord)** by **Kushagra Singh ([@kushagrasinghx](https://github.com/kushagrasinghx))** — upstream open-source baseline (audio service, streaming, download pipeline, and multiplatform core).
- **[InnerTubeX](https://github.com/MetrolistGroup/innertubex)** & **[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)** — YouTube Music catalog, cipher tiers, and stream extraction engines.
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
