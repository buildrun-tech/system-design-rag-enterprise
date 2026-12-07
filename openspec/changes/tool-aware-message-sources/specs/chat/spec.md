## ADDED Requirements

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
