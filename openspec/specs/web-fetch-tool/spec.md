## Purpose

TBD - created by syncing change add-web-fetch-tool.

## Requirements



### Requirement: Agente lê conteúdo de URLs
O sistema SHALL expor ao agente a tool `fetchUrl(url)`, que busca o conteúdo da URL via HTTP GET e o devolve como texto ao LLM.

#### Scenario: Página HTML lida com sucesso
- **WHEN** o agente chama `fetchUrl` com uma URL pública que responde `200 text/html`
- **THEN** a tool devolve o texto extraído do HTML dentro de `<conteudo_web url="..." truncado="false">...</conteudo_web>`

#### Scenario: Markdown ou texto puro
- **WHEN** a URL responde `200` com `text/markdown`, `text/plain` ou `application/json`
- **THEN** a tool devolve o corpo decodificado sem conversão, no mesmo formato delimitado

#### Scenario: Conteúdo acima do limite de texto
- **WHEN** o texto extraído excede 20 000 caracteres
- **THEN** a tool devolve os primeiros 20 000 caracteres com `truncado="true"`

### Requirement: Denylist de destinos
O sistema SHALL recusar URLs cujo destino seja interno ou não HTTP(S), sem realizar a requisição.

#### Scenario: Scheme não suportado
- **WHEN** a URL usa scheme diferente de `http` ou `https` (ex.: `file://`, `ftp://`)
- **THEN** a tool devolve `ERRO:` informando que só http/https são suportados

#### Scenario: Host resolve para endereço bloqueado
- **WHEN** o host resolve para qualquer endereço loopback, privado, link-local (incluindo `169.254.169.254`), any-local, multicast ou IPv6 ULA
- **THEN** a tool devolve `ERRO:` informando que o destino não é permitido e nenhuma requisição é enviada

#### Scenario: Nome de host bloqueado
- **WHEN** o host é `localhost` ou termina em `.internal` ou `.local`
- **THEN** a tool devolve `ERRO:` informando que o destino não é permitido

#### Scenario: Redirect para destino bloqueado
- **WHEN** um servidor público responde redirect cujo `Location` aponta para destino bloqueado
- **THEN** a tool devolve `ERRO:` de destino não permitido e não segue o redirect

#### Scenario: Excesso de redirects
- **WHEN** a cadeia de redirects passa de 3 hops
- **THEN** a tool devolve `ERRO:` informando excesso de redirecionamentos

### Requirement: Erros explícitos ao agente
O sistema SHALL devolver ao LLM uma mensagem de erro em português, iniciada por `ERRO:`, sempre que o conteúdo não puder ser consumido, sem lançar exceção ao agente.

#### Scenario: URL malformada
- **WHEN** o argumento `url` é vazio ou não é uma URL válida
- **THEN** a tool devolve `ERRO:` informando que a URL é inválida

#### Scenario: Resposta HTTP de erro
- **WHEN** o servidor responde 4xx ou 5xx
- **THEN** a tool devolve `ERRO:` com o status recebido

#### Scenario: Timeout ou falha de rede
- **WHEN** a conexão excede 3 s, a leitura excede 10 s, ou o host não resolve ou recusa conexão
- **THEN** a tool devolve `ERRO:` descrevendo a falha (tempo esgotado ou servidor inacessível)

#### Scenario: Tipo de conteúdo não suportado
- **WHEN** o `Content-Type` não é `text/html`, `text/plain`, `text/markdown` nem `application/json`
- **THEN** a tool devolve `ERRO:` informando o tipo recebido e que ele não é suportado

#### Scenario: Corpo grande demais
- **WHEN** o corpo baixado excede 1 MiB
- **THEN** a tool interrompe a leitura e devolve `ERRO:` informando que o conteúdo é grande demais

#### Scenario: Página sem texto legível
- **WHEN** a extração resulta em texto vazio
- **THEN** a tool devolve `ERRO:` informando que a página não tem texto legível, possivelmente renderizada por JavaScript

### Requirement: Eventos de progresso da tool
O sistema SHALL emitir eventos start/end/error da tool `fetchUrl` pelo mecanismo de eventos de tool existente, com textos em português.

#### Scenario: Leitura concluída
- **WHEN** o agente executa `fetchUrl`
- **THEN** o SSE recebe evento `start` com label "Lendo página da web" e evento `end` com mensagem "Página lida"
