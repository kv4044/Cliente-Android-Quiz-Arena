# Quiz Arena para Android

Projeto de Programação Mobile do IPT. Cliente nativo em Kotlin e Jetpack Compose para o servidor Quiz Arena do docente.

## Equipa

| Elemento | GitHub | Responsabilidade principal |
| --- | --- | --- |
| Pedro Portinha Nº 28501  | @pportinha | Comunicação, sessões e escolha múltipla |
| Kaiky Ferreira Nº 28502 | @kv4044 | Circuito de energia e acelerómetro |

Integração, revisão, testes e entrega são responsabilidade dos dois.

## Abrir e executar

1. Abrir esta pasta no Android Studio compatível com Android Gradle Plugin 9.2.
2. Usar JDK 21 para o Gradle e instalar Android SDK Platform 37 e Build Tools 36.0.0 pelo SDK Manager.
3. Sincronizar o Gradle e executar o módulo `app`.
4. Pela linha de comandos: `./gradlew assembleDebug lintDebug testDebugUnitTest` (Windows: `.\gradlew.bat assembleDebug lintDebug testDebugUnitTest`).

O caminho local do SDK fica em `local.properties`, excluído do Git. O Gradle Wrapper é versionado.

## Funcionalidades e limitações

A app permite entrar numa sala ou criar uma sala de teste a partir de um nível público. No lobby, os jogadores podem partilhar o código e acompanhar a lista de participantes. O criador pode iniciar a partida e a app apresenta a ronda quando recebe `round_start`.

A camada `data/` fornece os pedidos HTTP e a ligação WebSocket em `QuizArenaClient`. A entrada, o lobby e a partida reutilizam essa instância. A app recolhe `session.events` antes de chamar `session.connect` e chama `session.leave` ao sair da sala.

A partida apresenta rondas de escolha múltipla, verdadeiro ou falso e circuito de energia pela ordem recebida do servidor. As perguntas podem incluir imagens ou vídeos, carregados através de Coil e Media3, respetivamente. O cliente mostra a correção e a classificação em `round_end` e o pódio em `game_over`. Se a ligação cair durante a partida, consulta o endpoint de resultados para recuperar o pódio quando a partida estiver terminada.

O circuito usa o acelerómetro para mover uma esfera numa arena desenhada em Canvas. É necessário ativar os nós pela ordem indicada, permanecendo dentro de cada alvo pelo tempo definido no desafio, e chegar à meta. O progresso é enviado aproximadamente a cada 80 ms (12,5 Hz), incluindo quando a esfera está parada. A pontuação, inclusive a parcial, é calculada pelo servidor. O sensor é libertado quando a arena deixa de estar ativa ou a app perde o estado de retomada.

A app depende da disponibilidade do servidor e de uma ligação à rede. Uma quebra de ligação durante a partida permite recuperar os resultados finais quando estiverem disponíveis, mas não retomar a ronda em curso. Tipos de desafio desconhecidos ou parâmetros de circuito inválidos são apresentados como não suportados. Existe uma demonstração local do circuito acessível no ecrã inicial.

## Comunicação e estados do jogo

| Operação | Protocolo |
| --- | --- |
| Obter níveis públicos | `GET /api/levels` |
| Criar sala | `POST /api/sessions` |
| Consultar sala | `GET /api/sessions/{code}` |
| Iniciar partida | `POST /api/sessions/{code}/start` |
| Recuperar resultados | `GET /api/sessions/{code}/results` |
| Entrar e jogar | `WS /ws/player?code={code}` |

O WebSocket envia `join`, `answer`, `progress` e `circuit_result`. O `SessionViewModel` gere a entrada, a criação de sala, o lobby e a partida. A entrada é confirmada pelos eventos de jogadores do servidor. Só o criador pode iniciar a partida através da aplicação. O estado da ronda mantém o índice da ronda ativa, bloqueia novas respostas após a submissão e descarta eventos identificados como pertencentes a rondas anteriores. A saída fecha a ligação e repõe o ecrã inicial.

O [registo de validação da integração](docs/validacao-integracao.md) acompanha os cenários da issue #6 e a verificação de entrega.

## Arquitetura acordada

- `data/`: configuração, modelos JSON, cliente HTTP e um único WebSocket por sessão (Pedro).
- `ui/session/`: entrada e lobby (Pedro).
- `ui/game/`: estado da partida, perguntas, espera e resultados (Pedro).
- `ui/circuit/`: Canvas, sensores e lógica do circuito (Kaiky).
- O circuito recebe o desafio e produz progresso/resultado através de callbacks; não cria um segundo socket.
- Rede fora da thread principal, com corrotinas e Flows. O servidor controla tempo, validação e pontuação.
- Não assumir uma ordem fixa dos tipos de ronda. Ignorar eventos de outras rondas e campos/eventos desconhecidos.

## Compatibilidade e permissões

`minSdk = 26` (Android 8.0) limita a complexidade de compatibilidade e permite utilizar equipamentos Android relativamente antigos. O projeto compila com `compileSdk = 37` e `targetSdk = 37`. A compatibilidade dos telemóveis reais ainda deverá ser registada na validação de integração.

As permissões `INTERNET` (HTTP, WebSocket e carregamento de multimédia) e `ACCESS_NETWORK_STATE` (estado da ligação utilizado pelas bibliotecas de multimédia) são normais e não exigem pedido em tempo de execução. O AndroidX também gera uma permissão interna de assinatura para proteger os recetores dinâmicos da app. O acelerómetro não exige permissão e é declarado como hardware obrigatório. Não são pedidas permissões de câmara, microfone, contactos ou armazenamento.

O servidor do enunciado usa HTTP e WS. O tráfego sem TLS está autorizado apenas para `quiz-arena.pmonteiro.ovh` através de `network_security_config.xml`.

## Trabalho em branches

1. Partir da `main` atualizada depois de integrado o PR da base.
2. Criar uma branch por issue: `feat/pedro-<tarefa>` ou `feat/kaiky-<tarefa>`.
3. Fazer commits pequenos e publicar a branch com `git push -u origin <branch>`.
4. Abrir pull request para `main`, referenciar a issue com `Closes #N` e pedir revisão ao colega.
5. Integrar depois de compilar e validar a alteração. Apagar a branch concluída.

As branches iniciais `feat/pedro-sessoes` e `feat/kaiky-circuito` partem da base do projeto. Antes de começar, atualizar com `git merge origin/main` após a integração do PR inicial.

Esta é uma convenção de equipa; proteção obrigatória da `main` depende das definições e permissões do GitHub.

## Histórico de IA

As conversas de utilização de IA disponíveis estão reunidas no [histórico do projeto](historico-ia/README.md), incluindo o planeamento inicial e o trabalho nas issues #1 a #6. Cada participante deve confirmar a cobertura das suas conversas individuais e acrescentar eventuais registos em falta e interações posteriores.
