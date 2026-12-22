## Context

`UploadSourceUseCase` grava o arquivo no S3, salva a source e enfileira via outbox. `IngestSourceUseCase` baixa do S3, extrai com Tika, enriquece e indexa; em qualquer exceção marca `FAILED` com o texto da exceção embrulhada. `SqsIngestionListener` dá ack em erros permanentes do provider e relança o resto. `HttpWebContentAdapter` (tool `fetchUrl`) já tem `UrlGuard` contra SSRF, mas devolve texto truncado em 20 000 caracteres. O security group da task só libera egress 443. A DLQ usa `maxReceiveCount` 5 na AWS e 3 no ambiente local, com visibility timeout de 180 s.

## Goals / Non-Goals

**Goals:**
- Adicionar URL `https` como source, de forma assíncrona.
- Guardar o HTML bruto e reusar o pipeline de ingestão.
- Informar ao usuário por que a ingestão falhou, sem expor internos.

**Non-Goals:**
- Renderizar JavaScript, seguir links, ler PDF ou YouTube por URL.
- Converter para Markdown ou remover menu e rodapé.
- Botão de reprocessar, atualização periódica, deduplicação de URL.
- Apagar objetos do S3 na exclusão de notebook (problema já existente para arquivos).

## Decisions

**1. Fetch no worker, não no `POST`.** O `POST` só valida o formato, persiste `PENDING` e enfileira. A request não fica presa a um site de terceiro e o SQS dá retry. Alternativa (fetch no `POST`) dá erro imediato, mas estoura o limite do API Gateway em sites lentos.

**2. Snapshot bruto no S3.** Na primeira tentativa (`s3Key` nulo) o worker baixa, grava em `url-sources/{notebookId}/{sourceId}/page.html`, chama `source.storedAt` e salva antes de extrair. Reentregas reusam o objeto. A chave não usa `ownerId` porque o `Source` não o conhece. Alternativas: só memória (perde o original) e Markdown (exige dependência nova, sem ganho com o `TokenTextSplitter`).

**3. Download em um port próprio, `WebPagePort`.** `WebPage download(String url)` (bytes e `<title>`, extraído com Tika), lançando `SourceIngestionException`, implementado pelo mesmo `HttpWebContentAdapter`. Reusa `UrlGuard` e o loop de redirects; limite de 5 MiB; aceita `text/html`, `application/xhtml+xml`, `text/plain`, `text/markdown`; só `https`, inclusive nos redirects. `fetch` (tool do agente) não muda de comportamento.

**4. Catálogo fechado de erros.** `SourceErrorCode` no domínio, cada valor com mensagem fixa em português e flag de temporário. Só a mensagem do catálogo é persistida; a causa vai apenas para o log.

| Código | Quando | Temporário | Mensagem |
|---|---|---|---|
| `INVALID_URL` | host inexistente, redirect inválido ou não `https`, redirects demais | não | Não foi possível usar este endereço. Verifique o link. |
| `BLOCKED_URL` | destino interno ou local | não | Este endereço não é permitido. |
| `PAGE_NOT_FOUND` | 404, 410 | não | Página não encontrada. |
| `ACCESS_DENIED` | 401, 403 e demais 4xx | não | O site recusou o acesso à página. |
| `PAGE_UNAVAILABLE` | timeout, rede, 408, 429, 5xx | sim | O site não respondeu. Tente novamente mais tarde. |
| `UNSUPPORTED_CONTENT` | `Content-Type` fora da lista | não | O link não aponta para uma página de texto. |
| `CONTENT_TOO_LARGE` | acima de 5 MiB | não | A página é grande demais (limite de 5 MB). |
| `NO_READABLE_CONTENT` | extração sem texto (arquivo ou URL) | não | Não encontramos texto legível neste conteúdo. |
| `TEMPORARY_ERROR` | provider 429, 5xx ou falha de I/O | sim | Falha temporária no processamento. Remova e adicione novamente mais tarde. |
| `INTERNAL_ERROR` | todo o resto | não | Erro interno ao processar. Se persistir, contate o suporte. |

**5. Quem decide o `FAILED` é o listener.** Só ele conhece o número da tentativa e os tipos de exceção do provider (o core não depende deles). `IngestSourceUseCase` deixa de marcar falha e apenas propaga. O listener classifica e chama um novo use case `MarkSourceFailedUseCase`:
- erro permanente de fetch ou conteúdo, ou status permanente do provider: marca `FAILED` e dá ack;
- qualquer outro: relança; se `ApproximateReceiveCount >= aws.sqs.ingestion-max-receive-count`, marca `FAILED` antes (a mensagem segue para a DLQ).

Status permanente do provider vira `INTERNAL_ERROR` (é problema nosso: chave, saldo, payload). Erro desconhecido continua sendo reentregue, como hoje, e termina como `INTERNAL_ERROR`.

**6. Persistência.** `V8` adiciona `error_code VARCHAR(40)` e reescreve linhas `FAILED` antigas para `INTERNAL_ERROR` com a mensagem do catálogo, removendo o texto de exceção já gravado.

## Risks / Trade-offs

- [Erro temporário demora a virar `FAILED`, até cerca de 15 min na AWS] → UI mostra `PROCESSING`; aceito.
- [Worker morre na última tentativa e a source fica em `PROCESSING`] → usuário remove e adiciona; um consumidor da DLQ fica para depois.
- [`maxReceiveCount` da app diverge do da fila] → Terraform e `start_local.sh` passam o mesmo valor por variável de ambiente.
- [DNS rebinding no `UrlGuard`, agora com URL controlada direto pelo usuário] → risco aceito no v1; fixar a conexão no IP validado antes de abrir a produção ao público.
- [Charset declarado só no header HTTP se perde no arquivo bruto] → teste com página ISO-8859-1; se falhar, converter para UTF-8 antes de gravar.
- [Menu e rodapé viram chunks] → medir a qualidade antes de adicionar limpeza.

## Migration Plan

`V8` é aditiva; deploy normal pelo pipeline. Rollback: a versão anterior ignora `error_code`. Sources URL ainda na fila durante um rollback falhariam na versão antiga.
