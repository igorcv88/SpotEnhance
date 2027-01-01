# SpotEnhance

Módulo LSPosed independente e **exclusivamente visual** (AGSL `RuntimeShader` + `RenderNode` em GPU) para o Spotify oficial (`com.spotify.music`) no Android 13+ (alvo primário: Galaxy S25 Ultra `SM-S938B`, Android 17 / One UI 9, 120 Hz).

> **Aviso:** SpotEnhance é um projeto independente e não possui qualquer afiliação, endosso ou vínculo com a Spotify AB. O módulo não altera reprodução, áudio, autenticação, plano, anúncios, rede ou DRM, e não solicita a permissão `INTERNET`.

## Perfis Fail-Closed Verificados

- `9.1.94.1929` (`versionCode = 147600575`)
- `9.2.14.2576` (`versionCode = 150226544`)

Versões desconhecidas falham fechadas (`UnsupportedProfile`) sem registrar hooks, preservando 100% da interface nativa.

## Documentação Técnica

- [Ledger de Proveniência e Licenças (`GPL-3.0-only`)](docs/PROVENANCE_LEDGER.md)
- [Allowlist Estrita de Hooks Cosméticos](docs/HOOK_ALLOWLIST.md)
- [Inventário Estático dos APKs Verificados](docs/INVENTORY_APK.md)

## Build e Verificação Local

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```
