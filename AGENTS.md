# AGENTS.md — YouPlay

YouTube Music client (Android primary, KMP Desktop JVM secondary, optional Go Listen Together server). Downstream fork of **ChordPlay** (`code4nigel/ChordPlay`) ← **BitChord** (`kushagrasinghx/BitChord`).

- **Repo**: `Sayan201/YouPlay` (`main`) · **License**: GPLv3
- **Android ID**: `com.music.youplay` (`.dev` flavor, `.benchmark` build type) · **Version**: `versionName = "1.3.0"`, `versionCode = 183` (`app/build.gradle.kts`)
- **Legacy namespaces kept**: Kotlin package & Android namespace stay `com.music.bitchord` (`:app`), `com.music.bitchord.shared` (`:shared`), `com.music.bitchord.sharedui` (`:sharedUi`); Desktop `packageName = "ChordPlay"`, `mainClass = com.music.bitchord.desktop.MainKt`.
- **Stack**: No `libs.versions.toml` (inline versions). Gradle `8.11.1` · AGP `8.10.1` + overridden R8 `8.13.23` · Kotlin `2.4.21` · CMP `1.10.3` (desktop `1.12.0` non-Win / `1.10.3` Win) · Temurin JDK 21 in CI (`:app`/`:shared`/`:sharedUi` JVM 17, `:desktopApp` JDK 21) · `:app` `compileSdk 37` / `targetSdk 36` / `minSdk 26` (`:shared`/`:sharedUi` `compileSdk 36`) · Go `1.27.0` (`backend/`).
- **Key `:app` deps**: Compose BOM `2024.12.01` (+ `foundation:1.10.0`), Media3 `1.11.0`, Ktor `3.5.2`, kotlinx-serialization `1.11.0`, Coil `3.0.4`, Haze `1.3.1`, InnerTubeX `v0.14.0`, NewPipeExtractor `v0.26.3`, QuickJS `1.0.14`, ONNX Runtime `1.28.0`, SMBJ `0.15.0`, Cast `22.2.0`.

## Module Map (`settings.gradle.kts`)

