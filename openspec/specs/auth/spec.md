## Purpose

Fornecer autenticação e autorização via AWS Cognito com provedores Google e GitHub, com emissão e validação stateless de JWT, para que apenas usuários autenticados acessem os recursos do sistema e cada requisição seja identificada de forma segura sem manter estado de sessão no backend.

## Requirements


### Requirement: Login via Google ou GitHub com AWS Cognito
O sistema SHALL suportar autenticação via OAuth2 com provedores Google e GitHub, delegando o fluxo ao AWS Cognito Hosted UI. Após autenticação, o Cognito emite um JWT (access_token) que é usado em todas as requisições subsequentes.

#### Scenario: Usuário faz login com Google
- **WHEN** o usuário clica em "Entrar com Google" no frontend
- **THEN** o frontend redireciona para o Cognito Hosted UI com o fluxo OAuth2 PKCE
- **AND** após autenticação bem-sucedida, o Cognito redireciona de volta com `code`
- **AND** o frontend troca o `code` pelo `access_token` e `id_token`

#### Scenario: Usuário faz login com GitHub
- **WHEN** o usuário clica em "Entrar com GitHub" no frontend
- **THEN** o mesmo fluxo OAuth2 PKCE ocorre via Cognito com o provedor GitHub

### Requirement: Validação stateless de JWT em cada requisição
O backend SHALL validar o JWT do Cognito em cada requisição autenticada sem manter estado de sessão. A validação SHALL verificar assinatura, expiração, e audience usando o JWKS público do Cognito.

#### Scenario: Requisição com JWT válido
- **WHEN** o cliente envia uma requisição com `Authorization: Bearer <valid_jwt>`
- **THEN** o backend valida o token via JWKS do Cognito
- **AND** extrai o `sub` do Cognito como identificador do usuário
- **AND** processa a requisição normalmente

#### Scenario: Requisição com JWT expirado ou inválido
- **WHEN** o cliente envia uma requisição com JWT expirado, mal-formado, ou de audience incorreto
- **THEN** o backend retorna `401 Unauthorized` com corpo `{"error": "invalid_token"}`

#### Scenario: Requisição sem JWT em endpoint protegido
- **WHEN** o cliente acessa um endpoint protegido sem cabeçalho `Authorization`
- **THEN** o backend retorna `401 Unauthorized`

### Requirement: Criação automática de perfil de usuário no primeiro acesso
O sistema SHALL criar automaticamente um registro de usuário na tabela `users` na primeira vez que um JWT válido é recebido, usando o `sub` do Cognito como identificador único. A resolução SHALL ocorrer em um filtro global (`OncePerRequestFilter`) registrado imediatamente após a validação do JWT na cadeia de segurança, de forma que nenhuma rota autenticada precise repetir a lógica de lookup/criação. O usuário resolvido SHALL ficar disponível para os controllers via injeção (`@CurrentUser`), sem novo lookup ao banco. O `email` SHALL ser normalizado para lowercase antes de persistir, e SHALL ser único na tabela `users`: no máximo um `cognito_sub` por email.

#### Scenario: Primeiro acesso de um novo usuário
- **WHEN** um JWT válido é recebido de um usuário cujo `sub` não existe na tabela `users`
- **THEN** o sistema cria um registro em `users` com `cognito_sub`, `email` (normalizado para lowercase), e `name` extraídos do token
- **AND** a requisição original prossegue normalmente
- **AND** o `User` criado fica disponível para o controller sem novo lookup ao banco

#### Scenario: Acessos subsequentes de um usuário existente
- **WHEN** um JWT válido é recebido de um usuário cujo `sub` já existe na tabela `users`
- **THEN** o sistema reaproveita o registro existente sem criar duplicata
- **AND** a requisição prossegue normalmente

#### Scenario: Duas requisições concorrentes do mesmo usuário novo
- **WHEN** dois requests simultâneos chegam com o mesmo `sub` que ainda não existe na tabela `users`
- **THEN** apenas um registro é criado (a constraint `UNIQUE` em `cognito_sub` impede duplicata)
- **AND** o request que perde a corrida de inserção recupera o registro já criado pelo outro, sem erro

#### Scenario: Emails com capitalização diferente são tratados como o mesmo usuário
- **WHEN** um JWT válido traz um email que difere apenas em maiúsculas/minúsculas de um email já cadastrado (ex: `User@Example.com` vs `user@example.com`)
- **THEN** o sistema normaliza o email para lowercase antes de comparar/persistir
- **AND** a constraint `UNIQUE` em `email` impede a criação de um segundo registro para o mesmo endereço

#### Scenario: Novo `cognito_sub` tenta usar email já cadastrado em outro usuário
- **WHEN** um JWT válido é recebido com um `sub` que não existe na tabela `users`, mas com `email` já associado a outro `cognito_sub`
- **THEN** o insert falha por violação da constraint `UNIQUE` de `email`
- **AND** o sistema não reaproveita silenciosamente o registro existente (a exceção é propagada, não mascarada como sucesso)
