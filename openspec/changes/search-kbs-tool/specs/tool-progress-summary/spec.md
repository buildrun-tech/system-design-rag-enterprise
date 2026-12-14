## ADDED Requirements

### Requirement: Summary dinâmico da busca nas fontes
O sistema SHALL emitir, para cada execução de `search_kbs`, eventos `toolCall` com `name: "search_kbs"` e `label: "Buscando nas suas fontes"`, com `summary` descrevendo o resultado no `end`.

#### Scenario: Trechos encontrados
- **WHEN** a busca recupera 4 trechos de 2 fontes distintas
- **THEN** o evento `end` traz `summary: "4 trechos encontrados em 2 fontes"` e `durationMs` da busca

#### Scenario: Nenhum trecho
- **WHEN** a busca não recupera documentos
- **THEN** o evento `end` traz `summary: "Nenhum trecho relevante encontrado"`

#### Scenario: Falha na busca
- **WHEN** a busca lança exceção
- **THEN** o sistema envia `status: "error"` com `summary: "Não foi possível buscar nas suas fontes"`

## REMOVED Requirements

### Requirement: Passo de busca nas fontes no stream
**Reason**: a busca deixou de ser incondicional; não há passo `retrieval` antes do primeiro token.
**Migration**: clientes tratam o `toolCall` `search_kbs`, que só aparece quando há busca.
