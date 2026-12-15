## Context

Fontes hoje = `RetrievalAugmentationAdvisor` (roda em toda pergunta, `topK=5`, sem threshold) → `DOCUMENT_CONTEXT` → `buildCitedSources` no `onComplete` → SSE `done.sources` e evento `SOURCES` no Session. Tools só emitem `ToolEvent`. `CitedSource(UUID sourceId, String name, List<CitedChunk>)` só descreve documentos do notebook. Embedding atual: `text-embedding-3-large`.

## Goals / Non-Goals

**Goals:**
- Não mostrar fontes irrelevantes (A).
- Mostrar fonte web quando `fetchUrl` embasou a resposta (B).
- Contrato aditivo; histórico antigo continua legível.

**Non-Goals:**
- Agentic RAG (retrieval como tool): descartado por custo (round-trip extra, perda do advisor/transformers).
- Citação explícita pelo modelo (`[1]`, `[2]`) para saber o que foi realmente usado.
- Ingerir a página web como source do notebook.
- Streaming de fontes antes do `done`.

## Decisions

1. **Threshold no retriever (`similarityThreshold`)**, propriedade `rag.similarity-threshold` em `application.yml`. Alternativa: filtrar depois do retrieval. Rejeitada: o filtro no retriever também evita injetar chunks irrelevantes no prompt. Valor inicial definido por tuning (tarefa 1.2), não chutado.
2. **`CitedSource` como sealed interface** (`DocumentSource`, `WebSource`) no core, serializada com `type`. Alternativa: um record com campos nulláveis. Rejeitada: estados inválidos representáveis e `if` espalhado.
3. **Coletor por request no `toolContext`** (`CitationCollector`, interface fina no core ou `Consumer<CitedSource>` no adapter, como o `LISTENER_KEY`). `@Tool` aceita `ToolContext`; `fetchUrl` chama o coletor só no caminho de sucesso. `EventingToolCallback` não muda. Alternativa: derivar fontes do `ToolEvent.result`. Rejeitada: acopla o parse do texto da tool.
4. **Mescla no `onComplete`:** `document` do retrieval primeiro, depois `web` do coletor, deduplicando web por URL normalizada. Ordem estável.
5. **Fonte web:** `url` = a URL pedida pelo modelo (o `WebContentPort` não devolve URL final após redirects), `title` = host (o port não devolve `<title>`), `snippet` curto (mesmo corte de 300 chars, reaproveita `OpenAiChatCompletionAdapter.snippet`). Só `http`/`https` entra (`WebSource.of`). Evoluir `WebContentResult.Success` com `finalUrl`/`title` se a UI precisar.
6. **Persistência:** o payload do evento `SOURCES` guarda `type` por item; leitura trata ausência de `type` como `document`. Sem migration (Session guarda JSON).
7. **UI:** chip web = `<a>` com `rel="noopener noreferrer"`; validação de esquema no front além do back (defesa em profundidade). Chave: `sourceId` ou `url`.

## Risks / Trade-offs

- [Threshold alto esconde fonte válida / baixo não resolve] → tuning com amostras reais (tarefa 1.2) e propriedade configurável sem deploy de código.
- [Retrieval ainda "recuperado ≠ usado"] → aceito; documentado como não-objetivo.
- [Parte B depende de `add-web-fetch-tool`] → tarefas de B só começam depois; A entra sozinha.
- [Mudança em `CitedSource` toca ~26 referências e a change do Session em andamento] → fazer depois de `migrate-chat-history-to-spring-ai-session` mergeada ou rebasear; payload `SOURCES` compatível por default `document`.
- [URL no payload é conteúdo controlado por terceiros] → só `http/https`, escape no React (sem `dangerouslySetInnerHTML`), `rel=noopener`.

## Migration Plan

1. Deploy da parte A (config), sem mudança de contrato.
2. Deploy da parte B: backend primeiro (campo `type` aditivo), frontend depois; front antigo ignora itens web ou os trata como documento sem `sourceId`, então a ordem backend→front evita quebra.
3. Rollback: reverter release; mensagens gravadas com `type: web` continuam legíveis por código antigo apenas se ele ignorar `type` desconhecido (verificar no teste de compatibilidade).

## Open Questions

- Valor do threshold para `text-embedding-3-large` (cosine).
- Mostrar documento e web juntos no mesmo bloco ou em seções separadas?
- O `title` da página vem do `<title>` (precisa do parser já usado no `fetchUrl`) ou basta o host?
