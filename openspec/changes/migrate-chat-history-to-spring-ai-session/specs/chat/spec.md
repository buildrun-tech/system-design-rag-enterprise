## MODIFIED Requirements

### Requirement: Histórico de conversa persistido
O sistema SHALL persistir todas as mensagens (usuário e assistente) exclusivamente nas tabelas do Spring AI Session, vinculadas à conversa pelo `conversationId` como session id. O sistema MUST NOT manter cópia do histórico em outra tabela.

#### Scenario: Persistência de mensagem do usuário
- **WHEN** o usuário envia uma mensagem
- **THEN** a pergunta original é gravada na sessão da conversa com role user
- **AND** o contexto recuperado pelo RAG não é gravado como parte da mensagem

#### Scenario: Persistência de resposta do assistente
- **WHEN** o LLM finaliza o streaming da resposta
- **THEN** a resposta completa é gravada na sessão da conversa com role assistant
- **AND** as `sources` citadas ficam associadas a essa mensagem

#### Scenario: Recuperação do histórico para contexto
- **WHEN** o sistema monta o prompt para o LLM
- **THEN** o `SessionMemoryAdvisor` inclui as últimas mensagens da sessão no prompt
- **AND** o código de aplicação não consulta nem monta o histórico manualmente

#### Scenario: Exclusão de conversa
- **WHEN** um usuário exclui uma conversa
- **THEN** a sessão correspondente também é removida

### Requirement: Buscar mensagens de uma conversa
O sistema SHALL retornar as mensagens de uma conversa específica em ordem cronológica, lidas da tabela do Spring AI Session.

#### Scenario: Recuperação do histórico completo
- **WHEN** um usuário envia `GET /conversations/{id}/messages`
- **THEN** o sistema retorna `200 OK` com lista de mensagens ordenadas cronologicamente, cada uma com `id`, `role`, `content`, `sources` e `createdAt`

#### Scenario: Conversa de outro usuário
- **WHEN** um usuário envia `GET /conversations/{id}/messages` de uma conversa que não é dele
- **THEN** o sistema retorna `404 Not Found`

### Requirement: Listar conversas de um notebook
O sistema SHALL retornar todas as conversas de um notebook, ordenadas por `created_at` decrescente.

#### Scenario: Listagem de conversas
- **WHEN** um usuário envia `GET /notebooks/{id}/conversations`
- **THEN** o sistema retorna `200 OK` com lista de conversas com `id`, `created_at`, `preview` (primeira mensagem da sessão, truncada)
