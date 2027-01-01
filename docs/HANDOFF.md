# SpotEnhance — AI Insights & Session Handoff

Last updated: **PRs A–F consolidated into `pr-a-f` after review** (`2026-12-31`).

> **Purpose:** Continuously maintained engineering handoff and AI reverse-engineering insights so any agent or contributor can resume seamlessly across context boundaries without re-decompiling APKs or guessing architectural invariants.

---

## 1. Non-Negotiable Scope & Guardrails

1. **Strictly Aesthetic LSPosed Module (`PRs A–F`):**
   - Module package: `io.github.igorcv88.spotenhance` (neutral identity `SpotEnhance`, neutral prism icon, **zero** Spotify logos/trademarks/assets).
   - Host scope: **exclusively** `com.spotify.music`, main UI process (`processName == "com.spotify.music"`).
   - **Zero `INTERNET` permission** in `AndroidManifest.xml` (enforced by unit test `ManifestAndScopeTest`).
   - **Fail-closed:** Unknown Spotify `versionName` / `versionCode` aborts hook installation immediately and leaves official UI 100% native.
   - **Bootstrap safe default:** `ConfigSnapshot.effectsEnabled` defaults to `false` in PR A bootstrap until explicitly toggled in `MainActivity` (`ConfigTransport` `ContentProvider`).
   - **Hard Hook Allowlist (`CosmeticHookAllowlist`):** Runtime-blocks any hook targeting `auth`, `login`, `oauth`, `token`, `entitlement`, `productstate`, `billing`, `adsmode`, `drm`, `widevine`, `okhttp`, `http`, `spclient`, `cosmos`, `esperanto`, `automix`, `playlistmixing`, `exoplayer`, `audiotrack`, `decoder`, `integrity`, etc. Read-only observers (`AutoValue_PlayerState$Builder`, `PlayerState`, `ContextTrack`, `VideoSurfaceView`) are permitted **only** when `readOnlyObserver == true` and must never mutate arguments/return values or retain player model references.
   - **Licensing:** Combined module is distributed under **GPL-3.0-only** (`LICENSE` + `NOTICE` + `LICENSES/MIT-*.txt`) due to adaptation of AGSL/RenderNode glass concepts from `InstaEclipse@0b27f99` (GPL-3.0), alongside MIT donors `OneUILiquidGlass@0ee1e7e`, `SpotiTheme@4bf28f6`, and `wamako/Plus@bb2ec1e`. `SpotifyStatusBarImmersive` (no license) is **never** copied; immersion in PR C is reimplemented from scratch using public `WindowInsetsController` APIs.
2. **Experimental Local Mix Track (`PRs X0–X3`):**
   - **Completely separate** from the visual module (`pr-x0` branches directly from `main`, **zero mutable hooks**).
   - Must never spoof catalog track IDs, alter entitlement/region/auth, touch DRM/encrypted cache, or inject a competing background player inside `com.spotify.music`.
