## Purpose

Prover a recuperação semântica de chunks via pgvector (similarity search), filtrada por notebook e pelas sources selecionadas pelo usuário na conversa, e a montagem do prompt final enviado ao LLM combinando contexto recuperado, histórico de conversa e a mensagem atual do usuário.

## Requirements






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

### Requirement: Expor sources dos chunks recuperados
O sistema SHALL disponibilizar, para cada resposta gerada com contexto RAG, a lista de sources distintas, com os chunks (índice e trecho) efetivamente recuperados e enviados ao LLM.

#### Scenario: Chunks de múltiplas sources
- **WHEN** a similarity search retorna chunks de sources A, B e A
- **THEN** o sistema expõe as sources `[A, B]`, sem duplicar, na ordem de relevância da primeira ocorrência
- **AND** a source A agrupa seus dois chunks

#### Scenario: Source removida durante o stream
- **WHEN** uma source recuperada deixa de existir antes da resolução do nome
- **THEN** o sistema omite essa source da lista

#### Scenario: Chunk sem source_id
- **WHEN** um documento recuperado não possui `source_id` no metadata
- **THEN** o sistema ignora esse documento na lista de sources

### Requirement: Threshold mínimo de similaridade configurável
O sistema SHALL descartar chunks cuja similaridade com a query seja menor que o threshold configurado em `rag.similarity-threshold`, tanto para o contexto do prompt quanto para a lista de fontes da resposta.

#### Scenario: Nenhum chunk acima do threshold
- **WHEN** todos os chunks recuperados têm similaridade abaixo do threshold
- **THEN** o prompt é montado sem seção de contexto
- **AND** a lista de fontes de documento da resposta é vazia

#### Scenario: Parte dos chunks acima do threshold
- **WHEN** apenas alguns dos `topK` chunks atingem o threshold
- **THEN** somente esses chunks entram no prompt e nas fontes

#### Scenario: Threshold alterado por configuração
- **WHEN** `rag.similarity-threshold` é alterado e a aplicação reinicia
- **THEN** o novo valor passa a ser aplicado sem mudança de código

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
