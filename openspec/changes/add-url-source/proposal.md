## Why

Usuários só conseguem alimentar um notebook com arquivos. Links de páginas web já constam na spec, no `API.md` e no schema (`type = URL`, coluna `url`), mas não foram implementados. Além disso, uma ingestão com falha hoje só mostra `FAILED`, e o `errorMessage` gravado carrega nome de classe e texto interno de exceção.

## What Changes

- `POST /api/v1/notebooks/{notebookId}/sources` passa a aceitar `application/json` com `{"type":"URL","url":"https://...","name":"..."}` e responde `202` (async request-reply).
- O worker de ingestão baixa a página, grava o HTML bruto no S3 e segue o mesmo pipeline dos arquivos.
- Falhas de ingestão (arquivo ou URL) passam a ter `errorCode` e mensagem amigável, sem stack trace nem detalhe interno.
- Erro temporário mantém a source em `PROCESSING` enquanto houver reentrega; `FAILED` só na última tentativa. Erro permanente vai direto para `FAILED`.
- UI: popup "Adicionar source" (arquivo ou link) e motivo da falha visível na lista de sources.

## Capabilities

### New Capabilities

Nenhuma.

### Modified Capabilities
- `source-ingestion`: adição de URL, snapshot no S3, classificação e exposição de erros.
- `frontend-workspace`: popup para adicionar source e exibição do motivo da falha.

## Impact

- Backend: `SourceController`, novos use cases (adicionar URL, marcar falha), `IngestSourceUseCase`, `SqsIngestionListener`, `WebContentPort`/`HttpWebContentAdapter`, `Source`, DTOs de source.
- DB: migration `V8` (coluna `error_code`, saneamento de mensagens antigas).
- API: campo novo `errorCode` nas respostas de source (aditivo).
- Frontend: `WorkspacePage`, `api/types.ts`, reaproveitando `Modal`.
- Infra: nova configuração com o `maxReceiveCount` da fila. Sem dependência nova.
- Docs: `API.md`, `DOMAIN.md`, `ARCHITECTURE.md`.
