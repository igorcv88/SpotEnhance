# SpotEnhance — Allowlist Estrita de Hooks Cosméticos

O **SpotEnhance** é um módulo LSPosed **estético** para o cliente oficial `com.spotify.music`. A única exceção não cosmética é o Mix com faixa local (seção 4), desligada por padrão.

## 1. Regras Globais de Escopo e Processo

1. **Pacote único:** `com.spotify.music` declarado em `res/values/arrays.xml` (`xposed_scope`).
2. **Processo único:** apenas o processo principal de UI (`processName.equals("com.spotify.music")`). Processos auxiliares (`:service`, `:crash`, etc.) são ignorados imediatamente antes de qualquer hook.
3. **Zero rede:** o APK do módulo não declara `android.permission.INTERNET` nem realiza conexões HTTP/socket dentro do processo hospedeiro.
4. **Fail-closed por versão:** versões do Spotify sem perfil estático verificado em `TargetResolver` não registram nenhum hook de superfície, mantendo 100% da UI original.
5. **Kill switches e restauração:** cada superfície possui kill switch individual além da chave geral; qualquer exceção restaura o estado original via `OriginalStateStore` e registra fallback sanitizado em `FeatureHealth`.

## 2. Superfícies e Alvos Permitidos (`CosmeticHookAllowlist`)

| Superfície | Alvos Permitidos | Natureza da Intervenção |
|---|---|---|
| **Bootstrap / Ciclo de Vida** | `android.app.Application#attach(Context)`, `ActivityLifecycleCallbacks` (`SpotifyMainActivity`, `NowPlayingActivity`) | Inicialização única, rastreamento de janela/ciclo de vida e imersão reversível via `WindowInsetsController`. |
| **Bottom Navigation Chrome (PR B)** | `com.spotify.mainlayout.ui.view.gradient.MainLayoutGradientView`, container de `id/navigation_bar` / `id/navigation_bar_wrapper` | Separação do scrim de legibilidade nativo e composição de lente AGSL sobre `RenderNode` local sem ocultar ou reordenar abas (preserva `Create`, `Premium`, `Home`, `Search`, `Library`). |
| **Mini-Player Bar (PR B)** | `com.spotify.mainlayout.ui.view.containers.MainLayoutContentContainerView`, `id/now_playing_bar_layout`, `id/now_playing_mini_container`, `id/now_playing_view_container` | Substituição reversível do fundo sólido por superfície óptica refrativa com preservação integral de botões, carrossel, barra de progresso, acessibilidade e fallback quando `VideoSurfaceView` estiver visível. |
| **Expanded Now Playing & Transições Visuais (PR C)** | `com.spotify.nowplaying.uiusecases.overlay.OverlayHidingGradientBackgroundView`, `com.spotify.nowplaying.scroll.view.PeekScrollView`, `com.spotify.betamax.player.VideoSurfaceView` (leitura de presença), `android.widget.ImageView#setImageDrawable` em `id/music_container` / `id/cover_art_container`, e `afterHookedMethod` **somente-leitura** em `AutoValue_PlayerState$Builder#build()` | Imersão por `WindowInsets`, capa de borda a borda desenhada a partir do `Bitmap` já entregue pelo host, sobre um desfoque das cores dela, com placas de vidro atrás dos controles; para arquivos locais, a capa em tamanho original é lida do próprio arquivo; fusão entre capas (180–320 ms na troca manual, cerca de 5 s e a etiqueta "AutoMix" enquanto `id/mixing_gradient_view` está visível ou toca uma transição do módulo), respeitando animator scale. As capas e a animação de mix do Spotify só deixam de ser desenhadas (`transitionAlpha`) e voltam ao sair; vídeo/Canvas mantém o player nativo. Não registra hooks. |

O menu lateral, o menu "Create" e os modais também não registram hooks novos: a página de baixo é desfocada pelo próprio módulo (`RenderEffect`) e o fundo escuro do painel fica translúcido enquanto ele está aberto.

Cabeçalhos de página (PR D, superfície `header`) não registram hooks: são localizados por id de recurso na árvore de Views da `SpotifyMainActivity` e só têm o fundo substituído.

Sheets, fila e letras (PR E, superfícies `sheet` e `lyrics`) registram um único hook pós-execução em `android.app.Dialog#show`, que só lê a janela do diálogo e substitui fundos identificados por id. Nada é alterado em toque, foco, IME ou acessibilidade.

## 3. Domínios Terminantemente Proibidos (Hard-Blocked)

`CosmeticHookAllowlist` bloqueia em código (com verificação por testes unitários) qualquer tentativa de registro sobre:

- **Autenticação, Conta e Integridade:** `auth`, `login`, `oauth`, `token`, `credential`, `integrity`, `attestation`, `rootchecker`.
- **Plano, Entitlement e Anúncios:** `entitlement`, `productstate`, `premium`, `subscription`, `adsmode`, `ads`.
- **Rede, Transporte e RPC Interno:** `okhttp`, `retrofit`, `http`, `socket`, `cosmos`, `esperanto`, `spclient`.
- **DRM, Criptografia e Cache Protegido:** `drm`, `widevine`, `mediadrm`, `cipher`, `crypto`, `offlinecache`.
- **Áudio, Decodificação, Fila e Controle de Reprodução:** `exoplayer`, `media3.exoplayer`, `audiotrack`, `decoder`, `automix`, `playlistmixing`, comandos de seek/skip/play/pause ou mutação de argumentos/retorno de `PlayerState`.

## 4. Exceção: Mix com faixa local (`MixHookAllowlist`)

