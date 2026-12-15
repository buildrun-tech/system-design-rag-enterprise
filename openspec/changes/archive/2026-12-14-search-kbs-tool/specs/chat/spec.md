## MODIFIED Requirements

### Requirement: Enviar mensagem e receber resposta via SSE
O sistema SHALL aceitar mensagens do usuário e retornar a resposta do LLM como stream de tokens via SSE (Server-Sent Events), buscando nos documentos apenas quando o LLM acionar a tool `search_kbs`.

#### Scenario: Mensagem respondida com busca nos documentos
- **WHEN** um usuário envia `POST /conversations/{id}/messages` com uma pergunta sobre os documentos
- **THEN** o sistema chama o LLM provider (streaming) com a tool `search_kbs` disponível
- **AND** retorna `200 OK` com `Content-Type: text/event-stream`
- **AND** cada token é enviado como `data: {"token": "..."}` via SSE
- **AND** ao finalizar, envia `data: {"done": true, "messageId": "...", "sources": [...]}` e fecha o stream

#### Scenario: Mensagem respondida sem busca
- **WHEN** o LLM responde sem acionar `search_kbs`
- **THEN** o stream não contém `toolCall` de busca
- **AND** o evento `done` não lista fontes de documento

#### Scenario: Mensagem sem sources ativas ou READY
- **WHEN** um usuário envia mensagem em uma conversa sem sources ativas com status READY
- **THEN** o sistema responde via LLM sem a tool de busca
- **AND** o LLM é informado de que não há fontes disponíveis

## ADDED Requirements

### Requirement: Resultado da busca fora do histórico visível
O sistema MUST NOT expor chunks ou mensagens de tool de `search_kbs` em `GET /conversations/{id}/messages`, e SHALL enviar como histórico os últimos 20 eventos da sessão, preservando turnos inteiros.

#### Scenario: Recarregar conversa que usou busca
- **WHEN** o usuário reabre uma conversa em que houve `search_kbs`
- **THEN** apenas mensagens de usuário e assistente são retornadas, com suas `sources`
