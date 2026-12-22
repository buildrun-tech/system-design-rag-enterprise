## MODIFIED Requirements

### Requirement: Login via Cognito Hosted UI
O sistema SHALL apresentar uma tela de login com uma frase que explica o produto e os botões "Continuar com Google" e "Continuar com GitHub", que redirecionam para o Cognito Hosted UI usando fluxo OAuth2 Authorization Code + PKCE.

#### Scenario: Usuário não autenticado acessa a aplicação
- **WHEN** um usuário sem sessão ativa abre a aplicação
- **THEN** o sistema exibe a tela de login (Tela 1) com as opções "Continuar com Google" e "Continuar com GitHub"

#### Scenario: Usuário escolhe provedor de login
- **WHEN** o usuário clica em "Continuar com Google" ou "Continuar com GitHub"
- **THEN** o sistema redireciona para o Cognito Hosted UI com o `identity_provider` correspondente

#### Scenario: Callback de autenticação bem-sucedida
- **WHEN** o Cognito redireciona de volta com um `code` válido
- **THEN** o sistema troca o code por tokens (access, id, refresh), armazena a sessão e navega para a tela de notebooks

#### Scenario: Falha no login social
- **WHEN** o fluxo OAuth retorna erro
- **THEN** o sistema exibe "Não foi possível entrar. Tente de novo.", sem o texto técnico do erro

### Requirement: Logout
O sistema SHALL permitir encerrar a sessão do usuário.

#### Scenario: Usuário faz logout
- **WHEN** o usuário aciona "Sair" no menu de perfil, no canto superior direito das telas 2 e 3
- **THEN** o sistema limpa a sessão local e redireciona para a tela de login

### Requirement: Cadastro direto por email e senha
Quando a flag de ambiente `VITE_ENABLE_DIRECT_SIGNUP` estiver habilitada, o sistema SHALL exibir na tela de login um formulário por e-mail e senha, com rótulos visíveis, cuja ação "Criar conta" chama a API Cognito `SignUp` diretamente via SDK, sem passar pelo Hosted UI.

#### Scenario: Flag habilitada exibe formulário
- **WHEN** `VITE_ENABLE_DIRECT_SIGNUP=true` e o usuário abre a tela de login
- **THEN** o sistema exibe, além dos botões de login social, um formulário com campos "E-mail" e "Senha" e as ações "Entrar" e "Criar conta"
- **AND** nenhum texto menciona o ambiente de desenvolvimento

#### Scenario: Flag desabilitada oculta formulário
- **WHEN** `VITE_ENABLE_DIRECT_SIGNUP` não está definida ou é `false`
- **THEN** a tela de login exibe apenas os botões de login social, sem o formulário direto

#### Scenario: Cadastro bem-sucedido
- **WHEN** o usuário preenche e-mail e senha válidos e aciona "Criar conta"
- **THEN** o sistema chama `SignUp` na API Cognito e, em caso de sucesso, autentica o usuário automaticamente sem exigir código de confirmação

#### Scenario: Conta já existente
- **WHEN** o Cognito responde `UsernameExistsException`
- **THEN** o sistema exibe "Já existe uma conta com este e-mail."

### Requirement: Login direto por email e senha
Quando a flag de ambiente `VITE_ENABLE_DIRECT_SIGNUP` estiver habilitada, o sistema SHALL permitir login por email e senha usando `InitiateAuth` (`USER_PASSWORD_AUTH`) diretamente contra a API Cognito.

#### Scenario: Login direto bem-sucedido
- **WHEN** o usuário submete email e senha válidos no formulário de login direto
- **THEN** o sistema obtém access/id/refresh token via `InitiateAuth` e navega para a tela de notebooks, com o token disponível para as chamadas à API nos mesmos moldes do fluxo Hosted UI

#### Scenario: Login direto com credenciais inválidas
- **WHEN** o usuário submete email ou senha incorretos
- **THEN** o sistema exibe "E-mail ou senha incorretos." sem navegar para a tela de notebooks
- **AND** a mensagem é a mesma quando a conta não existe