Decisão do usuário em 2026-12-31: hooks no Mix são permitidos **somente para pares que contêm uma faixa local**. Pares só de catálogo ficam como o Spotify os entrega. Os alvos ficam em uma lista separada, por descritor exato, e a lista cosmética continua bloqueando `automix` e `playlistmixing`.

| Alvo (9.2.14.2576) | Acesso | Uso |
|---|---|---|
| `AutoValue_PlayerState$Builder#build()` | somente leitura | Saber se a última faixa tocada fora da prévia é `spotify:local:` e registrar o estado após a prévia. |
| `p.dd8#d0(SignalRequest, …)` | altera o argumento do sinal `automix-preview`; qualquer outro sinal passa intacto | Teste: trocar a segunda faixa da prévia por essa faixa local. Par que já contém faixa local não é trocado. |
| `p.dd8#p(GetComputedTransitionsRequest, …)` | completa a resposta só quando o par tem faixa local e a duração veio zerada | Dar ao editor um trecho inicial (4 compassos no BPM conhecido, ou 8 s). Registra até 40 mensagens por execução. |
| `p.km40#d(uri, tipo)` | substitui o resultado vazio só para URI `spotify:local:` e só para duração, identidade, tempo/tom, capa, batidas e forma de onda | Informar duração, título e artista que já estão na URI; BPM, tom, batidas e forma de onda calculados no telefone a partir do arquivo, ou, nas cópias do "Adjust library" ligadas a uma faixa do catálogo, o BPM e o tom que o próprio Spotify informa para essa faixa; capa como desconhecida; os demais dados ausentes são apenas registrados. Vale em qualquer tela que peça esse dado para uma faixa local. |
| `p.ol40#accept` (leitor da mesma resposta) | somente leitura | A leitura acontece na "Core Thread", a única do núcleo do Spotify, que nunca pode esperar. Enquanto a análise de uma faixa local não termina, a resposta sai na hora como desconhecida; depois a mesma mensagem é entregue de novo ao mesmo leitor, sem alteração. |
| `p.enh0#<init>` (item de playlist) | troca o mapa de metadados só quando o item é `spotify:local:` ou tem uma transição nossa guardada no telefone | Remover `not-mixable` e `not-mixable.reason`, para o editor abrir no par; mostrar a transição guardada (`automix.auto_transition_recipe`); liberar o botão de salvar quando o item local vem primeiro (permissão `set-transition`, que a playlist não dá a arquivos locais; o salvamento segue desviado para o telefone). |
| `p.pl40#<init>` | somente leitura | Obter o cliente do próprio Spotify para pedir antes as batidas e a onda da música do catálogo que forma par com um arquivo local (os mesmos dados que o editor pede em seguida). |
| `p.xkl1#Q(item, item, …)` (verificação do salvamento) | responde "concluído" só quando o item tem uma transição nossa guardada no telefone | O Spotify espera até 5 s para a transição aparecer na playlist oficial; a nossa nunca aparece lá. |
| `NativeCoroutineTransport$callStream$1#invokeSuspend`, `…$callback$1#send` | somente leitura | Lembrar a última mensagem do fluxo de playlists (`PlaylistDataService/Subscribe`) e reentregá-la, sem alteração, depois de guardar uma transição nossa, para a tela aberta mostrar o que foi salvo. |
| `NativeTransport#callStream` | acrescenta ao fluxo de playlists uma segunda fonte que repete a última mensagem; outros fluxos ficam intactos | O mesmo, no outro transporte do Spotify. |
| `RetrofitMaker#<init>` | somente leitura | Obter a fábrica de serviços do Spotify. Só a pedido da tela "Adjust library" do próprio módulo (remetente verificado pelo Android), busca faixas com a pesquisa do Spotify e baixa a capa da faixa que o usuário escolheu. A mesma pesquisa religa as cópias dessa tela à faixa escolhida, pelo nome, artista e álbum exatos. |
| `p.lf30#<init>` | somente leitura | Obter o canal de comandos do player. Só em playlists com Mix e quando a faixa atual e a próxima formam um par com faixa local, o módulo toca a transição guardada ou, sem uma, a automática. A automática é pedida ao próprio Spotify (`Automix/GetComputedTransitions`, a mesma consulta do editor) e alinhada às batidas das duas faixas. Para tocá-la, envia `ContextPlayer/Signal` (`automix-preview`, o mesmo comando do editor) pouco antes da transição e `ContextPlayer/Play` com a mesma playlist logo depois dela. Nada é gravado na playlist oficial. |
| `p.yto#d(PlayRequest)`, `p.dd8#M(PlayRequest, …)` | somente leitura | Registrar como uma playlist é entregue ao player, para aplicar transições com faixa local na reprodução normal. |
| `p.p6j0#k(Throwable)` | somente leitura | Registrar o motivo quando o editor mostra a tela de erro. |
| `p.orh0#v(playlist, item, sinal, …)` | responde no lugar do Spotify só para `set-transition` de um par com faixa local | Guardar a transição no telefone (arquivo privado do Spotify) em vez de gravar na playlist oficial; se não der para guardar, responder com falha. |

A proteção do salvamento é instalada antes do desbloqueio; se qualquer hook falhar, todos são removidos. Limite conhecido: remover uma transição pelo item de catálogo vizinho não cita a faixa local e não é bloqueado.

O teste (`mixLocalProbe`, desligado por padrão) é temporário. Um par só de catálogo só é alterado na prévia, e apenas se a última faixa tocada for local: a troca vale para a mensagem de prévia, nunca para o modelo do editor. Ligado, ele registra no log do LSPosed a URI da faixa em reprodução e dos itens locais, que contém artista, álbum e título.
