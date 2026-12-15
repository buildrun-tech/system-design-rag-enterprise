## MODIFIED Requirements

### Requirement: Similarity search filtrado por notebook e sources ativas
O sistema SHALL recuperar chunks semanticamente relevantes somente quando o LLM acionar a tool `search_kbs(query)`, filtrados ao notebook e às sources selecionadas pelo usuário na conversa.

#### Scenario: Busca com sources ativas selecionadas
- **WHEN** o LLM aciona `search_kbs` numa conversa com `activeSourceIds`
- **THEN** o sistema realiza similarity search no pgvector usando cosine distance (`<=>`)
- **AND** o filtro WHERE inclui `source_id IN (activeSourceIds)`
- **AND** retorna os top-K chunks mais relevantes (K padrão 5)

#### Scenario: Busca sem filtro de sources (todas as sources READY do notebook)
- **WHEN** a conversa foi criada sem seleção explícita de sources
- **THEN** o filtro WHERE inclui todos os `source_id` com `status = READY` do notebook

#### Scenario: Escopo não controlado pelo modelo
- **WHEN** o LLM aciona `search_kbs`
- **THEN** o único argumento aceito é `query`
- **AND** o filtro de sources vem do contexto da request

#### Scenario: Nenhum chunk relevante encontrado
- **WHEN** nenhum chunk atinge o threshold de similaridade (padrão `0.7`, configurável em `rag.similarity-threshold`)
- **THEN** a tool informa ao LLM que nada foi encontrado
- **AND** a resposta não lista fontes de documento

## ADDED Requirements

### Requirement: Retrieval sob demanda
O sistema SHALL oferecer a busca nos documentos como tool opcional e MUST NOT executar embedding, similarity search ou reescrita de query antes da primeira chamada ao LLM.

#### Scenario: Interação que não precisa de documentos
- **WHEN** o usuário envia uma saudação ou pergunta que o LLM responde sem acionar `search_kbs`
- **THEN** nenhum embedding nem similarity search é executado
- **AND** há uma única chamada ao LLM

#### Scenario: Pergunta sobre os documentos
- **WHEN** o LLM aciona `search_kbs`
- **THEN** os chunks encontrados são devolvidos a ele como dados delimitados
- **AND** as sources desses chunks aparecem em `sources` na resposta

#### Scenario: Mais de uma busca na mesma resposta
- **WHEN** o LLM aciona `search_kbs` mais de uma vez e um chunk retorna em duas buscas
- **THEN** esse chunk aparece uma única vez em `sources`

#### Scenario: Conversa sem sources READY
- **WHEN** não há source ativa com status READY
- **THEN** a tool `search_kbs` não é oferecida ao LLM

## REMOVED Requirements

### Requirement: Montagem de prompt com contexto RAG
**Reason**: o contexto não é mais injetado no prompt antes da chamada; chega como resultado da tool `search_kbs`.
**Migration**: ver "Retrieval sob demanda". O histórico (últimas 10 mensagens) segue coberto pela capability `chat`.
