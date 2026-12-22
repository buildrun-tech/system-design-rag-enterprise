## ADDED Requirements

### Requirement: Layout do workspace em três áreas
O workspace SHALL ocupar toda a janela com topo, painel Fontes à esquerda, chat no centro e painel Estúdio à direita. Cada área SHALL rolar de forma independente, com topo e campo de mensagem sempre visíveis.

#### Scenario: Conversa longa
- **WHEN** as mensagens excedem a altura disponível
- **THEN** só a área de mensagens rola, e o campo de mensagem permanece visível

#### Scenario: Recolher painel
- **WHEN** o usuário recolhe o painel Fontes ou Estúdio
- **THEN** o chat ocupa o espaço liberado
- **AND** permanece visível um botão para reabrir o painel

#### Scenario: Largura média
- **WHEN** a janela tem entre 768px e 1199px
- **THEN** Fontes aparece como coluna e Estúdio como gaveta fechada

#### Scenario: Largura pequena
- **WHEN** a janela tem menos de 768px
- **THEN** o chat ocupa a tela, e Fontes e Estúdio abrem como gavetas por botões no topo

#### Scenario: Fechar gaveta
- **WHEN** uma gaveta está aberta e o usuário pressiona Esc, clica fora ou aciona o botão de fechar
- **THEN** a gaveta fecha, sai da ordem de tabulação e o foco volta ao botão que a abriu

### Requirement: Boas-vindas em conversa vazia
O chat SHALL exibir uma mensagem de boas-vindas quando a conversa ativa não tiver mensagens, com o próximo passo adequado ao estado das fontes.

#### Scenario: Sem fonte pronta
- **WHEN** a conversa está vazia e nenhuma fonte está `READY`
- **THEN** o chat convida a adicionar documentos ou links e oferece o botão "Adicionar fontes"

#### Scenario: Com fonte pronta
- **WHEN** a conversa está vazia e há fonte `READY`
- **THEN** o chat convida o usuário a perguntar sobre suas fontes

#### Scenario: Histórico carregando
- **WHEN** as mensagens ainda estão sendo carregadas
- **THEN** o sistema exibe o esqueleto, e não as boas-vindas

## MODIFIED Requirements

### Requirement: Listagem de sources do notebook
O sistema SHALL exibir, no painel "Fontes" da Tela 3, as sources do notebook, com a quantidade de fontes prontas no título, ícone por tipo (arquivo ou link) e estado em linguagem de usuário final.

#### Scenario: Notebook com sources
- **WHEN** o usuário abre o workspace de um notebook com sources cadastradas
- **THEN** o sistema lista cada source com nome e ícone de arquivo (`FILE`) ou de link (`URL`)
- **AND** sources `PENDING` exibem "Na fila…" e `PROCESSING` exibem "Lendo o conteúdo…", com barra de atividade
- **AND** sources `READY` não exibem selo de status

#### Scenario: Notebook sem sources
- **WHEN** o usuário abre o workspace de um notebook sem sources
- **THEN** o painel exibe "As fontes salvas vão aparecer aqui" e uma orientação para adicionar arquivos ou links

#### Scenario: Preparo demorado
- **WHEN** há ao menos uma source `PENDING` ou `PROCESSING`
- **THEN** o painel exibe uma única vez "Isso pode levar alguns minutos."

#### Scenario: Nome longo
- **WHEN** o nome da source não cabe na linha, como no nome padrão de um link
- **THEN** o texto é truncado, com o nome completo disponível em `title`

### Requirement: Popup para adicionar source
O workspace SHALL oferecer, pelo botão "Adicionar fontes", um popup com envio de arquivo (PDF, DOCX, Markdown) ou de link `https`. O link SHALL ser enviado via `POST /api/v1/notebooks/{notebookId}/sources` como `application/json`, com `type: "URL"` e `url`.

#### Scenario: Adicionar link
- **WHEN** o usuário informa um link e confirma
- **THEN** o sistema envia `{"type": "URL", "url": "<link sem espaços nas pontas>"}`
- **AND** após o `202`, o popup fecha e a source aparece no topo da lista como "Na fila…"

#### Scenario: Link com formato inválido
- **WHEN** o usuário confirma um link vazio, malformado ou que não começa com `https://`
- **THEN** o popup sinaliza o campo e não envia a requisição

#### Scenario: Link recusado pela API
- **WHEN** a API responde erro ao adicionar o link
- **THEN** o popup continua aberto, preserva o link digitado e mostra a mensagem amigável do erro
- **AND** para `INVALID_URL`, a mensagem é "Informe um link https válido."

#### Scenario: Envio em andamento
- **WHEN** um arquivo ou link está sendo enviado
- **THEN** os controles de envio ficam desabilitados, com o indicador de progresso no item que está sendo enviado

