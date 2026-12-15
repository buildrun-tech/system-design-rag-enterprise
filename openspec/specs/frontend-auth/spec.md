## Purpose

Fornecer o fluxo de autenticação do frontend via AWS Cognito Hosted UI, mantendo a sessão do usuário e anexando o access token a todas as requisições à API, para que apenas usuários autenticados acessem as telas de notebooks e workspace.

## Requirements



### Requirement: Login via Cognito Hosted UI
O sistema SHALL apresentar uma tela de login com botões "Login Google" e "Login Github" que redirecionam para o Cognito Hosted UI usando fluxo OAuth2 Authorization Code + PKCE.

#### Scenario: Usuário não autenticado acessa a aplicação
- **WHEN** um usuário sem sessão ativa abre a aplicação
- **THEN** o sistema exibe a tela de login (Tela 1) com as opções "Login Google" e "Login Github"

#### Scenario: Usuário escolhe provedor de login
- **WHEN** o usuário clica em "Login Google" ou "Login Github"
- **THEN** o sistema redireciona para o Cognito Hosted UI com o `identity_provider` correspondente

#### Scenario: Callback de autenticação bem-sucedida
- **WHEN** o Cognito redireciona de volta com um `code` válido
- **THEN** o sistema troca o code por tokens (access, id, refresh), armazena a sessão e navega para a tela de notebooks

### Requirement: Sessão autenticada em requisições à API
O sistema SHALL incluir o access token do Cognito como header `Authorization: Bearer <token>` em toda requisição à API backend, e SHALL encerrar a sessão quando a API rejeitar o token com `401`.

#### Scenario: Requisição autenticada
- **WHEN** o frontend faz qualquer chamada a `/api/v1/**`
- **THEN** a requisição inclui o header `Authorization: Bearer <access_token>` da sessão ativa

#### Scenario: Token expirado
- **WHEN** o access token expira e existe refresh token válido
- **THEN** o sistema renova o token silenciosamente antes de repetir a requisição

#### Scenario: API rejeita o token com 401
- **WHEN** qualquer chamada a `/api/v1/**` (REST ou stream SSE do chat) responde `401`, independentemente do corpo da resposta
- **THEN** o sistema limpa a sessão local e redireciona para a tela de login

#### Scenario: Falha na renovação silenciosa do token
- **WHEN** a renovação silenciosa do token OIDC falha
- **THEN** o sistema limpa a sessão local e redireciona para a tela de login

### Requirement: Rotas protegidas
O sistema SHALL impedir acesso às telas de notebooks e workspace sem sessão autenticada válida e não expirada.

#### Scenario: Acesso direto a rota protegida sem sessão
- **WHEN** um usuário sem sessão ativa navega diretamente para `/notebooks` ou `/notebooks/:id`
- **THEN** o sistema redireciona para a tela de login

#### Scenario: Reload com sessão direta expirada
- **WHEN** a aplicação carrega com uma sessão direta armazenada cujo access token já expirou (`exp` no passado ou payload ilegível)
- **THEN** o sistema descarta a sessão armazenada e redireciona para a tela de login

### Requirement: Logout
O sistema SHALL permitir encerrar a sessão do usuário.

#### Scenario: Usuário faz logout
- **WHEN** o usuário aciona a ação de logout (ícone "p" no canto superior direito das telas 2 e 3)
- **THEN** o sistema limpa a sessão local e redireciona para a tela de login

### Requirement: Cadastro direto por email e senha
Quando a flag de ambiente `VITE_ENABLE_DIRECT_SIGNUP` estiver habilitada, o sistema SHALL exibir na tela de login um formulário de cadastro por email e senha que chama a API Cognito `SignUp` diretamente via SDK, sem passar pelo Hosted UI.

#### Scenario: Flag habilitada exibe formulário
- **WHEN** `VITE_ENABLE_DIRECT_SIGNUP=true` e o usuário abre a tela de login
- **THEN** o sistema exibe, além dos botões de login social, um formulário com campos de email e senha e ação "Cadastrar"

#### Scenario: Flag desabilitada oculta formulário
- **WHEN** `VITE_ENABLE_DIRECT_SIGNUP` não está definida ou é `false`
- **THEN** a tela de login exibe apenas os botões de login social, sem o formulário direto

#### Scenario: Cadastro bem-sucedido
- **WHEN** o usuário preenche email e senha válidos e submete o formulário de cadastro
- **THEN** o sistema chama `SignUp` na API Cognito e, em caso de sucesso, autentica o usuário automaticamente sem exigir código de confirmação

### Requirement: Login direto por email e senha
Quando a flag de ambiente `VITE_ENABLE_DIRECT_SIGNUP` estiver habilitada, o sistema SHALL permitir login por email e senha usando `InitiateAuth` (`USER_PASSWORD_AUTH`) diretamente contra a API Cognito.

#### Scenario: Login direto bem-sucedido
- **WHEN** o usuário submete email e senha válidos no formulário de login direto
- **THEN** o sistema obtém access/id/refresh token via `InitiateAuth` e navega para a tela de notebooks, com o token disponível para as chamadas à API nos mesmos moldes do fluxo Hosted UI

#### Scenario: Login direto com credenciais inválidas
- **WHEN** o usuário submete email ou senha incorretos
- **THEN** o sistema exibe mensagem de erro sem navegar para a tela de notebooks