| Path | Responsibility & key entry points |
| --- | --- |
| `:app` (`app/`) | Android client (auto-skipped if no `ANDROID_HOME`/`ANDROID_SDK_ROOT`/`sdk.dir`). `BitChordApplication.kt`, `MainActivity.kt`, `ui/MainViewModel.kt`, `ui/AndroidAppUiHost.kt`, `ui/MainOverlaysHost.kt`, `ui/lockscreen/` (opt-in ColorOS-style album-art liquid glass Lock Screen Player over keyguard with Audio Output/Cast overlay; needs `SYSTEM_ALERT_WINDOW` + MIUI ops; exposed in onboarding `DesignStyleStep`), `ui/components/glass/` (`ExhaleMotion`, `InteractiveHighlight`, `SpecularRim`, `GlassLight`, `BackCardMotion`, `AndroidLiquidToggle`), `playback/PlaybackService.kt`, `playback/audio/` (`PrecisionAudioSink`, `DspChain`, `LosslessOutput`, `usb/`, `bluetooth/`), `playback/smart/` (`TrackAnalyzer`, `AutomixModelManager`), `playback/Autoplay.kt`, `playback/CrossfadeController.kt`, `playback/SponsorBlockPlaybackController.kt` (`AUTO_SKIP` / `MANUAL_SKIP`), `data/settings/AppSettings.kt` (incl. `lockScreenSeekbarStyle` defaulting to `COLOR_OS`="Comet", `"follow"` sentinel for Same as player), `data/sources/` (`AddonSource`, `JioSaavnSource`, `SourceRegistry`, `SourceResolver`), `data/innertube/` (`AndroidStreamHooks`, `AndroidNetworkKey`, `PlaybackTracker`, `potoken/PoTokenWebView.kt`), `ui/screens/settings/` (`SettingsSection.kt`, `sections/` incl. `LockScreenSection` & 5-style `ProgressBarStyleGrid`, `previews/`), `download/`, `auth/`, `widget/`. Also vendors `androidx/media3/decoder/ffmpeg/*` and patched `org/schabi/newpipe/extractor/utils/Utils.java`. |
| `app/src/main/cpp/` | CMake `3.22.1` (C++17, 16KB page alignment): `bitchord_analysis`, `bitchord_dsd`, `bitchord_dst`, `bitchord_mp3`. Prebuilt `app/src/main/jniLibs/{arm64-v8a,armeabi-v7a,x86_64}/libffmpegJNI.so`. |
| `:shared` (`shared/`) | KMP (`androidTarget`, `jvm`, `jvmSharedMain`, stub `iosMain`). Zero Android/Compose deps in `commonMain`. `data/Http.kt` (`ProcessLifetimeExecutor` + `YouTubeAddressFamily`), `data/YouTubeAddressFamily.kt`, `data/model/QueueEntryIdentity.kt`, `data/innertube/` (`Innertube`, `InnertubeParser`, `InnerTubeXResolver`, `PlayabilityLog`, `StreamResolver`, `PlayerClient`, `potoken/`), `data/lyrics/` (29 providers + `LyricsTranslation`, `TtmlLyrics`, `[bg:]` LRC support), `data/CommentsRepository.kt` (read-only InnerTube `WEB` comments & replies), `data/sponsorblock/SponsorBlockRepository.kt`, `data/spotify/`, `data/canvas/`, `data/sources/`, `data/aimusic/`, `data/mixes/`, `data/melody/`, `data/webdav/`, `data/YtMusicRepository.kt`, `data/LocaleTags.kt`, `playback/AutoMixVisualFeed.kt`, `playback/AutoMixVisualState.kt`, `playback/smart/` (`TransitionPlanner`, `TransitionPolicy`). |
| `:sharedUi` (`sharedUi/`) | KMP Compose UI shared by Android & Desktop: `ui/player/` (`NowPlayingScreen`, `NowPlayingBackdrop`, `NowPlayingLandscape`, `AutoMixCover`, `AutoMixReveal`, `AutoMixRevealClock`, `LockScreenNowPlaying` (+ `LockScreenAudioOutputSheet`, play/pause pop wave + morph), `PodcastPlayerDeck` (Comet scrubber w/ quartile ticks), `SeekbarStyles` (`COLOR_OS`="Comet" rounded capsule white tip + album-art conical glow + drifting comet-dot sparks via `drawCometParticles` strictly behind tip / `ONE_UI`="Samy Wave", `SAMY_WAVE`="You Wave" default), `PlayerControls`, `PlayerLyrics`, `PlayerQueue`, `CommentsSheet`, `MeshGradient`, `LivePalette`; note play orbs keep `alpha = 1f` on outer `86.dp` Box so HWUI never clips ripples into a square `saveLayer`), `ui/screens/` (`Home`, `Explore`, `Library`, `LiveStations`, `Radio`, `Search`), `ui/theme/`, `ui/components/`, `ui/replay/`. 18 locales in `commonMain/composeResources/values*` (`com.music.bitchord.sharedui.resources`). |
| `:desktopApp` (`desktopApp/`) | Compose JVM desktop app (`Main.kt`, `DesktopApp.kt`, `DesktopAudioEngine.kt`, `DesktopPoTokenWebView.kt`, `DesktopMpris.kt`, `DesktopWindowsMedia.kt`, `DesktopDiscordRpc.kt`, `DesktopListenTogether.kt`). Uses JavaFX `21.0.10`, JavaCPP FFmpeg `7.1.1`, Ktor `3.0.3`, serialization `1.7.3`, GraalJS `24.1.2`, `sqlite-jdbc`. |
| `backend/` | Standalone Go `1.27` WebSocket Listen Together server (`gorilla/websocket v1.5.3`, no DB; time-anchor sync). |
| `native/` & `models/` | C/C++ DSP/analyzer, FFmpeg JNI (`librempeg`), vendored `lame`. Int8 ONNX models (`beat_this`, `chord_recognition`, `vocals_umxhq`) bundled into `:desktopApp` only, not `:app`. |
| `tools/` & `version/` | `tools/sync_translations.py` (`--check`, `--export-missing`, `--import-translations`); `RELEASE_NOTES.md` (canonical YouPlay release notes); `site/` (GitHub Pages landing, Privacy Policy, ToS); build history JSONs in `version/`. |
| `.agents/` & `docs/` | `.agents/rules/chordplay-design-system.md` (summarized below), `docs/CHORDPLAY_DESIGN_SYSTEM.md`, `docs/LOCALIZATION.md`, `docs/LYRICS_TRANSLATION.md`, `docs/adr/`. |

## Architecture & Design Rules

