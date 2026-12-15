## Purpose

TBD - created by syncing change tool-progress-messages.

## Requirements




### Requirement: Evento toolCall com summary amigável
O sistema SHALL incluir no evento SSE `toolCall` o campo opcional `summary`, uma frase em português para o usuário final, sem expor parâmetros ou resultados técnicos. Os campos existentes (`id`, `name`, `label`, `status`, `input`, `result`, `durationMs`) SHALL permanecer inalterados.

#### Scenario: Tool concluída com texto amigável
- **WHEN** a tool `currentDateTime` termina com sucesso
- **THEN** o sistema envia `toolCall` com `status: "end"`, `label: "Consultando data e hora"` e `summary: "Data e hora consultadas"`
- **AND** `result` continua com o valor cru da tool

#### Scenario: Tool com erro
- **WHEN** a execução da tool `currentDateTime` lança exceção
- **THEN** o sistema envia `toolCall` com `status: "error"` e `summary: "Não foi possível consultar data e hora"`

#### Scenario: Tool sem entrada na tabela de textos
- **WHEN** uma tool sem textos amigáveis cadastrados é executada
- **THEN** o sistema usa o label derivado da `description` e omite `summary`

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
