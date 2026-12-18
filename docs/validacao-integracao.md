# Validação de integração — issue #6

Base de integração: PRs #9, #10, #11, #12 e #13, relativos às issues #1 a #5, integrados na `main`.

## Cenários

| Cenário | Cobertura automática existente | Verificação em telemóveis |
| --- | --- | --- |
| Criar e entrar | Dois clientes recebem o lobby e o início de ronda; mensagens de erro HTTP | Criar sala num telemóvel e entrar pelo código no outro. Confirmar jogadores e botão de início exclusivo do criador. |
| Partida completa | Fluxo de escolha múltipla, circuito, fim de ronda e pódio com servidor simulado | Jogar ambos os tipos de ronda até ao pódio e comparar a classificação dos dois clientes com a do servidor. |
| Escolha múltipla | Envio único, confirmação, rejeição e correção após o fim da ronda | Tocar repetidamente numa opção e confirmar um único envio e a revelação da correção após o fim. |
| Circuito | Ordem dos nós, permanência ininterrupta, conclusão única, expiração e envio periódico a 12,5 Hz | Validar os nós usando inclinação real; sair de um nó antes do tempo, tentar a meta cedo, concluir uma única vez e expirar com progresso parcial. Medir a cadência de envio. |
| Falhas e saída | Erros HTTP, sala rejeitada ou terminada, perda de ligação e recuperação do pódio | Tentar sala inexistente, cheia e finalizada, e código de criação inválido. Desligar a rede perto do fim e recuperar os resultados após a reconexão. |
| Transições | Descarte de eventos antigos, fecho do socket e fim do envio de progresso | Sair durante um circuito ou voltar ao início após o pódio. Confirmar o fecho da sessão e a libertação do sensor. |

Todos os cenários em telemóveis estão pendentes. Não foram detetados dispositivos ligados por ADB na estação utilizada para esta integração.

| Dispositivo | Android/API | Acelerómetro | Resultado |
| --- | --- | --- | --- |
| Pedro | Por preencher | Por confirmar | Pendente |
| Kaiky | Por preencher | Por confirmar | Pendente |

Registar a data, modelo do dispositivo, sala, passos executados e resultado de cada teste. Se surgir uma falha, registar na issue correspondente os passos de reprodução, o resultado observado e o esperado.

## Revisão de entrega

- [x] As cinco funcionalidades foram integradas na `main`.
- [x] README com equipa, arquitetura, comunicação, circuito, funcionalidades, limitações, SDK e permissões.
- [x] Revisão do código: interface nativa Compose, sem WebView; textos recebidos são apresentados com `Text`; manifesto declara apenas `INTERNET` e exige acelerómetro. Pesquisa de padrões de credenciais no código e configuração sem ocorrências. O código de criação é introduzido pelo utilizador.
- [ ] Sincronizar um clone limpo no Android Studio.
- [x] Executar `assembleDebug`, `lintDebug` e `testDebugUnitTest` num clone limpo e registar o resultado.
- [ ] Executar e registar os testes nos dois telemóveis, incluindo compatibilidade com Android 8.0 ou superior.
- [ ] Confirmar os históricos integrais individuais de Pedro e Kaiky em `historico-ia/`. As seis conversas disponíveis de Pedro, incluindo o planeamento inicial, foram exportadas; os dois registos existentes de Kaiky foram preservados e aguardam confirmação de cobertura individual.
- [ ] Obter a revisão do colega e confirmar a versão final no repositório partilhado.

## Resultado automático — 18/12/2026

Clone limpo da base de integração `cd0b345`, em Windows, JDK 21 e Android SDK 37.0. Comando `gradlew.bat --offline assembleDebug lintDebug testDebugUnitTest` concluído com sucesso.

| Validação | Resultado |
| --- | --- |
| `assembleDebug` | APK debug gerado |
| `lintDebug` | 0 erros, 8 avisos e 1 sugestão |
| `testDebugUnitTest` | 15 testes aprovados, 0 falhas e 0 ignorados (3 rede, 4 circuito, 8 sessão) |
| GitHub Actions do PR #14 | Build, lint e testes aprovados |

Os avisos de lint referem-se a quatro dependências com versões mais recentes, orientação fixa, regras de backup e ausência de ícone explícito. A sugestão pede a especialização do estado Compose de um inteiro. A orientação constitui um ponto para verificar em dispositivos Android 16 ou superiores.