- **Navigation**: State-driven in `MainActivity.kt` (no `NavHost`). Tab constants `TAB_HOME=0`, `TAB_RADIO=1`, `TAB_LIBRARY=2`, `TAB_SEARCH=3`, `TAB_PODCASTS=4`; detail stack in `MainViewModel.detailStack` (`StateFlow`). App-wide predictive back uses `HandlePredictiveBack` (`BackCardMotion.kt`) with separate `backCardState` / `overlayBackCardState`; `SettingsSheet` only registers its own `BackHandler` when `onSectionChange == null` so sub-section back never steals priority from overlays (`Sources`, `Equalizer`, etc.).
- **Built-in lossless (Tidal/Qobuz)**: `SourceKind.TIDAL`/`QOBUZ` (`isLossless`, rank 1, built-in, off by default) ported from Laya/Mornye/SpotiFLAC-Extension (LGPL-3.0). One-time browser verification on the Sources screen (`LosslessVerifyDialog` / desktop loopback page via `DesktopLossless`), broker sessions in `EncryptedPrefs` (`bitchord_lossless`) / DPAPI, `shared/src/jvmSharedMain/.../sources/lossless/` (`ZarzSession`, `LosslessProviders`, `LosslessReminders`, `LosslessWatch`), `LosslessSource` + `LosslessReminderAlarms` on Android. Tidal saves DASH manifests as `.mpd` (cache dir `lossless-manifests` / desktop temp `youplay-manifests`); Qobuz direct FLAC URLs. Lost/expired sessions switch the source off and notify once; renewed automatically before expiry. Verified info only, no user agent/key hardcoded.
- **HiRes-Nightly keyed addon**: build-seeded addon id `__build_nightly__`, label `HiRes-Nightly`, off by default, release builds only (`!BuildConfig.DEBUG` / desktop `NIGHTLY_URL` system props), fixed non-reorderable Sources row. Keyed lookups (`?id=<videoId>`, `X-API-Key`/`Bearer`, `videoId` forwarded from `targetIn`/`PlaybackService`/`AudioCache`/`MainViewModel`) match the exact YouTube upload, skip `/manifest.json` & `/search`, infer `flac` from verified `fLaC` headers, check FLAC duration within 5s drift, and fall back across `urls` mirrors via shared `StreamMirrors` (`shared/src/jvmSharedMain/.../sources/StreamMirrors.kt`) in Android `ChunkedDataSource` and Desktop `DesktopAudioEngine` (unit-tested in `KeyedAddonProbeTest`); key/UA shipped via `NIGHTLY_URL`/`NIGHTLY_TOKEN`/`NIGHTLY_UA` (desktop `-Dbitchord.nightly.*`), never exposed. `LOSSLESS_USER_AGENT` (local.properties/env, default `Mornye/5.4.0`) generated by shared `genLosslessUserAgent`.
- **Persistence**: No Room/SQLite in `:app`. Uses `SharedPreferences` (`bitchord_settings`), `EncryptedPrefs` (`bitchord_auth`), and singleton stores (`AuthStore`, `DownloadStore`, `LocalPlaylistStore`, `MelodyStore`, etc.) initialized in `BitChordApplication.onCreate()`.
- **Playback**: Media3 `PlaybackService` (`MediaLibraryService`) + `QueueCoordinator`, `Autoplay`, `CrossfadeController`, `SponsorBlockPlaybackController`, DSP processors, `PrecisionAudioSink`, `LosslessOutput`, `FfmpegAudioRenderer` fallback. Cold-start `resolveWithModulePriority` waits up to `2.5s` (`SOURCE_WAIT_START_MS`) for higher-ranked sources before falling back to YouTube; late upgrades follow `AppSettings.autoSwitchHqAudio` (default `false`, toggled inside `AudioOutputSheet` via `PlayerSettings`, alongside an `AudioSourcesRow`/`AudioSourcesBridge` shortcut to Sources; `showNerdStats` toggle lives inside `AudioPipelineDialog` opened from the codec badge): manual mode shelves them (`NerdStats.availableUpgrades`) behind a tappable `SwitchToUpgradePill` (`QualityUpgradeBridge`), while auto mode (or user tap) calls `swapIn` (silent audition + `320ms` equal-power crossfade onto `spare` via `adoptPlayerForQualityUpgrade`, with `replaceMediaItem` fallback). Next songs always prefetch HQ ahead of playback. Extraction: `InnerTubeXResolver` + `StreamResolver` + `NewPipeExtractor` fallback + `PoTokenWebView`.
- **Design system (`.agents/rules/chordplay-design-system.md` + `docs/CHORDPLAY_DESIGN_SYSTEM.md`)**:
  - Multi-layer frosted glass with `Haze` blur + `1dp` `Color.White.copy(alpha = 0.08f)` border (no flat opaque panels).
  - Dynamic artwork palette tinting with WCAG AA contrast; `#0D0E12` base / `#000000` OLED.
  - Spring physics animations (`Spring.DampingRatioMediumBouncy`, `Spring.StiffnessLow`), never linear.
  - Fonts: **Poppins** (display/headings), **Parkinsans** (body/metadata).
  - Modular settings: add sub-screens under `ui/screens/settings/sections/` (`SettingsSection` enum) with a live pinned preview at top for visual settings (`ui/screens/settings/previews/`).
