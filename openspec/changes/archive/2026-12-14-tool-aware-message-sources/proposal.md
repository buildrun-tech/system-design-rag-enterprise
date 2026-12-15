## Why

O campo "Fontes" da UI (`sources` no SSE `done` e no `GET /messages`) lista sempre os 5 chunks do retrieval, mesmo quando a resposta veio de uma tool (ex.: "que horas são?" via `currentDateTime` mostra 5 chunks irrelevantes). Com a tool `fetchUrl` (change `add-web-fetch-tool`), a resposta pode vir de uma página web e a UI continuaria citando só documentos do notebook. "Fontes" precisa refletir o que de fato embasou a resposta.

## What Changes

- **A. Retrieval só com chunks relevantes:** `VectorStoreDocumentRetriever` ganha `similarityThreshold` configurável. Sem chunk acima do limite, `sources` fica vazio e a UI não exibe o bloco "Fontes".
- **B. Tools contribuem com fontes:** novo coletor de citações por request, passado no `toolContext` (mesmo padrão do `LISTENER_KEY`). A tool `fetchUrl` registra uma fonte `web` só quando o fetch tem sucesso; falha não vira fonte. `currentDateTime` não registra nada.
- `CitedSource` passa a ser uma união discriminada por `type`: `document` (atual: `sourceId`, `name`, `chunks`) e `web` (`url`, `title`, `snippet`).
- Adapter de chat mescla as citações do retrieval (já filtradas) com as do coletor no `onComplete`.
- Persistência: o evento `SOURCES` da sessão (Spring AI Session) grava o `type`; eventos sem `type` são lidos como `document`.
- Frontend: `MessageSources` renderiza chip web como link (`target=_blank`, `rel=noopener noreferrer`, só `http`/`https`) e usa chave estável para itens sem `sourceId`.
- Contrato REST/SSE é **aditivo**: itens `document` mantêm os campos atuais, ganham `type: "document"`.

## Capabilities

### New Capabilities

### Modified Capabilities
- `chat`: sources da resposta refletem o uso efetivo de retrieval e tools (documento e web), incluindo tipo e regras de omissão.
- `rag-retrieval`: retrieval aplica threshold mínimo de similaridade configurável.

## Impact

- `config/ChatClientConfig` (threshold), `application.yml` (propriedade nova).
- `core/domain/conversation/CitedSource` (+ `CitedChunk`), `ConversationMessage`, DTOs web (`ConversationMessageResponse`, SSE `done`), mappers.
- `adapter/out/ai/OpenAiChatCompletionAdapter` (mescla citações), novo coletor + chave no `toolContext`, `WebFetchTool` (registra citação).
- `adapter/out/history/SessionConversationHistoryAdapter` (payload `SOURCES` com `type`).
- Frontend: `api/types.ts`, `components/MessageSources.tsx`, estilos.
- Dependências entre changes: parte B depende de `add-web-fetch-tool` implementada; parte A é independente. Delta de `chat` usa só requisitos ADDED para não conflitar com as changes `migrate-chat-history-to-spring-ai-session` e `rag-sources-in-chat-response`, que modificam requisitos do mesmo spec.
- Quiz compartilha o `ChatClient`: sem coletor no `toolContext`, o registro é no-op.
