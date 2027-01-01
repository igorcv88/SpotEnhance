# SpotEnhance — Implementation Backlog & Milestone Tracker

Tracks incremental progress across visual PRs (**A–F**) and the separate experimental local-mix track (**X0–X3**). Updated on every milestone commit.

---

## Milestone Summary

PRs A–F now ship together as `pr-a-f` -> `main`, and X0–X3 as `pr-x` -> `main`. The branches below are the history of each stage.

| PR | Branch -> Base | Scope | Status | Verification Gate |
|---|---|---|---|---|
| **PR A** | `pr-a` -> `main` | Foundation, fail-closed profiles (`9.1.94.1929` & `9.2.14.2576`), cosmetic allowlist, zero-`INTERNET` settings app, `OpticalLabActivity` + `LensShader`, sanitized diagnostics | **DONE** | `14/14` unit tests, `lintDebug` 0 errors, `assembleDebug` 0 permissions, offline DEX extractor verified on both APKs |
| **PR B** | `pr-b` -> `pr-a` | Local GPU `RenderNode` backdrop (`BackdropCoordinator`, `BackdropSource`, 16 MiB cap, 0 idle recordings), `GlassRenderer`/`GlassSurface`, `OriginalStateStore`, `MediaSurfacePolicy`, `NavbarChromeController`, `MiniPlayerChromeController` | **Implemented locally** | TDD unit tests (host geometry/exclusion, shared backdrop idle=0, 5 tabs preserved incl. Create/Premium, IME suspend, video fallback, 100% restore) + lint + APK build |
| **PR C** | `pr-c` -> `pr-b` | Expanded `NowPlayingActivity`, `WindowInsets` immersion (public APIs), read-only `VisualTrackState` + `TransitionEpoch` dedup, bounded `ArtworkPalette` (zero network), `VisualTransitionController` (`180–320 ms`, respects animators disabled, video/Canvas bypass) | **Implemented locally** | TDD unit tests (`A->B->C` fast skip cancel, `B->A` return, image error, animators off, video active bypass, immersion flag restore) + lint + APK build |
| **PR D** | `pr-d` -> `pr-c` | Home, mixes, playlists, albums, and Search sticky appbars/chrome; RecyclerView/Compose recycling identity guards; selective depth budget (no per-card offscreen capture) | **Implemented; device check pending** | Fast scroll, tab switch, long lists, sticky headers, zero recycled-item state leak |
| **PR E** | `pr-e` -> `pr-d` | Bottom sheets, context menus, decorative queue chrome, and native lyrics surface styling (existing Spotify lyrics only; zero external lyrics/unlocks) | **Implemented; device check pending** | Drag/dismiss, IME, hit-testing, TalkBack contrast, clean 100% restore |
| **PR F** | `pr-f` -> `pr-e` | S25 Ultra physical Perfetto validation (`120 Hz` p95/p99 frame budget), negative-profile tests, regression matrix, explicit user sign-off before any release | **Partly done; module never loaded on a device** | 5x Perfetto runs on `SM-S938B` (`p95 overrun <= baseline + 0.5 ms`), zero playback/account regressions |
| **PR X0** | `pr-x0` -> `main` | Read-only static/contract investigation of `spotify:local` & `9.2.x` `STS` local import vs official Mix (`playlistmixing`/`automix`), 5-case matrix, synthetic WAV fixtures, integration verdict (zero mutable hooks) | **Implemented locally** | Reproducible report (`docs/x0/X0_LOCAL_MIX_INVESTIGATION.md`) + deterministic synthetic audio fixture tests (`python -m unittest`) |
| **PR X1** | `pr-x1` -> `pr-x0` | Standalone `LocalAudioSource` (SAF) + `LocalAudioAnalyzer` (async off-main-thread BPM, beatgrid, key, reduced waveform, hash cache, manual override) | **BACKLOG (Future Wave)** | Zero network, zero catalog audio access, bounded memory, deterministic fixture accuracy |
| **PR X2** | `pr-x2` -> `pr-x1` | Independent `LocalMixLab` prototype (since X0 proves official Mix requires backend traits + native `EsAutomix` + server `mix-list-lens`) with audible editable transitions across user-authorized SAF files | **BACKLOG (Future Wave)** | Audible editable local transition, plan persistence/resume, zero catalog spoofing |
| **PR X3** | `pr-x3` -> `pr-x2` | Thermal/battery/120 Hz isolation validation, SAF permission revocation & missing-file fallbacks, explicit keep-separate or close decision | **BACKLOG (Future Wave)** | Official playlists & visual module completely unaffected |

