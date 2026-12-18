# Implementar camada de rede

Participante: Pedro Portinha (n.º 28501).

Ferramenta: Codex. Data de início: 2026-12-14.

Transcrição das mensagens visíveis da conversa original, em ordem cronológica. As imagens dos prompts estão anexadas por referência local. Os textos automáticos de identificação de anexos foram substituídos por referências relativas.

## Pedro

vamos fazer issue, cria uma nova branch para não fazer direto na main, depois faz o pr e faz os commits do que fizemos,( tens o projeto aberto no pc é só mexeres)

### Objetivo

Dar aos ecrãs um único ponto de acesso ao servidor do Quiz Arena. Esta issue entrega a camada de rede em `data/`. Os ecrãs de entrada, lobby e jogo ficam nas [#2](https://github.com/kv4044/Cliente-Android-Quiz-Arena/issues/2) e [#3](https://github.com/kv4044/Cliente-Android-Quiz-Arena/issues/3).

### O que implementar

1. Reutilizar o `ServerConfig` para os URLs e o parser JSON com `ignoreUnknownKeys = true`. Criar modelos para pedidos/respostas HTTP e para o envelope WebSocket `{"t":"tipo","d":{...}}`. Separar os modelos por tipo de evento e ignorar tipos desconhecidos.
2. Implementar os pedidos HTTP com OkHttp, fora da thread principal. Enviar `Content-Type: application/json` e tratar respostas HTTP, indisponibilidade de rede e JSON inesperado.
   | **Pedido**                         | **Utilização**                                                                               |
   | ---------------------------------- | -------------------------------------------------------------------------------------------- |
   | `GET /api/levels`                  | Carregar os níveis públicos para o ecrã inicial                                              |
   | `POST /api/sessions`               | Criar sessão de teste enviando `level_id` e, quando fornecido, o código de criação em `code` |
   | `GET /api/sessions/{code}`         | Consultar o estado da sala                                                                   |
   | `POST /api/sessions/{code}/start`  | Iniciar a partida                                                                            |
   | `GET /api/sessions/{code}/results` | Recuperar a classificação final se a ligação cair no fecho                                   |
3. Abrir **um WebSocket por sessão** em `/ws/player?code={CODE}`. Enviar `join` com `name` logo que o socket abre. Distinguir o código da sala, usado no URL, do código opcional de criação, usado no pedido HTTP.
4. Expor estado da ligação e eventos por Flows. Entregar `state`, `lobby`, `player_left`, `round_start`, `answer_ack`, `answer_count`, `circuit_score`, `round_end`, `game_over` e `error` aos consumidores. Disponibilizar o envio de `answer`, `progress` e `circuit_result` pelo mesmo socket. A lógica de submissão fica nas Todo[Pedro — fluxo de rondas e escolha múltipla #3](https://github.com/kv4044/Cliente-Android-Quiz-Arena/issues/3) e Todo[Kaiky — regras e protocolo do circuito #5](https://github.com/kv4044/Cliente-Android-Quiz-Arena/issues/5).
5. Expor erros que os ecrãs consigam apresentar em português. Mapear 403 de criação para «Código de criação inválido» e fecho WebSocket 4004 para «Sala inexistente». Um evento `error` não deve fechar o socket. Ao sair voluntariamente, fechar com 1000 e cancelar o trabalho associado. Evitar tentativas de ligação infinitas e dados sensíveis nos logs.

### Como validar

- Criar uma sala de teste a partir de um nível público, entrar com dois jogadores e confirmar que os dois recebem o lobby. Arrancar a partida e confirmar que chega `round_start`.

  Confirmar que um código de sala inexistente e um código de criação inválido produzem erros distintos. Confirmar que sair e voltar a entrar não deixa duas ligações abertas.

  Confirmar que um campo JSON extra e um tipo de evento desconhecido não interrompem a leitura dos eventos seguintes.


## Codex — atualização de progresso

Vou verificar o repositório e o protocolo do servidor, criar uma branch e implementar a camada de rede. Depois valido o que for possível no ambiente e abro o PR.

## Codex — atualização de progresso

Confirmei o formato dos níveis públicos e o HTTP 403 na criação sem código válido. Vou testar o fluxo com dois jogadores num servidor local e verificar separadamente como o servidor real responde a uma sala inexistente.

## Codex — atualização de progresso

A camada de rede está implementada. O servidor real devolveu HTTP 403 já na negociação WebSocket para a sala inexistente que testei, pelo que tratei também esse caso. Os testes locais cobrem o fecho 4004, a reentrada e a receção do lobby e de `round_start` por dois clientes.

## Codex — resposta

Implementei a camada de rede da [issue #1](https://github.com/kv4044/Cliente-Android-Quiz-Arena/issues/1) em `data/`. O `QuizArenaClient` concentra os cinco pedidos HTTP e gere um WebSocket por sessão, com estado e eventos por Flows, submissões pelo mesmo socket e erros em português.

Publiquei dois commits na nova branch `feat/pedro-comunicacao` e abri o [PR #9 para `main`](https://github.com/kv4044/Cliente-Android-Quiz-Arena/pull/9).

O build e o lint passaram localmente e o check do GitHub ficou verde. Os três testes passaram via JUnit direto, após o executor do Gradle no Windows falhar ao carregar a classe de testes. Os testes cobrem dois jogadores a receber o lobby e `round_start`, reentrada e tolerância a campos e eventos desconhecidos.

No servidor do docente, confirmei os níveis públicos e as respostas para criação inválida e sala inexistente. Falta validar uma partida completa nesse servidor, que exige um código de criação válido.

## Pedro

faz um pr mais completo e detalhado


## Codex — atualização de progresso

Vou atualizar a descrição do PR #9 com o contrato da camada de rede, a forma de a integrar nos ecrãs e os resultados da validação local e no servidor do docente.

## Codex — resposta

Atualizei a descrição do [PR #9](https://github.com/kv4044/Cliente-Android-Quiz-Arena/pull/9), ligado à issue #1. Acrescentei uma tabela com os cinco endpoints HTTP, instruções para integrar o WebSocket nos ecrãs e detalhes sobre eventos, submissões, erros e reentrada.

A checklist regista o build, o lint, o check do GitHub e os três testes locais. A validação de uma partida completa no servidor do docente continua pendente porque exige um código de criação válido.

## Pedro

![Captura de ecrã anexada ao pedido](anexos/codex-clipboard-d0b86c2b-8efc-479d-bf09-36754e7b1b9d.png)

![Captura de ecrã anexada ao pedido](anexos/codex-clipboard-c7062e98-27c9-4905-ad32-02a0d1cc30b9.png)

## Codex — atualização de progresso

Vou aplicar as duas correções indicadas na revisão do PR #9 e acrescentar testes para os formatos observados no servidor.

## Codex — resposta

Corrigi os dois pontos da revisão no [PR #9](https://github.com/kv4044/Cliente-Android-Quiz-Arena/pull/9) e publiquei o commit `94779e7`.

- `startSession` aceita a resposta com `status: "running"` e sem o campo `ok`.
- `round_start` aceita `time_s` inteiro ou decimal, incluindo o `20.0` observado no servidor.

O build, o lint e os três testes locais passaram. Atualizei a descrição do PR com a validação feita pelo Kaiky. Falta repetir o teste no servidor do docente com a versão Android corrigida.

## Pedro

faz o teste no servidor com a versão corrigida


## Codex — atualização de progresso

Vou verificar se a revisão disponibiliza uma sala de teste ou um meio autorizado de a criar. Depois tento reproduzir o arranque com a versão corrigida.

## Codex — resposta

O servidor do docente está acessível e devolveu os níveis públicos, mas recusou a criação da sala sem um código válido (HTTP 403). A revisão do PR não inclui uma sala disponível para repetir o teste.

Podes disponibilizar uma sala de teste em estado de lobby que eu tenha autorização para iniciar? Basta o **código da sala**. Com ele, posso ligar dois clientes da versão corrigida, iniciar a partida e confirmar que ambos recebem e descodificam `round_start`.

## Pedro

tá feito, no android studio fecha o branch e atualiza a main


![Captura de ecrã anexada ao pedido](anexos/codex-clipboard-0abda191-a257-4ea8-96bb-ee6f92799c3e.png)

## Codex — atualização de progresso

Vou atualizar a `main` no checkout que o Android Studio tem aberto e confirmar que os commits do PR estão integrados antes de apagar a branch local.

## Codex — resposta

O checkout do Android Studio ficou na `main`, sincronizada com `origin/main` no commit `f48751b` do PR #9. Apaguei a branch local `feat/pedro-comunicacao` depois de confirmar que estava integrada. O checkout está limpo.
