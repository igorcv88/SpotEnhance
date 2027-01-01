# SpotEnhance — Inventário Estático dos APKs Oficiais do Spotify

Inventário extraído offline a partir dos artefatos reais do Spotify para o alvo **Galaxy S25 Ultra (`SM-S938B`, Android 17 / SDK 37, One UI 9 / `90000`, `1440x3120`)**.

## 1. Identidade dos Artefatos Verificados

### 1.1 Build `9.1.94.1929` (APK monolítico de referência)
- **Pacote:** `com.spotify.music`
- **`versionName`:** `9.1.94.1929`
- **`versionCode`:** `147600575`
- **`minSdk` / `targetSdk` / `compileSdk`:** `24` / `37` / `37`
- **Tamanho:** `153.798.178` bytes
- **SHA-256:** `a0a6fbe6b87249bd3de88f16b342cce233f94513d41a0f6f2a06558ba51a9304`
- **Arquivos DEX:** 17 (`classes.dex` .. `classes17.dex`), **106.949** classes totais
- **`Application`:** `com.spotify.music.SpotifyApplication`

### 1.2 Build `9.2.14.2576` (Split APKs instalados no S25 Ultra `SM-S938B`)
- **Pacote:** `com.spotify.music`
- **`versionName`:** `9.2.14.2576`
- **`versionCode`:** `150226544`
- **`minSdk` / `targetSdk` / `compileSdk`:** `24` / `37` / `37`
- **Splits verificados:**
  - `base.apk`: `102.086.568` bytes — SHA-256 `c9afd411b92e51c34d777e89d12e6c08aa05b6d72af529e5e02a3c5587f422bb`
  - `split_config.arm64_v8a.apk`: `33.047.860` bytes — SHA-256 `0199866adb1a92f9a5df88e9956c8d7c56df64e46d1ea2761b3c426ff1e378a8`
  - `split_config.en.apk`: `1.180.057` bytes — SHA-256 `a8095bf426e1085c206a069d8499b5ae5d6900096686e1ea12938c975f278830`
  - `split_config.xxhdpi.apk`: `562.274` bytes — SHA-256 `a2cd9af4db22502252ade96e1f183f6504c45918980a1a24ffcc7005173757a3`
- **Arquivos DEX (`base.apk`):** 14 (`classes.dex` .. `classes14.dex`), **115.711** classes totais
- **`Application`:** `com.spotify.music.SpotifyApplication`

## 2. Comparativo de Símbolos Visuais Mapeados (`Profile_9_1_94_1929` vs `Profile_9_2_14_2576`)

> [!IMPORTANT]
> Os campos ofuscados mudam entre `9.1.86.2432` (`R0` / `Lp/ovm0;`), `9.1.94.1929` (`V0` / `Lp/t1q0;`) e `9.2.14.2576` (`S0` / `Lp/uyw0;`), comprovando por que o `TargetResolver` opera de forma estritamente fail-closed por versão exata.

| Chave Semântica | `9.1.94.1929` (`147600575`) | `9.2.14.2576` (`150226544`) |
|---|---|---|
| `mini.backgroundSet` | `Lcom/spotify/mainlayout/ui/view/containers/MainLayoutContentContainerView;->setBackgroundColor-8_81llA(J)V` | Idêntico |
| `mini.backgroundGet` | `Lcom/spotify/mainlayout/ui/view/containers/MainLayoutContentContainerView;->getBackgroundColor-0d7_KjU()J` | Idêntico |
| `mini.cornerRadiusGet` | `Lcom/spotify/mainlayout/ui/view/containers/MainLayoutContentContainerView;->getCornerRadius-D9Ej5fM()F` | Idêntico |
| `navigation.gradient` | `Lcom/spotify/mainlayout/ui/view/gradient/MainLayoutGradientView;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V` | Idêntico |
| `navigation.bottomColor` | `Lcom/spotify/mainlayout/ui/view/gradient/MainLayoutGradientView;->setBottomColor(Ljava/lang/Integer;)V` | Idêntico |
| `navigation.topColor` | `Lcom/spotify/mainlayout/ui/view/gradient/MainLayoutGradientView;->setTopColor(Ljava/lang/Integer;)V` | Idêntico |
| `player.overlay` | `Lcom/spotify/nowplaying/uiusecases/overlay/OverlayHidingGradientBackgroundView;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V` | Idêntico |
| `player.overlayColor` | `Lcom/spotify/nowplaying/uiusecases/overlay/OverlayHidingGradientBackgroundView;->setColor(I)V` | Idêntico |
| `player.overlayDrawable` (campo) | `OverlayHidingGradientBackgroundView.V0 : GradientDrawable` | `OverlayHidingGradientBackgroundView.S0 : GradientDrawable` |
| `player.videoSurface` | `Lcom/spotify/betamax/player/VideoSurfaceView;->getSurfaceView()Landroid/view/SurfaceView;` | Idêntico |
| `player.videoTexture` | `Lcom/spotify/betamax/player/VideoSurfaceView;->getTextureView()Landroid/view/TextureView;` | Idêntico |
| `player.peekScroll` | `Lcom/spotify/nowplaying/scroll/view/PeekScrollView;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V` | Idêntico |
| `artwork.playerStateBuild` | `Lcom/spotify/player/model/AutoValue_PlayerState$Builder;->build()Lcom/spotify/player/model/PlayerState;` | Idêntico |
| `artwork.currentTrack` | `Lcom/spotify/player/model/PlayerState;->track()Lp/t1q0;` | `Lcom/spotify/player/model/PlayerState;->track()Lp/uyw0;` |
| `artwork.trackPresent` | `Lp/t1q0;->c()Z` | `Lp/uyw0;->c()Z` |
| `artwork.trackValue` | `Lp/t1q0;->b()Ljava/lang/Object;` | `Lp/uyw0;->b()Ljava/lang/Object;` |
| `artwork.trackMetadata` | `Lcom/spotify/player/model/ContextTrack;->metadata()Lp/on70;` | `Lcom/spotify/player/model/ContextTrack;->metadata()Lp/j6c0;` |
| `artwork.trackUri` | `Lcom/spotify/player/model/ContextTrack;->uri()Ljava/lang/String;` | Idêntico |

## 3. IDs de Recursos e Layouts Confirmados (`res/layout/*` e `id/*`)

Presentes em ambos os builds (resolvidos dinamicamente por nome de entrada via `Resources.getResourceEntryName` / `getIdentifier`, nunca por inteiro hardcoded):
- **Navbar / Chrome:** `navigation_bar`, `navigation_bar_wrapper`, `navigation_bar_window_insets_space`, `bottom_gradient`, `bottom_gradient_black_fade`, `bottom_gradient_window_insets`.
- **Mini-player:** `now_playing_bar_layout` (`MotionLayout` em `res/layout/now_playing_bar.xml`), `now_playing_mini_container`, `now_playing_view_container`, `now_playing_container` (`RoundedConstraintLayout` em `res/layout/now_playing_container_bottom_sheet.xml`). Nota: `9.2.14.2576` introduz `layout/now_playing_bar_video_surface`, coberto pela política de detecção de `VideoSurfaceView`.
- **Expanded Now Playing:** `music_container` (`res/layout/square_cover_art_content.xml`), `track_carousel`, `cover_art_container`, `cover_art_view`, `video_surface`, `media_video_surface`, `playback_controls`, `playback_controls_container`, `revised_template_sticky_header`, `revised_template_overlay_footer`, `player_overlay_footer`, `accessory_row`, `peek_scroll_container`.
