## 1. Upgrade Spring AI

- [x] 1.1 Subir `spring-ai.version` para `2.1.0` no `app/backend-api/pom.xml` e conferir versão de Spring Boot exigida
- [x] 1.2 `rtk mvn test` verde após upgrade (corrigir breaking changes de OpenAI starter, RAG, `extraBody`)

## 2. Spike do Session API

- [x] 2.1 Ler `session/concepts`, `session/jdbc`, `session/extending` e registrar no design: DDL, metadata por evento, leitura por event id, delete de sessão
- [x] 2.2 Spike: `SessionMemoryAdvisor` + `RetrievalAugmentationAdvisor` em stream; confirmar que o evento gravado é a pergunta original e que o `CompressionQueryTransformer` vê o histórico; fixar a ordem
- [x] 2.3 Verificar comportamento em cancelamento de stream; decidir onde ficam `sources` e `messageId` (atualizar design.md)

## 3. Persistência

- [x] 3.1 Adicionar `spring-ai-starter-model-session-jdbc`; `initialize-schema=never`
- [x] 3.2 Migration `V7`: criar tabelas do Session e `DROP TABLE tb_conversation_messages`
- [x] 3.3 Teste de integração (Testcontainers) sobe com a migration e as tabelas do Session existem

## 4. Chat com advisor de memória

- [x] 4.1 Configurar `SessionAdvisors`/`SessionMemoryAdvisor` (janela via `EventFilter.lastN`), aplicado por request no adapter, não no bean `chatClient` default
- [x] 4.2 `ChatCompletionPort.stream(conversationId, question, sourceIds, listener)`; remover `history` e `ConversationHistoryMapper` (+ teste)
- [x] 4.3 `SendMessageUseCase`: remover `findTop10` e gravação manual; manter apenas validação de ownership, sources ativas e eventos SSE
- [x] 4.4 Garantir `sources` e `messageId` no SSE `done` conforme decisão da tarefa 2.3
- [ ] 4.5 Teste: quiz não cria sessão

## 5. Leitura e exclusão

- [x] 5.1 Novo port de saída `ConversationHistoryPort` + adapter sobre `SessionService` (listar mensagens, primeira mensagem)
- [x] 5.2 `ListMessagesUseCase` e `ListConversationsUseCase` (preview) usam o novo port
- [x] 5.3 Delete de conversa remove a sessão
- [x] 5.4 Verificar que o JSON de `GET /messages` mantém o contrato do frontend (`id`, `role`, `content`, `sources`, `createdAt`)

## 6. Remoção do legado

- [x] 6.1 Remover `ConversationMessageRepositoryPort`, adapter, `ConversationMessageJpaEntity`, `ConversationMessageJpaRepository`, `ConversationMessageMapper` e wiring em `ChatUseCaseConfig`/`CrudUseCaseConfig`
- [x] 6.2 Adaptar/remover testes: `SendMessageUseCaseTest`, `ConversationUseCasesTest`, `CascadeDeleteTest`, `CrudPersistenceMappersTest`, `ConversationMessageApiIntegrationTest`
- [x] 6.3 Ajustar `Conversation.append`/`ConversationMessage` se ficarem sem uso; ArchUnit verde

## 7. Docs e verificação

- [ ] 7.1 Atualizar `DOMAIN.md` (ERD/DDL), `ARCHITECTURE.md` e `API.md`
- [ ] 7.2 `rtk mvn clean install` verde; fluxo manual: enviar 2 mensagens, recarregar página, histórico e sources aparecem; excluir conversa
