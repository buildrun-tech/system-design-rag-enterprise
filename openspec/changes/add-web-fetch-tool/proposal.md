## Why

O agente Spring AI só enxerga documentos do notebook e a data atual. Quando o usuário cola uma URL no chat ("resuma essa página"), o agente não consegue ler. Falta uma tool que busque conteúdo web (HTML, Markdown, texto) e devolva ao LLM.

## What Changes

- Nova tool `fetchUrl(url)` registrada no `ChatClient`, no mesmo padrão de `DateTimeTools` (`@Tool` + `EventingToolCallback`), emitindo eventos start/end/error no SSE.
- Nova porta de saída `WebContentPort` em `core/port/out` e adapter `adapter/out/web` com `RestClient`. A tool só delega.
- Guardrails mínimos: só `http`/`https`; denylist de hosts/IPs (loopback, privados, link-local/metadata AWS `169.254.169.254`, `localhost`); IP validado após resolver DNS; redirects seguidos manualmente com revalidação; timeout; limite de bytes baixados; limite de caracteres devolvidos.
- Content-types aceitos: `text/html`, `text/plain`, `text/markdown`, `application/json`. HTML vira texto via Tika (já no pom); os demais passam direto.
- **Erros explícitos**: toda falha vira mensagem curta em português devolvida ao LLM (URL inválida, host bloqueado, timeout, HTTP 4xx/5xx, tipo não suportado, conteúdo grande demais/vazio), sem lançar exceção. O LLM explica o motivo ao usuário.
- Conteúdo devolvido vem delimitado como dado não confiável (mitigação básica de prompt injection).
- Entrada em `ToolMessages` com label/ok/erro em pt-BR.

Fora de escopo: busca na web, ingestão da página como source do notebook, PDF, páginas renderizadas por JS, allowlist de domínios, toggle por conversa.

## Capabilities

### New Capabilities
- `web-fetch-tool`: tool do agente para buscar e ler conteúdo de URLs públicas, com denylist de destinos e mensagens de erro explícitas quando o conteúdo não pode ser consumido.

### Modified Capabilities
<!-- nenhuma: eventos de tool já cobertos por tool-call-events -->

## Impact

- Código: `core/port/out/WebContentPort`, `adapter/out/web/*` (novo), `adapter/out/ai/tool/WebFetchTool` (novo), `ToolMessages`, `ChatClientConfig`.
- Dependências: nenhuma nova (`RestClient` do Spring Boot, Tika já presente).
- Segurança: nova superfície SSRF no backend ECS; coberta pela denylist e validação de IP pós-DNS.
- Quiz compartilha o `ChatClient`, então também enxerga a tool (aceito por ora).
- Frontend: nenhuma mudança; eventos de tool existentes já exibem a nova tool.