3. **Git & CI Policy:**
   - Visual work, one PR (**do NOT auto-merge**): `pr-a-f` -> `main`. It contains the full history of the former stack `pr-a` … `pr-f` (PRs #1–#6, superseded) plus the review fixes in 3.11.
   - Experimental local mixing, one PR (**do NOT auto-merge**): `pr-x` -> `main`, containing X0–X3. It shares no file with the visual branch.
   - Always run `.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` locally and confirm exit `0` before pushing to preserve GitHub Actions budget.
   - note on Windows Robolectric: `app/src/test/resources/robolectric.properties` pins `sdk=34` because Robolectric `4.14.1` caps at API 35 while `compileSdk` / `targetSdk` is `36`.

---

## 2. Target Device & Verified Spotify Artifacts

- **Target Reference Device:** Samsung Galaxy S25 Ultra (`SM-S938B`), Android 17 (`SDK 37`), One UI `90000`, `1440x3120`, 120 Hz adaptive (`8.33 ms` frame period), Xposed API `82`.
- **Two Exact Pinned Profiles Supported (`TargetResolver`):**
  1. **`9.1.94.1929` (`versionCode = 147600575`):**
     - Monolithic APK SHA-256: `a0a6fbe6b87249bd3de88f16b342cce233f94513d41a0f6f2a06558ba51a9304` (`153,798,178` bytes, `classes.dex`..`classes17.dex`).
  2. **`9.2.14.2576` (`versionCode = 150226544`, pulled read-only from the S25 Ultra):**
     - `base.apk` SHA-256: `c9afd411b92e51c34d777e89d12e6c08aa05b6d72af529e5e02a3c5587f422bb` (`102,086,568` bytes, `classes.dex`..`classes14.dex`).
     - Split APKs: `split_config.arm64_v8a.apk` (`0199866adb1a...`), `split_config.en.apk` (`a8095bf426e1...`), `split_config.xxhdpi.apk` (`a2cd9af4db22...`).
- **Offline Profile Verifier:** `python tools/extract_spotify_profile.py <apk>` deterministically validates all profile method/field descriptors against raw DEX tables without runtime DexKit overhead.

---

## 3. Reverse-Engineering Insights & Obfuscation Deltas

### 3.1 Stable Unobfuscated Signatures (Identical in `9.1.94.1929` and `9.2.14.2576`)
- `com.spotify.music.SpotifyMainActivity->onCreate(Bundle)V`
- `com.spotify.mainlayout.ui.view.containers.MainLayoutContentContainerView`:
  - `setBackgroundColor-8_81llA(J)V` (Kotlin value-class `Color` setter on mini-player container)
  - `getBackgroundColor-0d7_KjU()J`
  - `getCornerRadius-D9Ej5fM()F`
- `com.spotify.mainlayout.ui.view.gradient.MainLayoutGradientView`:
  - `<init>(Context, AttributeSet)V`
  - `setBottomColor(Integer)V`, `getBottomColor()Integer`, `setTopColor(Integer)V`, `getTopColor()Integer`
- `com.spotify.nowplaying.musicinstallation.NowPlayingActivity->onCreate(Bundle)V`
- `com.spotify.nowplaying.scroll.view.PeekScrollView-><init>(Context, AttributeSet, int)V`
- `com.spotify.nowplaying.uiusecases.overlay.OverlayHidingGradientBackgroundView`:
  - `<init>(Context, AttributeSet, int)V`
  - `setColor(I)V`
- `com.spotify.betamax.player.VideoSurfaceView`:
  - `getSurfaceView()Landroid/view/SurfaceView;`
  - `getTextureView()Landroid/view/TextureView;`
- `com.spotify.player.model.AutoValue_PlayerState$Builder->build()Lcom/spotify/player/model/PlayerState;`
- `com.spotify.player.model.ContextTrack->uid()Ljava/lang/String;`

### 3.2 Obfuscated Symbols That Changed Across Builds (Pinned in `Profile_*`)

| Role | `9.1.86.2432` (SpotiTheme) | `9.1.94.1929` (`Profile_9_1_94_1929`) | `9.2.14.2576` (`Profile_9_2_14_2576`) |
|---|---|---|---|
| `player.overlayDrawable` (`GradientDrawable` field on `OverlayHidingGradientBackgroundView`) | `R0` | **`V0`** (`classes9.dex`) | **`S0`** (`classes10.dex`) |
| `artwork.currentTrack` (`PlayerState.track()` Optional return type) | `Lp/jz80;` | **`Lp/t1q0;`** (`c()Z`, `b()Object`) | **`Lp/uyw0;`** (`c()Z`, `b()Object`) |
| `artwork.trackMetadata` (`ContextTrack.metadata()` ImmutableMap return type, implements `java.util.Map`) | `Lp/ttv;` | **`Lp/on70;`** | **`Lp/j6c0;`** |

### 3.3 XML Layout & View Hierarchy Insights (`aapt2 dump xmltree`)
- **Mini-Player (`res/layout/now_playing_bar.xml`):**
  - Root is `androidx.constraintlayout.motion.widget.MotionLayout` (`@id/now_playing_bar_layout`, `clipToOutline=true`), hosted inside `MainLayoutContentContainerView` (`now_playing_mini_container` / `now_playing_view_container`).
  - Contains `1:1` `ImageView` cover art, `CarouselView`, action stubs, 2dp `ProgressBar`, and video surface:
    - In `9.1.94.1929`: direct `com.spotify.betamax.player.VideoSurfaceView` child.
    - In `9.2.14.2576`: `ViewStub` inflating `@layout/now_playing_bar_video_surface` on demand! Therefore `MediaSurfacePolicy` must dynamically check live visible `SurfaceView` / `TextureView` / `VideoSurfaceView` subtrees at refresh time, not just once at attach.
- **Expanded Cover Art (`res/layout/square_cover_art_content.xml`):**
  - Root `FrameLayout` (`@id/music_container`) -> `FrameLayout` (`@id/cover_art_container`) -> `ImageView` child.
  - **Important delta:** Resource entry name `cover_art_image` existed in `9.1.94.1929` but was removed/renamed in `9.2.14.2576`. In PR C, always locate the cover `ImageView` by resolving `@id/cover_art_container` (present in both builds!) and inspecting its `ImageView` child(ren), rather than hardcoding `cover_art_image` alone.
- **Bottom Chrome (`navigation_bar`, `navigation_bar_wrapper`, `bottom_gradient`):**
  - `MainLayoutGradientView` paints a tall opaque-to-transparent dark legibility scrim behind the bottom bar. Separating/attenuating that decorative gradient from the refractive `GlassSurface` prevents the lens from refracting pitch-black gradient ink while preserving tab label contrast and keeping all tabs (`Home`, `Search`, `Your Library`, `Create`, `Premium`) untouched.

### 3.4 Key Optical & GPU Architecture Notes (PR B & C)
- **Why view-level `View.setRenderEffect` alone cannot render backdrop glass:** Android's `View.setRenderEffect` applies the shader to the View's *own* `RenderNode` contents, not what lies behind it.
- **Approved 120 Hz GPU Pipeline:**
  1. `ViewTreeAdapter.collectBackdropViews(windowRoot, captureRect, activeGlassHosts)` gathers visible background views intersecting the lens region + `24dp` margin while **strictly excluding** all registered glass hosts and their descendants (zero self-reflection, zero temporary `setVisibility(INVISIBLE)` hacks, zero `Bitmap` / `PixelCopy` readback).
  2. `BackdropCoordinator` + `BackdropSource` record a single shared local GPU `RenderNode` (`se_backdrop_region`) per window frame when `navbar` and `miniplayer` are adjacent, with **zero re-recordings during steady idle** (`!dirty && geometryHash == lastGeometryHash`) and a hard `16 MiB` offscreen budget (`BackdropCoordinator.MAX_GPU_BUDGET_BYTES`).
  3. Each `GlassSurface` owns an isolated `LensShader` (`RuntimeShader`) + `blurNode` + `clipNode`, rebuilding chained `RenderEffect` **only** when `LensShader.updateUniforms(...)` reports a uniform/fingerprint change (zero shader compilation during scroll).
  4. Whenever `Canvas.isHardwareAccelerated()` is `false` (e.g., Robolectric tests or software fallback) or `MediaSurfacePolicy` detects `ACTIVE_VIDEO_SURFACE` (`SurfaceView`/`TextureView`), fall back cleanly without crashing or hallucinating hidden video pixels.

### 3.5 PR X0 Static Findings (Preview for `pr-x0` Branch)
- Bytecode & protobuf inspection of `9.1.94.1929` and `9.2.14.2576` confirms **why `spotify:local` files are non-mixable in official Mix**:
  1. `OpenedAudioFiles.toSpotifyLocalUri(LocalFile)` (`classes2.dex`) encodes local files strictly as `spotify:local:<artist>:<album>:<title>:<durationSec>` (no base62 catalog ID). Even `9.2.x`'s newer `STS` import flow (`spotify:internal:local_files_import` / `spotify.local_files_esperanto.proto.LocalFiles` in `Lp/c6a1;` / `Lp/ygj1;`, gated by `LocalFilesProperties` RemoteConfig) produces local items without backend audio analysis.
  2. Playlist item Mix eligibility (`Lp/dlj0;` in `9.1.94` / `Lp/urp0;` in `9.2.14`) requires playlist format-list attribute `"mix"` (`"mix-type" != "only-auto"`), item signal `"set-transition"`, and item attribute `"not-mixable" != "true"` (with `"not-mixable.reason"` mapped to enum `Lp/ftn0;` / `Lp/fju0;`).
  3. Official Mix editor & playback depend on three catalog-coupled native/backend subsystems:
     - **Extended Metadata traits:** `MixabilityTrait`, `Mixability`, `ThreeBandWaveforms` (`lows_`, `mids_`, `highs_`), `TrackSections`, `Cuepoints` (missing waveforms trigger `mixing_edit_page_missing_waveform_data_warning`).
     - **Native C++ Esperanto Automix engine** in `liborbit-jni-spotify.so` (`spotify.automix.esperanto.proto.Automix`, `GetComputedTransitionsRequest` with `EsAutomix$TrackPair`).
     - **Server Playlist Lens storage:** `mix-list-lens/api/v0/store-transition` (`StoreTransitionRequest` + `HarmonizeSaveRequestBody` with server `etag_`).
  4. **Architectural Verdict for X0:** No legitimate supported host contract exists to feed local SAF audio + local analysis into official Spotify Mix while preserving `spotify:local` identity. Therefore X1/X2 must pursue an independent **`LocalMixLab`** rather than spoofing catalog eligibility inside Spotify.

### 3.6 PR B Consolidation Findings (review before PR D)
- **`MainLayoutContentContainerView` is not the mini-player.** `res/layout/large_main.xml` and `horizontal_main.xml` use that class for `navigation_bar`, banner, agent and now-playing containers. Surfaces are identified by resource id only.
- **Hooks only observe.** `mini.backgroundSet` and `navigation.bottomColor` report the view; `VisualHost` routes it to the controller of the Activity window that owns it. One view has one `GlassSurface` and one `OriginalStateStore`.
- **Config delivery:** Android package visibility hides `ConfigTransport` from Spotify. The host reads LSPosed `XSharedPreferences` first (`xposedsharedprefs`), then the provider.
- **AGSL on the JVM:** Robolectric's SDK 33/34 native Skia only knows `sample()` and reports `cannot swizzle value of type 'shader'` for `backdrop.eval`. SDK 35 compiles the shipped shader (`LensShaderCompileTest`). Pixel output still needs a device.
- **Backdrop painting:** `View.draw` ignores the view's own scroll, and containers of a glass host must paint their background before their children (`BackdropSource.paintRegion`).
- **Fail-closed at runtime:** lifecycle listeners, layout passes, hook bodies and lens draws catch their own failures.

### 3.7 PR C Consolidation: chrome decorator and Now Playing ids
- `host/SurfaceDecorator` + `host/DecorationSpec` render any id-identified chrome: list items are never decorated, views restore on detach/hide/id change/kill switch, three lenses per window, one `WindowGlassState` budget shared by all backdrops (top and bottom chrome use separate captures so their union never spans the screen).
- `revised_template_page_layout`: `PeekScrollView` > `OverlayHidingGradientBackgroundView` (includes `revised_template_overlay`: `player_overlay_header`, `player_overlay_footer`, `playback_controls_container`, `revised_template_overlay_footer`) + `ScrollCardsContainer`; `revised_template_sticky_header` is an `EncoreViewStub` over the scroll.
- Ids come from the `9.1.94.1929` APK only.

### 3.8 PR D: page headers
- View-based headers in `9.1.94.1929`: `funkis_home` (`app_bar`), `browse_content_state` (`browse_app_bar` + Compose search bar), `header_layout` (`app_bar_layout` with `toolbar` pinned in a `CollapsingToolbarLayout`), `playlist_all_songs_page` (`toolbar_wrapper` over content).
- `AppBarLayout` moves by offset without a layout pass, so the window session also syncs on scroll.
- Material appbars sit beside their content, not over it: there the lens samples the window background and the visible change is rim and tint. Content passes behind only `toolbar_wrapper` and the collapsed toolbar.
- Compose screens expose no resource-id views; decorating them would need composable hooks, which are out of scope.

### 3.9 PR E: sheets, queue and lyrics
- View-based hosts in `9.1.94.1929`: `main_bottom_sheet_layout` (`bottom_sheet_container`), Material `design_bottom_sheet_dialog`, `layout_queue_sheet_content` (`queue_sheet`), `layout_queue_controls`, `lyrics_element` in the Now Playing overlay.
- Sheets use a frosted drawable, not the AGSL renderer: no backdrop recording, no GPU offscreen cost, and Dialog windows cannot sample the window below them anyway. Dialog depth comes from `FLAG_BLUR_BEHIND`.
- Material's `design_bottom_sheet` usually carries a `MaterialShapeDrawable`, whose colour is not read; it stays native and its content root is styled when it has a known id and a solid colour.

### 3.10 PR F: validation on the S25 Ultra
- See `docs/VALIDATION.md` for what was measured and what is still open, and `docs/HANDOFF_X1_X3.md` for the experimental track.
- The reference phone has no root and no hooking framework, and runs the stock Play Store Spotify, so the module cannot currently be loaded there.
- The resolver gates on version name and code. The pinned base APK SHA-256 prefix is recorded but not enforced at startup.

### 3.11 Consolidation review of PRs B–F
Each item has a test in `ConsolidationReviewTest` that failed before the fix, except the last one.
- Nested mini-player containers (`now_playing_mini_container` around `now_playing_bar_layout`) got one lens each. Now the outermost reported container owns the only lens.
- Chrome that was detached and reattached ignored scroll damage until the next layout pass.
- Restoring wrote a null background tint, which erases a tint the host's own drawable carries.
- A background the host cleared while glass was active came back on restore.
- The mini-player's clip kept the first corner radius after the host reported another, and stayed in place under the video fallback.
- A lens whose backdrop did not fit kept its share of the 16 MiB budget.
- If hooking `Dialog#show` failed, sheets inside Activities were still styled although the surface was reported as off.

---

## 4. Verification Quick Commands

```powershell
# Run full unit test suite + Android Lint + Debug APK build
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug

# Offline DEX verification against both Spotify APKs
python tools\extract_spotify_profile.py "C:\path\to\Spotify_9.1.94.1929.apk"
python tools\extract_spotify_profile.py "C:\path\to\Spotify_9.2.14.2576_base.apk"
```

```bash
tools/lens_probe/run.sh                     # shader compile and frame times on an attached device
python tools/check_profile_targets.py <base.apk> app/src/main/java/io/github/igorcv88/spotenhance/compat/Profile_9_2_14_2576.java
cd tools/perf && python test_analyze_overrun.py
```
