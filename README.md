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
4. Pela linha de comandos: `./gradlew assembleDebug lintDebug` (Windows: `.\gradlew.bat assembleDebug lintDebug`).

O caminho local do SDK fica em `local.properties`, excluído do Git. O Gradle Wrapper é versionado.

## Estado da implementação

A app permite entrar numa sala ou criar uma sala de teste a partir de um nível público. No lobby, os jogadores podem partilhar o código e acompanhar a lista de participantes. O criador pode iniciar a partida e a app apresenta a ronda quando recebe `round_start`.

A camada `data/` fornece os pedidos HTTP e a ligação WebSocket em `QuizArenaClient`. A entrada, o lobby e a partida reutilizam essa instância. A app recolhe `session.events` antes de chamar `session.connect` e chama `session.leave` ao sair da sala.

A partida apresenta rondas de escolha múltipla e de circuito de energia pela ordem recebida do servidor. O cliente mostra a correção e a classificação em `round_end` e o pódio em `game_over`. Se a ligação cair durante a partida, consulta o endpoint de resultados para recuperar o pódio quando a partida estiver terminada.

## Arquitetura acordada

- `data/`: configuração, modelos JSON, cliente HTTP e um único WebSocket por sessão (Pedro).
- `ui/session/`: entrada e lobby (Pedro).
- `ui/game/`: estado da partida, perguntas, espera e resultados (Pedro).
- `ui/circuit/`: Canvas, sensores e lógica do circuito (Kaiky).
- O circuito recebe o desafio e produz progresso/resultado através de callbacks; não cria um segundo socket.
- Rede fora da thread principal, com corrotinas e Flows. O servidor controla tempo, validação e pontuação.
- Não assumir uma ordem fixa dos tipos de ronda. Ignorar eventos de outras rondas e campos/eventos desconhecidos.

## Compatibilidade e permissões

`minSdk = 26` (Android 8.0) é a escolha inicial para limitar a complexidade de compatibilidade e suportar equipamentos Android relativamente antigos. Os dois elementos devem confirmar que os seus dispositivos cumprem este requisito antes de o consolidar.

Única permissão: `INTERNET`, necessária para HTTP e WebSocket, sem pedido em tempo de execução. O acelerómetro não exige permissão e é declarado como hardware obrigatório. Não são pedidas permissões de câmara, microfone, contactos ou armazenamento.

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

Guardar as conversas integrais de cada elemento em `historico-ia/`, conforme o enunciado. A pasta contém instruções; os registos integrais ainda têm de ser exportados pelos participantes, incluindo esta conversa.