- **Audio PR rule (`CONTRIBUTING.md`)**: Never claim app telemetry proves physical hardware behavior; separate source metadata, decoder format, DSP, AudioTrack, HAL, advertised capability, and physical endpoint.

## Critical Gotchas

- **Release signing fails hard**: Missing `keystore.properties` or env vars (`ANDROID_KEYSTORE_PATH`/`KEYSTORE_FILE`, `ANDROID_STORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`) throws `GradleException` for `*Release` tasks. `benchmark` is `initWith(release)` (debug-signed, `.benchmark` suffix).
- **Do NOT drop R8 `8.13.23` override**: Prevents `NowPlayingScreen` debug `VerifyError` and Kotlin 2.3 metadata warnings while AGP bundles older R8.
- **NewPipeExtractor pinned to `v0.26.3`**: `v0.26.4` breaks player-JS parsing. `:app` strips upstream `Utils*.class` (`stripNewPipeExtractorUtils`) and declares transitive deps manually — re-derive on bump.
- **Dual Ktor/serialization**: `:app`/`:shared` use Ktor `3.5.2` + serialization `1.11.0`; `:desktopApp` uses Ktor `3.0.3` + serialization `1.7.3`. Keep `CMP_DESKTOP` aligned with `:desktopApp` (Linux `1.12.0` vs Windows `1.10.3`).
- **Stale upstream docs/scripts**: `CONTRIBUTING.md`, `ADDITIONAL.md`, `version/Android/README.md`, `scripts/publish-release.ps1` still reference ChordPlay; `DESKTOP.md` and `backend/go.mod` still reference BitChord. Trust `app/build.gradle.kts`, `settings.gradle.kts`, `backend/go.mod`, and `.github/workflows/android-*.yml`.
- **Compose stability**: `compose_stability.conf` marks `kotlin.collections.*`, `data.model.*`, and perf policy classes stable (must remain immutable). Enable compiler reports with `-Pchordplay.composeReports=true`.
- **IPv4 forced**: `gradle.properties` sets `-Djava.net.preferIPv4Stack=true`.
- **FFmpeg `.so` rebuild**: Checked-in under `app/src/main/jniLibs/`; rebuild via `native/ffmpeg/build.sh` (NDK + `librempeg`).
- **CI user preferences**: Prefer `abi=arm64-v8a` when dispatching `android-build.yml`, and share the GitHub Actions run link instead of auto-downloading APK artifacts.

## Conventions, Build, Test & CI

- **Style**: `kotlin.code.style=official`; no Spotless/ktlint/detekt. Conventional commits (`fix(autoplay): ...`, `feat(player): ...`). Docs-only commits to `main` can use `[skip ci]`.
- **Tests & checks**:
  ```sh
  ./gradlew :app:testDevDebugUnitTest :shared:jvmTest :sharedUi:jvmTest :app:lintDevDebug
  ./gradlew assembleDevDebug                       # -PabiFilter=arm64-v8a to narrow ABI
  python tools/sync_translations.py --check        # Also test LocaleStringsTest
  ./gradlew :desktopApp:test                       # JDK 21
  cd backend && go test -v ./...                   # Go 1.27+
  ```
- **Active CI (`.github/workflows/`)**:
  - `android-check.yml`: PRs & pushes to `main` (unit tests + `:app:lintDevDebug`).
  - `android-build.yml`: `workflow_dispatch` (`variant`, `retention_days`, `abi` -> `-PabiFilter`).
  - `android-release.yml`: tag push `v*` or `workflow_dispatch` -> signed `:app:assembleProdRelease` + GitHub Release (extracts matching tag section from `RELEASE_NOTES.md`, falling back to GitHub generated notes).
  - `pages.yml`: deploys `site/` (+ `assets/icon.png`, `assets/banner.png`, `assets/showcase.jpg`, `assets/social-preview.png`) to GitHub Pages (`sayan201.github.io/YouPlay/`).
  - `*.disabled` workflows are inactive.

## Maintenance Rule (Required)

- **Always keep `AGENTS.md` up to date**: Any modification to this repo — including dev/beta/prod release bumps, module/file/dependency changes, design rule updates, playback/settings changes, or CI/workflow edits — MUST update this file in the same commit with the latest verified info. Keep it compact and token-efficient.
