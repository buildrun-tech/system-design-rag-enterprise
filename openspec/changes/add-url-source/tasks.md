## 1. Catálogo de erros e persistência

- [x] 1.1 Criar `SourceErrorCode` (mensagem e flag temporário, tabela do design) e `SourceIngestionException` no domínio
- [x] 1.2 `Source.markFailed(SourceErrorCode)` grava código e mensagem; `markProcessing` limpa ambos; atualizar testes de domínio
- [x] 1.3 Migration `V8__add_source_error_code.sql` (coluna e saneamento das linhas `FAILED`), entity e mapper
- [x] 1.4 Expor `errorCode` em `SourceResponse`, `NotebookDetailResponse.SourceItem` e respectivos mappers

## 2. Download da página

- [x] 2.1 `WebPagePort.download(url)` em `HttpWebContentAdapter`: `UrlGuard`, só `https` (inclusive redirects), 5 MiB, tipos aceitos, mapeamento para `SourceErrorCode`
- [x] 2.2 Testes do adapter: sucesso, 404, 503, redirect bloqueado, tipo não suportado, corpo grande, host inexistente

## 3. API

- [x] 3.1 `AddUrlSourceUseCase` (valida URL, nome padrão, salva e enfileira) com transação em `SourceUseCaseConfig`
- [x] 3.2 `@PostMapping(consumes = "application/json")` com DTO validado; `INVALID_URL` (400) no `GlobalExceptionHandler`
- [x] 3.3 Testes do use case e do controller

## 4. Worker

- [x] 4.1 `IngestSourceUseCase`: para URL sem `s3Key`, baixar, gravar snapshot e persistir a chave; extração sem texto lança `NO_READABLE_CONTENT`; remover o `markFailed` interno
- [x] 4.2 `MarkSourceFailedUseCase` e port de entrada
- [x] 4.3 `SqsIngestionListener`: classificar o erro, ler `ApproximateReceiveCount` (`SqsHeaders`), decidir ack ou reentrega
- [x] 4.4 Propriedade `aws.sqs.ingestion-max-receive-count` em `application.yml`, variável no Terraform e em `start_local.sh`
- [x] 4.5 Testes: reentrega reusa snapshot, permanente dá ack, temporário só falha na última tentativa, mensagem sem texto de exceção, HTML ISO-8859-1 extraído com acentos

- [x] 4.6 Usar o `<title>` da página como nome quando o usuário não informou um

## 5. Frontend

- [x] 5.1 `errorCode` em `api/types.ts`
- [x] 5.2 Popup "Adicionar source" em `WorkspacePage` com `Modal`: arquivo (`accept=".pdf,.docx,.md"`) ou link
- [x] 5.3 Mostrar `errorMessage` nos itens `FAILED` e ícone de link para sources URL

## 6. Docs e verificação

- [x] 6.1 Atualizar `API.md`, `DOMAIN.md` e `ARCHITECTURE.md`
- [x] 6.2 `rtk mvn test` e `rtk npm run build`
- [ ] 6.3 Teste local ponta a ponta: URL válida até `READY`, 404 e host interno com mensagem correta na UI
