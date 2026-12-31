# SpotEnhance — Ledger de Proveniência e Licenciamento

Este documento registra formalmente a origem, revisão exata, licença e escopo de cada componente ou conceito utilizado no **SpotEnhance**, bem como as exclusões explícitas auditadas.

## 1. Licença da Combinação

O repositório e o APK compilado do **SpotEnhance** são distribuídos sob **GNU General Public License v3.0 only (`GPL-3.0-only`)** (`LICENSE`), acompanhados de `NOTICE` e textos integrais das licenças permissivas compatíveis em `LICENSES/`.

Motivo: a arquitetura de gravação local em par de `RenderNode` (`blurNode` + `clipNode`) e o modelo óptico em passagem única AGSL adaptam padrões de `InstaEclipse` (`GPL-3.0-only`, derivado de `WaEnhancerX` `GPL-3.0`, `Kyant0/AndroidLiquidGlass` `Apache-2.0` e `compose-miuix-ui/miuix` `Apache-2.0`).

Identidade própria: pacote `io.github.igorcv88.spotenhance`, nome **SpotEnhance** e ícone vetorial neutro próprio (prisma/lente), sem uso de marca, logotipo, paleta institucional ou recursos do Spotify.

## 2. Matriz de Doadores e Revisões Auditadas

| Projeto | Revisão Auditada | Licença | O que foi aproveitado / adaptado | O que foi explicitamente excluído |
|---|---|---|---|---|
| **InstaEclipse** (`igorcv88/InstaEclipse`) | `0b27f99c0b62ebacda2ac337cce91acc6175665f` | `GPL-3.0-only` | Padrão de `RenderNode` duplo (blur + clip com margem óptica), SDF de caixa arredondada com 4 raios, deslocamento normal suave livre de dobras e reflexo rasante guiado pelo backdrop vivo; atribuições `WaEnhancerX` (`GPL-3.0`), `Kyant0` (`Apache-2.0`) e `miuix` (`Apache-2.0`) preservadas em `NOTICE`. | Hooks específicos do Instagram, manipulação de `TextureView` de vídeo (`getEnforceTextureView`), patcher LSPatch/Shizuku e dependências de rede/mapas. |
| **OneUILiquidGlass** (`igorcv88/OneUILiquidGlass`) | `0ee1e7e8d5dfa073ee65bc7b27beb9f8f9faa237` | `MIT` | Matemática comparativa de refração de chanfro (`Snell` / parabólica de `LiquidGlassShader.REFRACT_SOURCE`), contabilidade de CPU na main thread por intervalo externo único por frame (`FrameAccount` / `Perf` com seções `Trace`), e `ContentProvider` read-only autenticado por UID (`ConfigTransport`). | `sfhook` / injeção nativa em SurfaceFlinger, captura global de tela, permissões privilegiadas e pontes proprietárias de `SystemUI`. |
| **SpotiTheme** (`Nerver-zip/SpotiTheme`) | `4bf28f61edb56a396d1a97e3b23651dd12d20c5b` | `MIT` | Arquitetura de perfil exato fail-closed por `versionName` + `versionCode`, resolução tipada `MethodTarget` / `FieldTarget`, e mapeamento dos alvos visuais (`MainLayoutContentContainerView`, `MainLayoutGradientView`, `OverlayHidingGradientBackgroundView`, `VideoSurfaceView`, e observação somente-leitura de `PlayerState`). | Download de capas via `HttpURLConnection`, instalador LSPatch e hooks amplos de substituição de cores Compose/temas estáticos. |
| **wamako/Plus** (`wamako/Plus`) | `bb2ec1e3c40dfc5764a847c6b482e22a3e31ae86` | `MIT` na raiz | Referência estática de IDs de recursos de UI (`now_playing_bar_layout`, `now_playing_container`, `peek_scroll_container`) e conceitos de época/geração para cancelamento e restauração limpa. | Captura de backdrop em software/CPU (`GlassBackdrop`), `PlayerHook` (controle de reprodução), filtragem de abas `CREATE`/`PREMIUM`, players paralelos de vídeo e runtime de extensões JS. |
| **ReVancedXposed Spotify** (`TigerSpirit217/ReVancedXposed_Spotify`) | `ec2cca8eb1ded0a6c2b75807f761d47dbc40d0e1` | `GPL-3.0` | Apenas referência conceitual de raios geométricos localizados; nenhum código copiado. | Todo o módulo, hooks globais de `Paint`/`Resources`/`Color` e qualquer alteração funcional/entitlement. |
| **SpotifyStatusBarImmersive** (`dsavdai/SpotifyStatusBarImmersive`) | `8046cb223e7db71901d84cb2a908871ae2ca47c0` | Sem licença declarada | **Nenhum código copiado.** Imersão de barras de sistema reimplementada do zero usando exclusivamente APIs públicas do Android (`WindowInsetsController`, `Window.setDecorFitsSystemWindows`, `OriginalStateStore`). | Remoção heurística de `View` por tamanho/posição e qualquer trecho do código original. |
| **SpotXero / SpotifyPlus preview** | `4dd01f5` / `v0.10-preview-1` | `MIT` histórico | Nenhuma dependência ou código utilizado. | Arquitetura React/JS, API 102 preview experimental e fontes externas. |
