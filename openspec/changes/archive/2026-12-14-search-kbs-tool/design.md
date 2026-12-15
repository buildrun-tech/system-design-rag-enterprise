## Context

```
HOJE   memory → [compress(LLM) → rewrite(LLM) → embed → pgvector → augment] → LLM
DEPOIS memory → LLM ─┬─ responde direto
                     └─ search_kbs(query) → embed → pgvector → LLM
```

| Cenário | Chamadas de LLM hoje | Depois |
|---|---|---|
| Sem necessidade de documento | 3 | 1 |
| Com busca | 3 | 2 |

Tools (`currentDateTime`, `fetchUrl`), eventos `toolCall` (`EventingToolCallback`) e coletor de citações no `toolContext` já existem. O quiz usa o mesmo `ChatClient`.

O design de `tool-aware-message-sources` descartou agentic RAG pelo round-trip extra. A decisão é revertida: o round-trip novo substitui duas chamadas de transformers.

## Goals / Non-Goals

**Goals:**
- Mensagens que não precisam de documento não pagam retrieval.
- Manter `sources` e a timeline funcionando.

**Non-Goals:**
- Router/classificador de intenção, feature flag, reranking, busca híbrida.
- Citação explícita pelo modelo (`[1]`).
- Mudar chunking, ingestão ou o quiz.

## Decisions

1. **Tool no adapter, sem port novo.** `SearchKbTool` em `adapter/out/ai/tool` chama `VectorStore.similaritySearch(SearchRequest)` com `topK=5`, threshold e filtro. `core` não muda. Alternativa: reusar `VectorStoreDocumentRetriever`; rejeitada, só ela manteria `spring-ai-rag`.
2. **Escopo definido pelo backend.** O parâmetro exposto ao modelo é só `query`. `SearchKbTool` é instanciada por request já com o filtro de sources. O modelo não escolhe o que pode ler.
3. **Registro por request.** `search_kbs` é adicionada no `OpenAiChatCompletionAdapter`, não em `defaultToolCallbacks`: o quiz não deve enxergá-la. Sem `sourceIds`, a tool não é registrada.
4. **Citações por `Document`.** A tool entrega os documentos a um coletor da request; `buildCitedSources` roda no `onComplete`, deduplicando por id do documento. Várias buscas não duplicam fonte. `mergeSources` continua pondo `document` antes de `web`.
5. **Summary dinâmico.** `EventingToolCallback` oferece no `toolContext` um setter de summary por execução; sem ele, vale o texto fixo de `ToolMessages`. O texto de contagem de trechos e fontes saiu do adapter para a tool.
6. **Query rewriting fica com o modelo.** A descrição da tool pede uma query autossuficiente, resolvendo referências ao histórico.
7. **System prompt.** Instrui a buscar antes de responder sobre o conteúdo dos documentos, a não buscar em saudações e conversa geral, e a dizer quando não encontrou. Inclui os nomes das sources ativas.
8. **Retorno delimitado.** Cada chunk vai em bloco delimitado, marcado como dado e não instrução, como no `fetchUrl`. Busca vazia devolve texto explícito de "nada encontrado".
9. **Threshold 0.7** como default de `rag.similarity-threshold`, ainda sobrescrito por `RAG_SIMILARITY_THRESHOLD`.

## Risks / Trade-offs

- [0.7 ainda alto para `text-embedding-3-large` e a busca voltar vazia] → medir similaridades reais antes do merge (tarefa 1.1); ajustar por variável de ambiente.
- [Modelo não busca quando deveria e inventa] → prompt, nomes das sources e roteiro de avaliação com perguntas dos dois tipos.
- [Mensagens de tool são gravadas na sessão (confirmado no spike 1.2; a lib não permite filtrar na gravação)] → `GET /messages` ignora o pedido de tool sem texto (corrige também o balão vazio que `fetchUrl` já gerava); janela vai de `lastN(10)` para `lastN(20)`, que respeita turnos inteiros.
- [Trechos antigos reenviados no histórico aumentam tokens por turno; turnos com várias buscas reduzem o histórico abaixo de 5 turnos] → aceito; se pesar, usar compaction do Spring AI Session.
- [Pergunta com busca depende do suporte a tool calling do modelo configurado] → validar com o modelo de produção.
- [Chunks aparecem no `result` do evento `toolCall` (DEV)] → já truncado em 2000 caracteres e são documentos do próprio usuário.

## Migration Plan

1. Antes de arquivar esta change, arquivar `tool-progress-messages`, `tool-aware-message-sources`, `rag-sources-in-chat-response`, `migrate-chat-history-to-spring-ai-session` e `rag-pre-retrieval-query-rewriting`, nessa dependência: os deltas daqui partem delas.
2. Deploy só do backend. O frontend trata o passo de busca como qualquer tool.
3. Rollback: reverter o release. Sem migration de banco.

## Medições

Linha de base antes da mudança (`openai/gpt-5-mini`, threshold 0.8, ambiente local, uma amostra por pergunta):

| Pergunta | 1º token | Total | Chunks |
|---|---|---|---|
| oi, tudo bem? | 13,2 s | 13,5 s | 0 |
| obrigado! | 17,8 s | 18,2 s | 0 |
| o que é tool calling no Spring AI? | 14,9 s | 20,0 s | 0 |
| what is tool calling in Spring AI? | 22,1 s | 33,2 s | 0 |
| como funciona o RAG no Spring AI? | 18,8 s | 29,5 s | 0 |
| quais bancos vetoriais o Spring AI suporta? | 28,0 s | 30,2 s | 0 (chamou `fetchUrl`) |
| receita de bolo de cenoura | 16,5 s | 23,8 s | 0 |

Com 0.8 nenhuma pergunta recuperou trechos, nem as diretas sobre o documento.

## Open Questions

- 0.7 se sustenta com os documentos reais? Depende da tarefa 1.1.