---

## Detailed Checklist for Active Wave (PRs A, B, C, X0)

### PR A — Foundation + Diagnostics + Optical Proof
- [x] Gradle project (`JDK 17`, `compileSdk 36`, `minSdk 33`, `targetSdk 36`, Xposed API `82`, Robolectric `4.14.1`).
- [x] `LICENSE` (`GPL-3.0-only`), `NOTICE`, `LICENSES/MIT-*.txt`, `docs/PROVENANCE_LEDGER.md`, `docs/HOOK_ALLOWLIST.md`, `docs/INVENTORY_APK.md`.
- [x] Offline profile verifier `tools/extract_spotify_profile.py` passing on `9.1.94.1929` and `9.2.14.2576`.
- [x] `ApkIdentity`, `VisualTarget`, `ReflectionProfile`, `Profile_9_1_94_1929`, `Profile_9_2_14_2576`, `TargetResolver`, `DexDiscoveryTool`.
- [x] `XposedEntry`, `CosmeticHookAllowlist`, `HookRegistry`, `FeatureHealth`, `PageLifecycle`, `ConfigSnapshot`.
- [x] Zero-`INTERNET` app UI (`MainActivity`, `OpticalLabActivity`, `CalibrationGridView`), `Preferences`, `ConfigTransport`.
- [x] `GlassMaterial`, `LensShader`, `FrameMetrics`, `LifecycleMetrics`, `CompatibilityReport`.
- [x] Handoff & backlog documentation (`docs/HANDOFF.md`, `docs/BACKLOG.md`).

### PR B — Renderer + Navbar + Mini-Player
- [x] `host/OriginalStateStore`: `WeakHashMap` state capture, native mutation replay, 100% restoration.
- [x] `host/ViewTreeAdapter`: window geometry (`RTL`, translation, scroll, insets) + foreground glass exclusion in `collectBackdropViews`.
- [x] `host/MediaSurfacePolicy`: live `SurfaceView` / `TextureView` / `VideoSurfaceView` detection (`SAMPLEABLE_CONTENT` vs `ACTIVE_VIDEO_SURFACE`).
- [x] `host/VisualHost`: per-Activity coordinator & lifecycle cleanup.
- [x] `glass/SceneFrame`, `glass/BackdropSource`, `glass/BackdropCoordinator` (shared bottom-chrome recording, 0 idle recordings, 16 MiB GPU cap), `glass/FrameScheduler`.
- [x] `glass/GlassRenderer` & `glass/GlassSurface`: per-lens `LensShader` + `blurNode` + `clipNode` + cached `RenderEffect` + safe non-HW canvas fallback.
- [x] `features/chrome/NavbarChromeController` & `MiniPlayerChromeController` + `XposedEntry` registration via `HookRegistry`.
- [x] Consolidation review: single per-window controller per view, id-only target matching, host background replay, fail-closed callbacks, lens layers counted in the 16 MiB budget, scroll-correct backdrop, AGSL compile test, `XSharedPreferences` config delivery.
- [ ] Device check: shader pixels, restoration and hook behaviour on a real host.

### PR C — Expanded Now Playing + Track Transitions
- [x] `motion/TransitionEpoch` & `motion/VisualTrackState` (immutable, generation-deduped, zero retained Spotify objects).
- [x] `motion/ArtworkPalette` (bounded local `Drawable`/`Bitmap` swatch extraction, zero network, contrast-safe tint).
- [x] `motion/VisualTransitionController` (`180–320 ms` visual crossfade, respects `animatorsEnabled == false`, cancels on fast skip `A->B->C`, zero playback/audio coupling).
- [x] `features/nowplaying/NowPlayingImmersionController` (public `WindowInsetsController`, full window state restoration).
- [x] `features/nowplaying/ReadOnlyTrackObserver` & `ExpandedNowPlayingController` (`OverlayHidingGradientBackgroundView`, `PeekScrollView`, `cover_art_container`, `VideoSurfaceView` bypass) + `XposedEntry` wiring.
- [x] Consolidation: Liquid Glass on `revised_template_sticky_header`, `playback_controls_container` and `revised_template_overlay_footer` through `host/SurfaceDecorator`; tint from `HARDWARE` and crossfading artwork.
- [ ] Device check: capsule sizing, tint over real covers, `9.2.14` id presence, restoration.