#### Scenario: Popup fechado durante o envio
- **WHEN** o usuário fecha o popup antes da resposta
- **THEN** o envio continua, com o progresso do arquivo visível no painel Fontes
- **AND** o resultado aparece no painel: a source em caso de sucesso, ou a mensagem em caso de erro

#### Scenario: Orientação sobre conversas existentes
- **WHEN** o popup está aberto
- **THEN** ele informa que, para usar novas fontes, é preciso começar uma nova conversa

### Requirement: Motivo da falha visível
A lista de fontes SHALL mostrar, em texto, o `errorMessage` de cada source `FAILED`, com ícone de alerta e a opção de remover a fonte.

#### Scenario: Ingestão com falha
- **WHEN** o polling retorna uma source `FAILED`
- **THEN** o motivo aparece junto ao item, sem depender de hover
- **AND** o valor do enum e o `errorCode` não são exibidos

#### Scenario: Falha sem motivo
- **WHEN** uma source `FAILED` vem sem `errorMessage`
- **THEN** o item exibe "Não foi possível preparar esta fonte."

### Requirement: Envio de mensagem com resposta em streaming
O sistema SHALL enviar mensagens do usuário via `POST /api/v1/conversations/{conversationId}/messages` e renderizar a resposta do assistente token a token conforme o stream SSE chega, formatando o conteúdo como markdown (negrito, listas, código, links, quebras de linha) e exibindo indicação visual de carregamento enquanto nenhum token chegou. Enquanto uma resposta estiver em andamento, o sistema SHALL bloquear novo envio na mesma conversa.

#### Scenario: Envio de mensagem
- **WHEN** o usuário digita uma mensagem e aciona o envio
- **THEN** o sistema adiciona a mensagem do usuário à lista imediatamente e abre a conexão SSE autenticada para receber a resposta

#### Scenario: Envio durante resposta
- **WHEN** uma resposta está em andamento
- **THEN** o botão de envio fica desabilitado e Enter não envia
- **AND** o usuário pode continuar digitando, sem perder o texto

#### Scenario: Aguardando primeira resposta
- **WHEN** a mensagem do assistente foi criada e nenhum token chegou ainda
- **THEN** o sistema exibe "Pensando…" ou o passo em andamento na mensagem do assistente

#### Scenario: Recebendo tokens do stream
- **WHEN** o servidor envia eventos `data: {"token": "..."}`
- **THEN** o sistema concatena os tokens na mensagem do assistente em construção, renderizando o conteúdo acumulado como markdown em tempo real

#### Scenario: Fim do stream
- **WHEN** o servidor envia `data: {"done": true, "messageId": "..."}`
- **THEN** o sistema finaliza a mensagem do assistente como concluída e libera o envio

#### Scenario: Erro durante o stream
- **WHEN** o servidor envia `data: {"error": "STREAM_ERROR"}` ou a conexão falha
- **THEN** o sistema exibe uma mensagem amigável na resposta e libera o envio
- **AND** devolve o texto da pergunta ao campo, se ele estiver vazio

### Requirement: Upload de arquivo como source
O sistema SHALL permitir ao usuário selecionar um arquivo no popup "Adicionar fontes", via file picker nativo limitado a `.pdf`, `.docx` e `.md`, e enviá-lo via `POST /api/v1/notebooks/{notebookId}/sources` (multipart), adicionando a source retornada (status `PENDING`) à lista.

#### Scenario: Upload bem-sucedido
- **WHEN** o usuário seleciona um arquivo no popup
- **THEN** o sistema envia o arquivo via multipart, insere a source retornada no topo da lista e fecha o popup

#### Scenario: Progresso do envio
- **WHEN** o arquivo está sendo enviado
- **THEN** o sistema exibe o nome do arquivo, uma barra e o percentual real de bytes enviados
- **AND** com todos os bytes enviados e sem resposta do servidor, exibe "Finalizando o envio…" com barra indeterminada

#### Scenario: Upload rejeitado pelo backend
- **WHEN** o backend responde com erro (`400`, `404`, `415`) ao tentar criar a source
- **THEN** o sistema exibe uma mensagem amigável e não adiciona nenhuma source à lista

### Requirement: Atualização de status de source via polling
O sistema SHALL consultar `GET /api/v1/notebooks/{notebookId}/sources` a cada 3 segundos enquanto houver ao menos uma source em status `PENDING` ou `PROCESSING`, atualizando o estado exibido, e SHALL parar de consultar quando nenhuma source estiver mais `PENDING`/`PROCESSING`.

#### Scenario: Source concluindo processamento
- **WHEN** uma source em `PROCESSING` passa a `READY` no backend
- **THEN** o próximo ciclo de polling remove o indicador de preparo e atualiza a quantidade de fontes prontas, sem reload da página

