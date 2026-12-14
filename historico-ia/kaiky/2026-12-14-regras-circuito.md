# Conversa sobre as regras do Circuito de Energia

## Kaiky

outro PR

Transformar a arena da #4 numa ronda completa de energy_circuit. O componente trata do movimento e do progresso da tentativa. O Pedro liga os callbacks ao fluxo da #3 e ao WebSocket da #1.

O que implementar
Ao receber uma ronda, preparar energy_points, goal e hold_ms (por omissão, 1000 ms). Limpar o progresso anterior e começar pelo primeiro nó. Só adicionar um nó à lista active quando a esfera estiver continuamente dentro do seu raio durante hold_ms. Se sair antes, reiniciar a contagem desse nó. Ignorar os nós fora de ordem.

Depois do último nó, aplicar a mesma regra de permanência na meta. Até a meta ser validada, done deve ficar a false.

Enquanto a ronda estiver ativa, emitir progress a 10–15 Hz, independentemente da cadência de desenho e dos sensores. Incluir round_idx, x e y em [0,1], active como lista ordenada de IDs e done. As leituras brutas do acelerómetro ficam no telemóvel.

Quando a meta for validada, assinalar a conclusão no progresso e enviar de imediato um único circuit_result com round_idx, activated como número inteiro de nós, completed: true e elapsed_ms em milissegundos. Impedir envios repetidos ao permanecer na meta ou quando o ecrã recompõe.

Parar os envios ao concluir, expirar ou sair da ronda. Em caso de expiração sem conclusão, aguardar round_end. O servidor credita os nós já validados e fornece a pontuação. Limpar a tentativa ao receber uma nova ronda.

Como validar

Passar primeiro por um nó fora de ordem e sair cedo de um nó válido. Nenhum destes casos conta como ativação.

Ativar todos os nós, permanecer na meta e confirmar que chega um único resultado com os campos corretos.

Verificar por timestamps ou contagem de mensagens que progress respeita 10–15 Hz durante a ronda. Expirar depois de pelo menos um nó e confirmar que a app apresenta o resultado parcial enviado pelo servidor.

Responsável Kaiky. Dependências #4 para a arena e integração com #1 e #3. Branch feat/kaiky-regras-circuito.

## Codex

Vou verificar o estado da arena, o contrato do servidor e as branches disponíveis para preparar o PR na `feat/kaiky-regras-circuito`.

## Codex

A arena da #4 já está na cópia local. Vou usar a skill de documentos para confirmar no enunciado o formato da ronda e das mensagens que o Pedro vai ligar ao WebSocket.

## Codex

O PR #10 já foi integrado, e a `main` inclui os modelos de mensagens e o WebSocket da #1. Vou reutilizá-los nos callbacks e manter a tentativa num objeto que o fluxo da #3 pode conservar durante recomposições.

## Codex

A lógica do percurso já está implementada, e o Kotlin compilou. Vou correr os testes de permanência, expiração e cadência de 80 ms, além de abrir a demonstração no emulador.

## Codex

A demonstração abriu no emulador. O executor de testes do Gradle falhou no caminho original do projeto, mas os testes já correram numa cópia temporária com caminho ASCII e JDK 21. Estou a confirmar o relatório e a repetir o percurso com inclinação simulada.
