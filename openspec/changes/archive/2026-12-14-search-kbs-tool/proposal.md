## Why

O RAG é um step obrigatório do chat: toda mensagem, inclusive "oi" ou "que horas são?", paga duas chamadas de LLM (`CompressionQueryTransformer` e `RewriteQueryTransformer`), um embedding e uma busca no pgvector antes do primeiro token. Transformar a busca em uma tool deixa o modelo buscar só quando precisa.

## What Changes

- Nova tool `search_kbs(query)`: similarity search no pgvector, filtrada pelas sources ativas da conversa. O filtro vem do contexto da request, nunca do modelo.
- Remover o `RetrievalAugmentationAdvisor`, os dois query transformers e o `VectorStoreDocumentRetriever`. O modelo escreve a `query` a partir do histórico.
- System prompt orienta quando buscar e lista os nomes das sources ativas.
- **BREAKING** (stream SSE): some o passo fixo `retrieval`. O passo de busca passa a ser um `toolCall` com `name: "search_kbs"`, emitido só quando há busca.
- Fontes de documento da resposta passam a vir dos chunks devolvidos pela tool. Formato de `sources` não muda.
- Threshold de similaridade padrão cai de `0.8` para `0.7`.

## Capabilities

### New Capabilities

### Modified Capabilities
- `rag-retrieval`: retrieval deixa de ser obrigatório e vira tool; sai a montagem de prompt com seção `Context`; threshold padrão 0.7.
- `chat`: envio de mensagem não faz similarity search incondicional.
- `tool-progress-summary`: sai o passo fixo `retrieval`; entra o `summary` dinâmico de `search_kbs` (capability criada pela change `tool-progress-messages`).

## Impact

- `config/ChatClientConfig`, `application.yml`.
- `adapter/out/ai/OpenAiChatCompletionAdapter`, nova `adapter/out/ai/tool/SearchKbTool`, `EventingToolCallback`, `ToolMessages`.
- `pom.xml`: `spring-ai-rag` fica sem uso.
- Testes: `OpenAiChatCompletionAdapterTest`, `ChatClientConfigTest`.
- `API.md` e `ARCHITECTURE.md`.
- Sem mudança em `core`, banco, `sources` ou código do frontend (a timeline já renderiza qualquer tool).
- Reverte o não-objetivo "Agentic RAG" do design de `tool-aware-message-sources` e torna obsoleta a change `rag-pre-retrieval-query-rewriting`.
