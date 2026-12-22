## ADDED Requirements

### Requirement: Motivo da falha de ingestão
Toda source `FAILED` SHALL ter um `errorCode` de um catálogo fechado e um `errorMessage` fixo em português correspondente. A API MUST NOT expor stack trace, nome de classe, texto de exceção ou detalhe de infraestrutura.

#### Scenario: Página inexistente
- **WHEN** a URL da source responde `404`
- **THEN** a source fica `FAILED` com `errorCode: PAGE_NOT_FOUND` e a mensagem "Página não encontrada."

#### Scenario: Erro inesperado
- **WHEN** a ingestão falha na última tentativa por uma exceção não classificada
- **THEN** a source fica `FAILED` com `errorCode: INTERNAL_ERROR`
- **AND** `errorMessage` não contém nada da exceção
- **AND** a causa completa é registrada no log

#### Scenario: Falhas antigas
- **WHEN** a migration é aplicada sobre sources já `FAILED`
- **THEN** elas passam a ter `errorCode: INTERNAL_ERROR` e a mensagem do catálogo

### Requirement: Erros temporários e permanentes
O sistema SHALL reentregar falhas temporárias e encerrar falhas permanentes sem retentativa.

#### Scenario: Falha temporária com tentativas restantes
- **WHEN** o site responde `503` e a mensagem ainda não atingiu o máximo de recebimentos
- **THEN** a source permanece `PROCESSING`
- **AND** a mensagem é reentregue

#### Scenario: Falha temporária na última tentativa
- **WHEN** o site responde `503` no último recebimento permitido
- **THEN** a source fica `FAILED` com `errorCode: PAGE_UNAVAILABLE`
- **AND** a mensagem segue para a Dead Letter Queue

#### Scenario: Falha permanente
- **WHEN** a URL resolve para um endereço interno
- **THEN** a source fica `FAILED` com `errorCode: BLOCKED_URL` na primeira tentativa
- **AND** a mensagem é confirmada (ack)

### Requirement: Snapshot da página no S3
O sistema SHALL gravar o conteúdo bruto baixado no S3 antes da extração e reusá-lo em reentregas.

#### Scenario: Primeira tentativa
- **WHEN** o consumer processa uma source URL sem `s3Key`
- **THEN** baixa a página, grava os bytes sem conversão e persiste o `s3Key`

#### Scenario: Reentrega após falha posterior ao download
- **WHEN** o consumer processa uma source URL que já tem `s3Key`
- **THEN** não acessa o site novamente

#### Scenario: Deleção de source URL
- **WHEN** o dono remove uma source URL
- **THEN** o snapshot, os chunks e o registro são removidos

## MODIFIED Requirements

### Requirement: Adição de URL como source
O sistema SHALL aceitar uma URL `https` de página de texto como source. O download acontece de forma assíncrona no consumer.

#### Scenario: Adição de URL válida
- **WHEN** um usuário envia `POST /notebooks/{id}/sources` com `{"type": "URL", "url": "https://..."}`
- **THEN** o sistema cria um registro de source com `type: URL` e `status: PENDING`
- **AND** registra o evento de ingestão no outbox na mesma transação
- **AND** retorna `202 Accepted` sem acessar o site

#### Scenario: Nome não informado
- **WHEN** o request não traz `name`
- **THEN** o nome é o host seguido do path, limitado a 512 caracteres

#### Scenario: Título da página como nome
- **WHEN** o usuário não informou `name` e a página baixada tem `<title>`
- **THEN** o nome da source passa a ser o título, limitado a 512 caracteres

#### Scenario: URL com formato inválido
- **WHEN** a URL é vazia, malformada, não é `https` ou passa de 2048 caracteres
- **THEN** o sistema retorna `400` com código `INVALID_URL` e não cria source

#### Scenario: Notebook de outro usuário
- **WHEN** o notebook não pertence ao usuário
- **THEN** o sistema retorna `404`

### Requirement: Processamento assíncrono de sources (Async Request-Reply)
O sistema SHALL processar sources de forma assíncrona via SQS. O consumer SHALL executar extração de texto, chunking, enriquecimento de metadata (keywords e summary), embedding, e persistência em pgvector. O enriquecimento é obrigatório: falha nele SHALL falhar o processamento da source.

#### Scenario: Processamento bem-sucedido de PDF
- **WHEN** o consumer SQS recebe mensagem com `sourceId` de um PDF
- **THEN** baixa o arquivo do S3
- **AND** extrai texto via Apache Tika
- **AND** realiza chunking em blocos de ~512 tokens com overlap de ~50 tokens
- **AND** enriquece cada chunk com `excerpt_keywords` (KeywordMetadataEnricher) e `section_summary` (SummaryMetadataEnricher, apenas resumo do chunk atual)
- **AND** gera embeddings via Spring AI EmbeddingModel para cada chunk, sem incluir `excerpt_keywords` e `section_summary` no texto embedado
- **AND** persiste chunks e vetores na tabela `source_chunks`
- **AND** atualiza `source.status = READY`

#### Scenario: Falha no processamento
- **WHEN** o processamento de uma source falha de forma permanente, ou de forma temporária na última tentativa
- **THEN** o consumer atualiza `source.status = FAILED` com `errorCode` e mensagem do catálogo

#### Scenario: Falha no enriquecimento
- **WHEN** a chamada LLM de enriquecimento falha para algum chunk da source
- **THEN** nenhum chunk da source é persistido
- **AND** a falha é tratada conforme a classificação temporária ou permanente

### Requirement: Consulta de status de processamento
O sistema SHALL permitir consultar o status de processamento de uma source.

#### Scenario: Consulta de status
- **WHEN** um usuário envia `GET /notebooks/{notebookId}/sources/{sourceId}`
- **THEN** o sistema retorna `200 OK` com `id`, `status` (`PENDING|PROCESSING|READY|FAILED`), `errorCode` e `errorMessage` (nulos quando não há falha)
