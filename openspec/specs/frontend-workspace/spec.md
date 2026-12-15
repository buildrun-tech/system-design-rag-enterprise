## Purpose

Fornecer o workspace de um notebook, exibindo suas sources e a conversa com o assistente, incluindo envio de mensagens e recebimento de respostas em streaming via SSE.

## Requirements




### Requirement: Listagem de sources do notebook
O sistema SHALL exibir, no painel "sources" da Tela 3, as sources do notebook obtidas de `GET /api/v1/notebooks/{notebookId}/sources`, incluindo seu status de processamento.

#### Scenario: Notebook com sources
- **WHEN** o usuário abre o workspace de um notebook com sources cadastradas
- **THEN** o sistema lista cada source com nome e indicação visual do status (`PENDING`/`PROCESSING`/`READY`/`FAILED`)

#### Scenario: Notebook sem sources
- **WHEN** o usuário abre o workspace de um notebook sem sources
- **THEN** o sistema exibe o painel de sources vazio sem erro

### Requirement: Conversa e histórico de mensagens
O sistema SHALL exibir o histórico de mensagens da conversa ativa do notebook, obtido de `GET /api/v1/conversations/{conversationId}/messages`.

#### Scenario: Primeiro acesso ao workspace sem conversa existente
- **WHEN** o usuário abre o workspace de um notebook que ainda não tem conversa
- **THEN** o sistema cria uma conversa via `POST /api/v1/notebooks/{notebookId}/conversations` (todas as sources `READY` ativas) antes de exibir o chat

#### Scenario: Workspace com histórico existente
- **WHEN** o usuário abre o workspace de um notebook com conversa e mensagens prévias
- **THEN** o sistema exibe as mensagens em ordem cronológica, diferenciando remetente (`user`/`assistant`)

### Requirement: Envio de mensagem com resposta em streaming
O sistema SHALL enviar mensagens do usuário via `POST /api/v1/conversations/{conversationId}/messages` e renderizar a resposta do assistente token a token conforme o stream SSE chega, formatando o conteúdo como markdown (negrito, listas, código, links, quebras de linha) e exibindo indicação visual de carregamento enquanto nenhum token chegou.

#### Scenario: Envio de mensagem
- **WHEN** o usuário digita uma mensagem e aciona o envio
- **THEN** o sistema adiciona a mensagem do usuário à lista imediatamente e abre a conexão SSE autenticada para receber a resposta

#### Scenario: Aguardando primeira resposta
- **WHEN** a mensagem do assistente foi criada e nenhum token chegou ainda
- **THEN** o sistema exibe um spinner na bolha da mensagem do assistente

#### Scenario: Recebendo tokens do stream
- **WHEN** o servidor envia eventos `data: {"token": "..."}`
- **THEN** o sistema concatena os tokens na mensagem do assistente em construção, renderizando o conteúdo acumulado como markdown em tempo real

#### Scenario: Fim do stream
- **WHEN** o servidor envia `data: {"done": true, "messageId": "..."}`
- **THEN** o sistema finaliza a mensagem do assistente como concluída

#### Scenario: Erro durante o stream
- **WHEN** o servidor envia `data: {"error": "STREAM_ERROR"}` ou a conexão falha
- **THEN** o sistema exibe indicação de erro na mensagem e permite tentar reenviar

### Requirement: Upload de arquivo como source
O sistema SHALL permitir ao usuário selecionar um arquivo via file picker nativo e enviá-lo como source do notebook via `POST /api/v1/notebooks/{notebookId}/sources` (multipart), adicionando a source retornada (status `PENDING`) à lista imediatamente.

#### Scenario: Upload bem-sucedido
- **WHEN** o usuário seleciona um arquivo no input de upload
- **THEN** o sistema envia o arquivo via multipart e insere a source retornada, em status `PENDING`, no topo da lista de sources

#### Scenario: Upload rejeitado pelo backend
- **WHEN** o backend responde com erro (`400`, `404`, `415`) ao tentar criar a source
- **THEN** o sistema exibe uma mensagem de erro inline e não adiciona nenhuma source à lista

### Requirement: Atualização de status de source via polling
O sistema SHALL consultar `GET /api/v1/notebooks/{notebookId}/sources` a cada 3 segundos enquanto houver ao menos uma source em status `PENDING` ou `PROCESSING`, atualizando o status exibido, e SHALL parar de consultar quando nenhuma source estiver mais `PENDING`/`PROCESSING`.

#### Scenario: Source concluindo processamento
- **WHEN** uma source em `PROCESSING` passa a `READY` no backend
- **THEN** o próximo ciclo de polling atualiza o badge de status da source para `READY` sem exigir reload da página

#### Scenario: Nenhuma source pendente
- **WHEN** todas as sources do notebook estão em `READY` ou `FAILED`
- **THEN** o sistema não faz requisições periódicas de status

### Requirement: Remoção de source
O sistema SHALL permitir deletar uma source via `DELETE /api/v1/notebooks/{notebookId}/sources/{sourceId}`, removendo-a da lista local de forma otimista e revertendo a remoção caso a chamada falhe.

