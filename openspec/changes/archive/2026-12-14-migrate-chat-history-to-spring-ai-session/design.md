## Context

Hoje: `SendMessageUseCase` carrega as 10 últimas mensagens de `tb_conversation_messages`, grava a mensagem do usuário, chama `ChatCompletionPort.stream(history, ...)`; ao completar, grava a do assistant com `sources` (JSONB) e devolve `messageId` no SSE `done`. `ConversationHistoryMapper` converte para mensagens Spring AI. `ChatClient` único é usado também pelo quiz e pelos query transformers (builder clonado).

Spring AI 2.1.0 (GA) traz Session API: `SessionMemoryAdvisor.builder(sessionService)`, `SessionAdvisors` (turn advisor + memory advisor, com compaction opcional), repositório JDBC (`spring-ai-starter-model-session-jdbc`), session id via `SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY` (`chat_memory_conversation_id`).

Decisão do usuário: sem histórico duplicado; GET lê a tabela do Session; remover lógica manual.

## Goals / Non-Goals

**Goals:**
- Fonte única de histórico: tabelas do Session API.
- Advisor de memória no pipeline do `ChatClient` de chat; core sem histórico.
- Preservar contrato REST (`GET /messages`, SSE `done` com `messageId` e `sources`).

**Non-Goals:**
- Migrar conversas antigas (sem backfill).
- Compaction/summarização (janela via `EventFilter.lastN` basta; compaction fica para depois).
- Mudar `tb_conversations` (continua dona de owner, notebook, sources ativas).

## Decisions

1. **Spring AI 2.1.0 via BOM.** Alternativa: community `spring-ai-session-management` em 2.0.x. Rejeitado: 2.1 é GA e oficial.
2. **Tabelas do Session via Flyway `V7`**, `initialize-schema=never`. Projeto já usa Flyway; DDL copiado de `session/jdbc.html` (conferir na implementação). `tb_conversation_messages` dropada na mesma migration.
3. **Session id = `conversationId`.** Ownership continua validado por `tb_conversations` antes de qualquer acesso à sessão.
4. **Advisor aplicado por request** no `OpenAiChatCompletionAdapter` (não no bean `chatClient` default), para o quiz não criar sessões. `ChatCompletionPort.stream(conversationId, question, sourceIds, listener)`; sem `history`.
5. **Ordem dos advisors (confirmada no spike):** `SessionMemoryAdvisor` = `HIGHEST_PRECEDENCE+1000`; `RetrievalAugmentationAdvisor` = `0` (default) roda depois, logo a memória grava a pergunta original e o `CompressionQueryTransformer` já vê o histórico injetado. NÃO setar `.order(...)` do RAG abaixo de `HIGHEST_PRECEDENCE+1000`. Usar `SessionAdvisors.builder(sessionService).memory(b -> b.eventFilter(EventFilter.lastN(n)))`.
6. **`sources` e `messageId` (decidido após spike):** log do Session é append-only e o advisor não aceita metadata por param; no stream o id do evento não chega ao app. Solução sem tabela extra: após o stream completar, o adapter lê o último evento ASSISTANT (`getEvents(sid, EventFilter...)`), usa seu `id` como `messageId` e grava um evento custom `EventType.of("SOURCES")` na MESMA sessão com `payload {messageEventId, sources}` (tipos custom não entram no prompt). O GET junta eventos MESSAGE com eventos SOURCES por `messageEventId`. Alternativas rejeitadas: injetar metadata na `AssistantMessage` via advisor próprio (não documentado), tabela própria (viola \"sem duplicação\").
7. **Leitura (GET, preview):** novo port de saída `ConversationHistoryPort` (listar mensagens, primeira mensagem) implementado por adapter sobre `SessionService`. Core permanece sem Spring AI (ArchUnit).
8. **Persistência do assistant:** feita pelo advisor. `AssistantReplyUseCase.onComplete` deixa de salvar; apenas anexa `sources` (decisão 6) e emite `onDone`.
9. **Delete de conversa:** `DeleteConversation` chama também a remoção da sessão (ver Open Questions sobre atomicidade).

## Risks / Trade-offs

- [Ordem de advisors grava contexto RAG no histórico] → spike + teste de integração que inspeciona o evento gravado.
- [Evento SOURCES depende de ler o último ASSISTANT logo após o stream] → sessão tem escritor único por conversa no fluxo normal; teste de integração cobre.
- [Cancelamento/erro no stream: `after()` não roda] → mensagem do usuário fica gravada sem resposta (user órfão, sem rollback). Aceito; GET mostra a pergunta sem resposta.
- [Delete conversa e sessão sem transação comum] → apagar sessão primeiro, depois conversa; sessão órfã é inofensiva (id nunca reutilizado).
- [Upgrade 2.0 → 2.1 quebra algo (OpenAI starter, RAG, `extraBody`)] → upgrade isolado como primeira etapa, `mvn test` verde antes de seguir.
- [Conversas antigas perdem histórico] → aceito (**BREAKING**); sem usuários reais assumido.
- [Cancelamento de stream no meio deixa turno incompleto] → comportamento do advisor em cancel precisa ser verificado no spike.

## Migration Plan

1. Upgrade BOM, testes verdes.
2. Migration `V7`: cria tabelas do Session, `DROP TABLE tb_conversation_messages`.
3. Deploy único; rollback = reverter release e restaurar backup (dados antigos de mensagens são descartados).

## Resultados do spike (Spring AI 2.1.0, fontes dos jars)

- DDL Postgres: `schema-postgresql.sql` em `spring-ai-session-jdbc`: `AI_SESSION` (id VARCHAR(255), created_at, expires_at, metadata, event_version), `AI_SESSION_INDEX`, `AI_SESSION_EVENT` (seq identity, id VARCHAR, session_id FK cascade, "timestamp", event_type, message_type, message_content, payload, synthetic, metadata). Ordem por `seq`. Copiar para `V7`.
- `SessionService`: `findOrCreate(CreateSessionRequest)` (advisor cria a sessão sozinho), `delete(sessionId)` (cascade apaga eventos), `getEvents(sid, EventFilter)`; sem leitura de evento por id (filtrar em memória).
- Starter não cria `SessionMemoryAdvisor`; app monta via `SessionAdvisors`. Default de `initialize-schema` não confirmado: setar `spring.ai.session.repository.jdbc.initialize-schema=never` explicitamente.
- `spring.ai.session.time-to-live` default 60 dias, mas nada chama `deleteExpiredSessions`; sessão não expira sozinha (ok, conversas não expiram hoje).
- Cancelamento: `after()` roda só em `doOnComplete`; user gravado no `before()` fica órfão.

## Open Questions

- `GET` com `lastN`: `lastN` do EventFilter estende até o início do turno; confirmar janela desejada (ex.: 10).
- Ordenação do GET: usar `seq` (ordem do log); `createdAt` do contrato vem de `SessionEvent.getTimestamp()` (TIMESTAMP sem timezone: confirmar interpretação UTC).