### PR X0 — Experimental Local Files Mix Investigation
- [x] Disassemble `not-mixable.reason` enums (`Lp/ftn0;` in `9.1.94.1929`, `Lp/fju0;` in `9.2.14.2576`).
- [x] Author `docs/x0/X0_LOCAL_MIX_INVESTIGATION.md` (problem statement, `9.1.94` vs `9.2.14` delta, 5-case matrix, DEX/proto/Esperanto contracts, gate decision).
- [x] Author `docs/x0/HANDOFF_X.md` (X1–X3 roadmap & S25U 120 Hz isolation budget).
- [x] Author `tools/x0/generate_synthetic_fixtures.py` & `tools/x0/test_synthetic_fixtures.py` (deterministic synthetic WAV beatgrid fixtures + unit tests).

### PR D — Page headers
- [x] `features/headers/HeaderChrome`: `browse_app_bar`, `app_bar`, `toolbar_wrapper`, collapsed `header_layout` `toolbar`, `search_field_root`, through `SurfaceDecorator` in the main window.
- [x] Identity guards: no list or Compose-hosted views, restore on detach/hide/id change, 200 dp / 120 dp height caps, three lenses, shared 16 MiB budget, no per-card captures.
- [x] Tests: recycling, view reuse, scroll collapse, tab switching, kill switch, garbage collection of released views.
- [ ] Device check: which of these screens the installed build still draws with Views (Compose screens stay native), and how the bars look.

### PR E — Sheets, menus, queue and lyrics
- [x] `features/sheets/SheetChrome`: `bottom_sheet_container`, `design_bottom_sheet`, `bottom_sheet_root`, `bottom_sheet`, `queue_sheet`, queue header/controls, in Activity and Dialog windows; background only.
- [x] Compositor blur behind dialog sheets when the system allows cross-window blur, restored on dismiss.
- [x] Card around the lyrics element once the host fills it; a colour the host set is kept. No lyric fetching, unlocking or entitlement change.
- [x] Tests: clicks, content description, padding, outline, restore, dismiss, list rows, kill switches. `OriginalStateStore` no longer lets a restored drawable override host padding.
- [ ] Device check: drag, swipe dismiss, IME in sheets, TalkBack order, contrast, and which menus are Views rather than Compose (Compose and `PopupWindow` menus stay native).

### Consolidation review (A–F)
- [x] Seven defects fixed in B–F; list and tests in `docs/HANDOFF.md` 3.11.
- [x] APK facts in `docs/HANDOFF.md` corrected against the real files (sizes, dex counts, split hashes).

### PR F — Validation
- [x] Profile, hook targets and resource ids checked against the APK installed on the S25 Ultra.
- [x] AGSL compile and off-screen lens timing on its GPU (`tools/lens_probe`).
- [x] Negative version tests, Perfetto config, collection script and overrun analyzer (`tools/perf`), regression matrix (`docs/VALIDATION.md`).
- [ ] Load the module (no root or framework on the phone), walk the matrix, five baseline and five module runs, idle-recording check, memory and thermal.
- [ ] Owner sign-off before any release.

## Local validation

B and C pass debug unit tests, lint and both assemblies. The shipped AGSL compiles under Robolectric SDK 35; host restoration and hook behaviour still require a loaded module; the shader was since verified on the device (see PR F). Now Playing ids were read from the `9.1.94.1929` resources; no `9.2.14.2576` APK was available, so those surfaces no-op there if the ids differ. Immersion hides only the status bar.

X0 lives on pr-x0, independently based on main. Its fixture test passed. The five playback scenarios are predictions awaiting device checks.
