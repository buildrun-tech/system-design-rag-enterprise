## Context

`ChatClientConfig` registra `DateTimeTools` via `ToolCallbacks.from(...)` embrulhado em `EventingToolCallback` (eventos start/end/error no SSE). `ToolMessages` guarda textos pt-BR por tool. Tika (`spring-ai-tika-document-reader`) já está no pom. Não há HTTP client no código; `RestClient` vem com `spring-boot-starter-webmvc`. `core` não pode depender de Spring (ArchUnit). O backend roda no ECS, então SSRF contra metadata (`169.254.169.254`) e VPC é o risco principal.

## Goals / Non-Goals

**Goals:**
- Agente lê URL pública (HTML, Markdown, texto, JSON) e responde com base nela.
- Guardrails mínimos por denylist contra SSRF.
- Toda falha vira mensagem de erro clara em pt-BR devolvida ao LLM, sem exceção vazando.

**Non-Goals:**
- Busca na web, ingestão como source, PDF, JS rendering, allowlist, toggle por conversa, cache, respeito a robots.txt.
- Defesa completa contra DNS rebinding (ver Riscos).

## Decisions

**1. Porta + adapter, tool fina.** `WebContentPort.fetch(String url)` em `core/port/out` retorna `WebContentResult`. Adapter em `adapter/out/web/HttpWebContentAdapter`. `WebFetchTool` (`adapter/out/ai/tool`) só chama a porta e formata a string. Alternativa: tudo na tool, como `DateTimeTools`. Rejeitada: guarda SSRF precisa de teste unitário sem LLM e a lógica de rede não pertence à tool.

**2. Resultado tipado, não exceção.** `WebContentResult` é sealed: `Success(content, truncated)` | `Failure(Reason, message)`. `Reason`: `INVALID_URL`, `BLOCKED_HOST`, `TIMEOUT`, `HTTP_ERROR`, `UNSUPPORTED_TYPE`, `TOO_LARGE`, `EMPTY_CONTENT`, `NETWORK_ERROR`. Adapter captura `RuntimeException`/`IOException` e mapeia. Assim `EventingToolCallback` só emite `error` para falha inesperada; falha esperada vai como texto ao LLM. Alternativa: lançar exceção. Rejeitada: o evento SSE `error` assustaria o usuário por algo normal (404), e o LLM não receberia o motivo.

**3. Formato de retorno ao LLM.**
- Sucesso: `<conteudo_web url="..." truncado="true|false">\n{texto}\n</conteudo_web>`.
- Falha: `ERRO: {mensagem pt-BR}` (ex.: `ERRO: O servidor respondeu 404 (página não encontrada).`).
O delimitador marca o conteúdo como dado (mitigação básica de prompt injection). Instrução no `description` da `@Tool` pede para tratar o conteúdo como dado e informar o usuário em caso de `ERRO:`.

**4. Denylist (`UrlGuard`).** Valida: scheme `http`/`https`; host presente; resolve via `InetAddress.getAllByName` e bloqueia se **qualquer** endereço for loopback, any-local, site-local, link-local, multicast ou ULA IPv6 (`fc00::/7`); bloqueia nomes `localhost` e `*.internal`, `*.local`. Usa `isLoopbackAddress/isSiteLocalAddress/isLinkLocalAddress/isAnyLocalAddress/isMulticastAddress` do JDK (sem lib). Alternativa: allowlist de domínios. Rejeitada: mata o caso "qualquer URL colada".

**5. Redirects manuais.** `HttpClient` com `Redirect.NEVER` (via `JdkClientHttpRequestFactory`). Loop de até 3 hops; cada `Location` passa de novo pelo `UrlGuard`. Sem isso, um site público redireciona para `169.254.169.254`.

**6. Limites.** Connect 3 s, read 10 s, corpo máx. 1 MiB (leitura em stream com corte; excedeu → `TOO_LARGE`), texto devolvido máx. 20 000 chars (excedeu → corta e `truncado="true"`). Constantes no adapter; sem config externa (YAGNI).

**7. Content-types.** Aceita `text/html`, `text/plain`, `text/markdown`, `application/json`; o resto → `UNSUPPORTED_TYPE` com o tipo recebido na mensagem. HTML → texto via `TikaDocumentReader(ByteArrayResource)`; demais decodificados em UTF-8 (ou charset do header). Texto vazio após extração → `EMPTY_CONTENT` ("página sem texto legível, possivelmente renderizada por JavaScript"). Alternativa: jsoup. Adiada: sem dependência nova até a qualidade do Tika mostrar problema.

**8. Registro.** `ChatClientConfig` passa a registrar `WebFetchTool` junto de `DateTimeTools` em `EventingToolCallback.wrap(...)`. `WebFetchTool` vira bean/instância recebendo a porta. `ToolMessages` ganha `fetchUrl`: "Lendo página da web" / "Página lida" / "Não foi possível ler a página".

## Risks / Trade-offs

- [DNS rebinding: host resolve para IP público na validação e privado na conexão] → Risco residual aceito (guardrail mínimo pedido). Mitigação futura: conectar no IP validado com `Host`/SNI preservados ou resolver customizado. Marcar com comentário `ponytail:` no `UrlGuard`.
- [Prompt injection via conteúdo da página] → Delimitador + instrução na description; não elimina o risco.
- [Quiz compartilha o `ChatClient` e herda a tool] → Aceito; revisitar se quiz passar a registrar tools por request.
- [Páginas SPA voltam vazias] → `EMPTY_CONTENT` explica ao usuário.
- [Tika traz nav/footer junto] → Ruído tolerado; trocar por jsoup se atrapalhar.
- [Tool consome tokens do contexto] → Teto de 20 000 chars.

## Open Questions

- Nenhuma bloqueante. Toggle por conversa e allowlist ficam para change futuro se necessário.