#### Scenario: Nenhuma source pendente
- **WHEN** todas as sources do notebook estão em `READY` ou `FAILED`
- **THEN** o sistema não faz requisições periódicas de status

#### Scenario: Falha pontual na consulta
- **WHEN** um ciclo de polling falha
- **THEN** a lista atual permanece e o próximo ciclo tenta de novo

### Requirement: Navegação de volta para a lista de notebooks
O sistema SHALL exibir no topo do workspace um breadcrumb "Notebooks › {nome do notebook}", com o nome obtido de `GET /api/v1/notebooks/{notebookId}`. O logo e o item "Notebooks" SHALL levar a `/notebooks`.

#### Scenario: Usuário volta à lista
- **WHEN** o usuário aciona o logo ou "Notebooks" no breadcrumb
- **THEN** o sistema navega para `/notebooks`

#### Scenario: Notebook atual
- **WHEN** o workspace é carregado
- **THEN** o breadcrumb e o título da aba mostram o nome do notebook
- **AND** o item atual tem `aria-current="page"` e não é um link

#### Scenario: Notebook inexistente
- **WHEN** a API responde `404` para o notebook
- **THEN** o sistema exibe "Não encontramos este notebook." e um link para a lista

### Requirement: Criação e troca de conversa dentro do notebook
O sistema SHALL listar as conversas do notebook no painel Estúdio, obtidas via `GET /api/v1/notebooks/{notebookId}/conversations`, com título e data, e permitir criar, trocar e excluir conversas. O título SHALL ser o `preview` da conversa, ou "Nova conversa" quando ela não tiver mensagens.

#### Scenario: Criar nova conversa
- **WHEN** o usuário aciona "Nova conversa"
- **THEN** o sistema cria uma conversa via `POST /api/v1/notebooks/{notebookId}/conversations`, torna-a ativa e exibe o chat vazio

#### Scenario: Trocar para conversa existente
- **WHEN** o usuário seleciona outra conversa na lista
- **THEN** o sistema torna essa conversa a ativa, destaca o item e carrega seu histórico via `GET /api/v1/conversations/{conversationId}/messages`

#### Scenario: Trocar de conversa durante streaming ativo
- **WHEN** o usuário troca de conversa enquanto uma resposta ainda está sendo recebida via SSE
- **THEN** o sistema encerra a conexão SSE em andamento antes de carregar a nova conversa e libera o envio

#### Scenario: Primeira mensagem dá título à conversa
- **WHEN** o usuário envia a primeira mensagem de uma conversa
- **THEN** o item da lista passa a exibir o início dessa mensagem, sem reload

#### Scenario: Excluir conversa
- **WHEN** o usuário aciona "Excluir conversa" e confirma no modal
- **THEN** o sistema exclui a conversa ativa e abre a próxima da lista, ou cria uma nova se não restar nenhuma

#### Scenario: Exclusão de conversa falha
- **WHEN** a chamada `DELETE` da conversa retorna erro
- **THEN** a conversa permanece na lista e o sistema exibe uma mensagem amigável

### Requirement: Timeline de tool calls durante o streaming
O sistema SHALL exibir, na mensagem do assistente em construção e acima do texto, uma timeline vertical com as tool calls recebidas via eventos SSE `toolCall`, em ordem de chegada, diferenciando em andamento, concluída e com erro. Tempos SHALL aparecer só no modo DEV.

#### Scenario: Tool em andamento
- **WHEN** o servidor envia `data: {"toolCall": {"id": "...", "name": "...", "status": "start"}}`
- **THEN** o sistema adiciona um item à timeline com marcador de execução

#### Scenario: Tool concluída
- **WHEN** o servidor envia `toolCall` com `status: "end"` e o mesmo `id`
- **THEN** o sistema atualiza o item existente para concluído, sem criar um segundo item
- **AND** exibe `durationMs` somente com o modo DEV ligado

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
O sistema SHALL oferecer, somente no ambiente de desenvolvimento local (`import.meta.env.DEV`), um dev mode ativável pelo menu de configurações, que exibe um painel com o log bruto do stream SSE da última mensagem enviada.

#### Scenario: Ativar dev mode
- **WHEN** o usuário aciona "Modo DEV" no menu de configurações, em ambiente local
- **THEN** o sistema exibe o painel de log e marca a opção como ativa
- **AND** a preferência é lembrada no navegador entre sessões (sem falhar se o armazenamento estiver indisponível)

#### Scenario: Build de produção
- **WHEN** a aplicação roda a partir do build de produção
- **THEN** a opção não aparece e o dev mode fica desligado, mesmo com a preferência salva no navegador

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
