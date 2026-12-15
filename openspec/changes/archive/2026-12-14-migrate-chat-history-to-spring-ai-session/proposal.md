## Why

Histórico de conversa é gerido à mão: `SendMessageUseCase` lê `findTop10`, `ConversationHistoryMapper` monta o prompt, e `tb_conversation_messages` é gravada manualmente. Spring AI 2.1 traz o Session API (`SessionMemoryAdvisor` + repositório JDBC), que faz load/append do histórico dentro do `ChatClient`. Manter as duas coisas duplica dado e código.

## What Changes

- Subir Spring AI de `2.0.0` para `2.1.0` (BOM) e validar compatibilidade com o Spring Boot atual.
- Adicionar `spring-ai-starter-model-session-jdbc`; tabelas do Session criadas por migration Flyway (sem `initialize-schema`).
- Configurar `SessionMemoryAdvisor` (via `SessionAdvisors`) no fluxo de chat, usando o `conversationId` como session id.
- `GET /conversations/{id}/messages` passa a ler da tabela do Session. Fonte única de histórico.
- Remover lógica manual de histórico: `ConversationHistoryMapper`, `findTop10...`, parâmetro `history` de `ChatCompletionPort.stream`, escrita manual de mensagens em `SendMessageUseCase`.
- **BREAKING**: `tb_conversation_messages`, `ConversationMessageRepositoryPort` e adapter/entity/mapper JPA são removidos. Conversas existentes não são migradas (sem backfill).
- Delete de conversa também apaga a sessão correspondente.
- `preview` de `GET /notebooks/{id}/conversations` passa a vir da primeira mensagem da sessão.

## Capabilities

### New Capabilities

### Modified Capabilities
- `chat`: requisito "Histórico de conversa persistido" e "Buscar mensagens de uma conversa" passam a usar o Session API como fonte única; contexto do prompt vem do advisor, não de consulta manual.

## Impact

- `app/backend-api/pom.xml` (BOM 2.1.0, novo starter).
- `config/ChatClientConfig`, `adapter/out/ai/OpenAiChatCompletionAdapter`, `core/usecase/conversation/SendMessageUseCase`, `ListMessagesUseCase`, `ListConversationsUseCase`, `core/port/out/ai/ChatCompletionPort`, `ChatUseCaseConfig`/`CrudUseCaseConfig`.
- Remoção de `adapter/out/persistence/*ConversationMessage*` e testes associados (`CascadeDeleteTest`, `CrudPersistenceMappersTest`, `ConversationUseCasesTest`, `SendMessageUseCaseTest`, `ConversationMessageApiIntegrationTest` a adaptar).
- Nova migration `V7` (criar tabelas do Session, dropar `tb_conversation_messages`).
- Contrato REST de `GET /messages` e do evento SSE `done` deve ser preservado (ver design: `sources` e `messageId`).