#### Scenario: Delete bem-sucedido
- **WHEN** o usuário aciona o botão de deletar em uma source
- **THEN** o sistema remove a source da lista imediatamente e a chamada `DELETE` é feita em paralelo

#### Scenario: Delete falha no backend
- **WHEN** a chamada `DELETE` retorna erro
- **THEN** o sistema reinsere a source na mesma posição da lista e exibe mensagem de erro inline

### Requirement: Navegação de volta para a lista de notebooks
O sistema SHALL exibir um botão "voltar" no workspace que navega para a tela de listagem de notebooks (`/notebooks`).

#### Scenario: Usuário aciona voltar
- **WHEN** o usuário clica no botão "voltar" no workspace
- **THEN** o sistema navega para `/notebooks`

### Requirement: Criação e troca de conversa dentro do notebook
O sistema SHALL permitir criar uma nova conversa dentro do notebook atual via `POST /api/v1/notebooks/{notebookId}/conversations` e trocar entre conversas existentes, obtidas via `GET /api/v1/notebooks/{notebookId}/conversations`.

#### Scenario: Criar novo chat
- **WHEN** o usuário aciona "novo chat" no workspace
- **THEN** o sistema cria uma nova conversa, torna-a a conversa ativa e exibe o chat vazio

#### Scenario: Trocar para conversa existente
- **WHEN** o usuário seleciona outra conversa no seletor de conversas
- **THEN** o sistema torna essa conversa a ativa e carrega seu histórico via `GET /api/v1/conversations/{conversationId}/messages`

#### Scenario: Trocar de conversa durante streaming ativo
- **WHEN** o usuário troca de conversa enquanto uma resposta ainda está sendo recebida via SSE
- **THEN** o sistema encerra a conexão SSE em andamento antes de carregar a nova conversa

### Requirement: Timeline de tool calls durante o streaming
O sistema SHALL exibir, na mensagem do assistente em construção e acima do texto, uma timeline vertical com as tool calls recebidas via eventos SSE `toolCall`, em ordem de chegada, diferenciando em andamento, concluída e com erro.

#### Scenario: Tool em andamento
- **WHEN** o servidor envia `data: {"toolCall": {"id": "...", "name": "...", "status": "start"}}`
- **THEN** o sistema adiciona um item à timeline com marcador de execução e o offset (`+N.NNs`) desde o início do stream

#### Scenario: Tool concluída
- **WHEN** o servidor envia `toolCall` com `status: "end"` e o mesmo `id`
- **THEN** o sistema atualiza o item existente para concluído, exibindo `durationMs`, sem criar um segundo item e sem alterar o offset do start

#### Scenario: Tool com erro
- **WHEN** o servidor envia `toolCall` com `status: "error"`
- **THEN** o sistema atualiza o item para erro, e a mensagem do assistente segue normalmente

#### Scenario: Múltiplas tools
- **WHEN** o stream contém mais de uma tool call
- **THEN** a timeline lista cada uma na ordem de chegada, ligadas por uma linha vertical

#### Scenario: Tool call não persiste no histórico
- **WHEN** o usuário reabre uma conversa com mensagens prévias
- **THEN** o sistema não exibe timeline nas mensagens carregadas

### Requirement: Dev mode para inspeção de SSE
O sistema SHALL oferecer um dev mode, ativável por um botão na barra do chat, que exibe um painel com o log bruto do stream SSE da última mensagem enviada.

#### Scenario: Ativar dev mode
- **WHEN** o usuário aciona o botão DEV
- **THEN** o sistema exibe o painel de log abaixo das mensagens e marca o botão como ativo
- **AND** a preferência é lembrada no navegador entre sessões (sem falhar se o armazenamento estiver indisponível)

#### Scenario: Log do stream
- **WHEN** o usuário envia uma mensagem com o dev mode ativo
- **THEN** o painel lista, com o tempo decorrido (`+N.NNNs`), a abertura da conexão (status HTTP e content-type), cada evento SSE com o `data` bruto, erros e o fechamento
- **AND** os eventos `toolCall` aparecem destacados

#### Scenario: Log sempre coletado
- **WHEN** o dev mode é ativado depois do envio da mensagem
- **THEN** o painel exibe o log completo daquele stream

#### Scenario: Nova mensagem
- **WHEN** o usuário envia uma nova mensagem
- **THEN** o log anterior é substituído pelo do novo stream

#### Scenario: Limpar e copiar
- **WHEN** o usuário aciona Limpar ou Copiar no painel
- **THEN** o log é esvaziado, ou copiado como texto para a área de transferência

#### Scenario: Detalhe na timeline
- **WHEN** o dev mode está ativo
- **THEN** cada item da timeline exibe também o `name` técnico da tool e o início do `id`

#### Scenario: Dev mode desativado
- **WHEN** o dev mode está desativado
- **THEN** o painel e os detalhes técnicos não são exibidos
