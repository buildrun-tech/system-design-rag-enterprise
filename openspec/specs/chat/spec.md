## Purpose

Fornecer a interface de conversa com RAG dentro de um notebook, permitindo que o usuário selecione quais sources estão ativas por sessão, com histórico de conversa persistido e respostas do LLM streamadas via SSE (Server-Sent Events), para uma experiência de chat responsiva e rastreável.

## Requirements







### Requirement: Iniciar conversa em um notebook
O sistema SHALL permitir criar uma nova conversa dentro de um notebook, com seleção opcional de quais sources estão ativas para o RAG.

#### Scenario: Criação de conversa com sources selecionadas
- **WHEN** um usuário envia `POST /notebooks/{id}/conversations` com lista de `activeSourceIds`
- **THEN** o sistema cria uma conversa com as sources ativas registradas
- **AND** retorna `201 Created` com `{"conversationId": "...", "activeSourceIds": [...]}`

#### Scenario: Criação de conversa sem selecionar sources (todas ativas)
- **WHEN** um usuário envia `POST /notebooks/{id}/conversations` sem `activeSourceIds`
- **THEN** o sistema cria uma conversa com todas as sources READY do notebook ativas

### Requirement: Enviar mensagem e receber resposta via SSE
O sistema SHALL aceitar mensagens do usuário e retornar a resposta do LLM como stream de tokens via SSE (Server-Sent Events), buscando nos documentos apenas quando o LLM acionar a tool `search_kbs`.

#### Scenario: Mensagem respondida com busca nos documentos
- **WHEN** um usuário envia `POST /conversations/{id}/messages` com uma pergunta sobre os documentos
- **THEN** o sistema chama o LLM provider (streaming) com a tool `search_kbs` disponível
- **AND** retorna `200 OK` com `Content-Type: text/event-stream`
- **AND** cada token é enviado como `data: {"token": "..."}` via SSE
- **AND** ao finalizar, envia `data: {"done": true, "messageId": "...", "sources": [...]}` e fecha o stream

#### Scenario: Mensagem respondida sem busca
- **WHEN** o LLM responde sem acionar `search_kbs`
- **THEN** o stream não contém `toolCall` de busca
- **AND** o evento `done` não lista fontes de documento

#### Scenario: Mensagem sem sources ativas ou READY
- **WHEN** um usuário envia mensagem em uma conversa sem sources ativas com status READY
- **THEN** o sistema responde via LLM sem a tool de busca
- **AND** o LLM é informado de que não há fontes disponíveis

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

### Requirement: Listar conversas de um notebook
O sistema SHALL retornar todas as conversas de um notebook, ordenadas por `created_at` decrescente.

#### Scenario: Listagem de conversas
- **WHEN** um usuário envia `GET /notebooks/{id}/conversations`
- **THEN** o sistema retorna `200 OK` com lista de conversas com `id`, `created_at`, `preview` (primeira mensagem da sessão, truncada)

### Requirement: Buscar mensagens de uma conversa
O sistema SHALL retornar as mensagens de uma conversa específica em ordem cronológica, lidas da tabela do Spring AI Session.

#### Scenario: Recuperação do histórico completo
- **WHEN** um usuário envia `GET /conversations/{id}/messages`
- **THEN** o sistema retorna `200 OK` com lista de mensagens ordenadas cronologicamente, cada uma com `id`, `role`, `content`, `sources` e `createdAt`

#### Scenario: Conversa de outro usuário
- **WHEN** um usuário envia `GET /conversations/{id}/messages` de uma conversa que não é dele
- **THEN** o sistema retorna `404 Not Found`

### Requirement: Fontes da resposta refletem o uso efetivo de retrieval e tools
O sistema SHALL listar em `sources` (evento SSE `done` e `GET /conversations/{id}/messages`) apenas as fontes que embasaram a resposta: chunks de documentos recuperados acima do threshold de relevância e conteúdos web obtidos com sucesso por tools. Cada item MUST ter um campo `type` (`document` ou `web`).

#### Scenario: Resposta via tool sem conteúdo relevante nos documentos
- **WHEN** o usuário pergunta algo respondido por uma tool que não gera fonte (ex.: data e hora atuais)
- **AND** nenhum chunk recuperado atinge o threshold de relevância
- **THEN** o evento `done` inclui `"sources": []`
- **AND** a UI não exibe o bloco "Fontes"

#### Scenario: Fonte de documento
- **WHEN** chunks relevantes de uma source do notebook são recuperados
- **THEN** o item em `sources` tem `type: "document"`, `sourceId`, `name` e `chunks`

#### Scenario: Fonte web de fetch bem-sucedido
- **WHEN** a tool `fetchUrl` retorna conteúdo com sucesso durante a resposta
- **THEN** `sources` inclui um item `{"type": "web", "url": "...", "title": "...", "snippet": "..."}`
- **AND** a mesma URL consultada mais de uma vez aparece uma única vez

#### Scenario: Fetch com falha não gera fonte
- **WHEN** a tool `fetchUrl` falha (URL inválida, host bloqueado, timeout, HTTP de erro, tipo não suportado)
- **THEN** nenhum item `web` é adicionado a `sources`

#### Scenario: Documento e web na mesma resposta
- **WHEN** a resposta usa chunks de documentos e conteúdo web
- **THEN** `sources` lista primeiro os itens `document` e depois os itens `web`

#### Scenario: URL com esquema não permitido
- **WHEN** a URL de uma fonte web não é `http` nem `https`
- **THEN** o sistema não inclui esse item em `sources`

### Requirement: Compatibilidade de fontes persistidas sem tipo
O sistema SHALL tratar itens de `sources` persistidos sem o campo `type` como `document`.

#### Scenario: Mensagem anterior à introdução do tipo
- **WHEN** um usuário envia `GET /conversations/{id}/messages` de uma conversa com fontes gravadas sem `type`
- **THEN** cada item é retornado com `type: "document"` e os mesmos campos de antes

### Requirement: Exibição de fontes web na UI
O frontend SHALL exibir fontes `web` como link externo e MUST aceitar apenas URLs `http` ou `https`.

#### Scenario: Chip de fonte web
- **WHEN** a mensagem contém um item `web` em `sources`
- **THEN** a UI exibe um chip com o `title` que abre a `url` em nova aba com `rel="noopener noreferrer"`

#### Scenario: URL inválida no payload
- **WHEN** um item `web` traz `url` com esquema diferente de `http`/`https`
- **THEN** a UI não renderiza link para esse item

### Requirement: Resultado da busca fora do histórico visível
O sistema MUST NOT expor chunks ou mensagens de tool de `search_kbs` em `GET /conversations/{id}/messages`, e SHALL enviar como histórico os últimos 20 eventos da sessão, preservando turnos inteiros.

#### Scenario: Recarregar conversa que usou busca
- **WHEN** o usuário reabre uma conversa em que houve `search_kbs`
- **THEN** apenas mensagens de usuário e assistente são retornadas, com suas `sources`
