## MODIFIED Requirements

### Requirement: Progresso em linguagem de usuário final
O sistema SHALL exibir, na mensagem do assistente em construção, cada passo `toolCall` com seu `label` enquanto roda e com `summary` ao concluir, sem mostrar JSON, argumentos, duração ou nomes técnicos de tools fora do modo DEV.

#### Scenario: Passo em andamento
- **WHEN** chega `toolCall` com `status: "start"`
- **THEN** o sistema mostra o `label` com indicador de progresso

#### Scenario: Passo concluído
- **WHEN** chega `toolCall` com `status: "end"` e `summary`
- **THEN** o sistema atualiza o mesmo passo exibindo o `summary`

#### Scenario: Passo sem summary
- **WHEN** o evento `end` não traz `summary`
- **THEN** o sistema exibe apenas o `label`

#### Scenario: Passo sem label
- **WHEN** o evento não traz `label` nem `summary` e o modo DEV está desligado
- **THEN** o sistema exibe "Trabalhando nisso", e não o `name` da tool

### Requirement: Detalhes técnicos apenas no modo DEV
O sistema SHALL exibir `input`, `result`, duração e o nome técnico da tool somente quando o modo DEV estiver ligado.

#### Scenario: Modo DEV desligado
- **WHEN** o usuário expande um passo concluído com DEV desligado
- **THEN** nenhum input, output, duração ou nome técnico é exibido

#### Scenario: Modo DEV ligado
- **WHEN** o modo DEV está ligado
- **THEN** cada passo oferece "detalhes" com Input e Output e mostra a duração e o nome técnico da tool
