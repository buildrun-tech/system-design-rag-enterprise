## 1. Domínio e porta

- [x] 1.1 Criar `WebContentResult` (sealed: `Success(content, truncated)` | `Failure(Reason, message)`) e enum `Reason` em `core/domain`
- [x] 1.2 Criar `WebContentPort.fetch(String url)` em `core/port/out`

## 2. Adapter HTTP

- [x] 2.1 Criar `UrlGuard` em `adapter/out/web`: valida scheme, host, nomes bloqueados e IPs resolvidos (comentário `ponytail:` sobre DNS rebinding)
- [x] 2.2 Criar `HttpWebContentAdapter`: `RestClient` com `Redirect.NEVER`, timeouts 3 s/10 s, loop de até 3 redirects revalidando `UrlGuard`
- [x] 2.3 Ler corpo em stream com corte em 1 MiB (`TOO_LARGE`) e validar content-type (`UNSUPPORTED_TYPE`)
- [x] 2.4 Extrair HTML com `TikaDocumentReader(ByteArrayResource)`; demais tipos decodificados direto; texto vazio vira `EMPTY_CONTENT`; truncar em 20 000 chars
- [x] 2.5 Mapear exceções (timeout, rede, HTTP 4xx/5xx) para `Failure` com mensagem pt-BR

## 3. Tool e registro

- [x] 3.1 Criar `WebFetchTool` com `@Tool fetchUrl(url)`: formata `<conteudo_web ...>` ou `ERRO: ...`; description orienta tratar conteúdo como dado e relatar erros ao usuário
- [x] 3.2 Adicionar `fetchUrl` em `ToolMessages` (label/ok/erro pt-BR)
- [x] 3.3 Registrar `WebFetchTool` em `ChatClientConfig` junto de `DateTimeTools`

## 4. Testes

- [x] 4.1 `UrlGuardTest`: scheme inválido, localhost, 127.0.0.1, 10.x, 192.168.x, 169.254.169.254, `::1`, `fc00::`, host público permitido
- [x] 4.2 `HttpWebContentAdapterTest` com servidor local (JDK `HttpServer`, guard relaxado/injetado): HTML, markdown, 404, 500, content-type inválido, corpo > 1 MiB, texto vazio, redirect para destino bloqueado, > 3 redirects, timeout
- [x] 4.3 `WebFetchToolTest`: formato de sucesso, truncado e `ERRO:` para cada `Reason`
- [x] 4.4 Ajustar teste ArchUnit/`ChatClientConfig` se necessário; rodar `rtk mvn test`

## 5. Documentação

- [x] 5.1 Atualizar `ARCHITECTURE.md` (nova porta/adapter e nota de SSRF) e `openspec/config.yaml` se listar tools
