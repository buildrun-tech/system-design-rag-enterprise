## Purpose

Permitir que o backend-api rode localmente seguindo 12-factor config (todo valor de datasource, AWS e LLM externalizado via variável de ambiente, sem hardcode), com uma stack Docker Compose local (Postgres+pgvector e emulador Floci de S3/SQS/Cognito) e documentação das variáveis necessárias, preparando o terreno para deploy futuro em cloud (ECS/RDS) e para specs futuras de integração com serviços AWS.

## Requirements



### Requirement: Configuração externalizada via variável de ambiente
O backend-api SHALL ler todo valor de configuração de datasource, AWS e provider LLM a partir de variável de ambiente, com valor padrão de desenvolvimento quando aplicável, sem nenhum valor sensível ou específico de ambiente hardcoded em `application.yml`.

#### Scenario: Subir aplicação sem nenhuma env var setada
- **WHEN** o backend-api é iniciado sem nenhuma variável de ambiente customizada
- **THEN** a aplicação usa os valores padrão de desenvolvimento (ex: datasource apontando para `localhost:5432`) e sobe com sucesso

#### Scenario: Sobrescrever configuração via variável de ambiente
- **WHEN** uma variável como `SPRING_DATASOURCE_URL` é definida no ambiente antes de subir a aplicação
- **THEN** a aplicação usa o valor da variável de ambiente em vez do default, sem exigir alteração de código ou rebuild

### Requirement: Stack Postgres+pgvector local via Docker Compose
O repositório SHALL fornecer um `docker-compose.yml` que sobe um container Postgres com a extensão pgvector habilitada, usando a versão mais recente disponível da imagem `pgvector/pgvector`.

#### Scenario: Subir stack local pela primeira vez
- **WHEN** o desenvolvedor executa `docker compose up` pela primeira vez
- **THEN** o container Postgres sobe com a extensão `vector` disponível e o schema do domínio (tabelas `users`, `notebooks`, `sources`, `source_chunks`, `conversations`, `conversation_active_sources`, `conversation_messages`) já criado via script de bootstrap

#### Scenario: Healthcheck do container Postgres
- **WHEN** o container Postgres está inicializando
- **THEN** o Docker Compose expõe um healthcheck que só reporta o serviço como saudável depois que o Postgres aceita conexões

### Requirement: Emulador de serviços AWS local via Floci
O repositório SHALL fornecer, no mesmo `docker-compose.yml`, um serviço Floci (`floci/floci:latest`) emulando S3, SQS e Cognito localmente, disponível em `http://localhost:4566`, para que a próxima spec (integração de código com esses serviços) já encontre o emulador pronto.

#### Scenario: Subir o emulador junto com a stack local
- **WHEN** o desenvolvedor executa `docker compose up`
- **THEN** o serviço Floci sobe e expõe os endpoints emulados de S3, SQS e Cognito na porta `4566`

#### Scenario: Nenhuma integração de código ainda
- **WHEN** o backend-api é iniciado nesta mudança
- **THEN** nenhum client AWS SDK real é instanciado apontando para o Floci — essa integração é adicionada em uma spec futura (`source-ingestion`/`auth`); esta mudança só garante que o serviço está disponível

### Requirement: Documentação das variáveis de ambiente necessárias
O repositório SHALL fornecer um arquivo `.env.example` listando todas as variáveis de ambiente consumidas pelo backend-api, sem valores reais ou sensíveis.

#### Scenario: Novo desenvolvedor configura o ambiente local
- **WHEN** um desenvolvedor clona o repositório pela primeira vez
- **THEN** ele encontra em `.env.example` a lista completa de variáveis necessárias (`AWS_REGION`, `AWS_ENDPOINT_URL`, `COGNITO_USER_POOL_ID`, `COGNITO_CLIENT_ID`, `S3_BUCKET_NAME`, `SQS_INGESTION_QUEUE_URL`, `SPRING_AI_OPENAI_BASE_URL`, `SPRING_AI_OPENAI_API_KEY`, `SPRING_AI_OPENAI_CHAT_OPTIONS_MODEL`, `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`) sem precisar ler o código-fonte — incluindo `AWS_ENDPOINT_URL=http://localhost:4566` apontando pro Floci em desenvolvimento

### Requirement: Client Cognito local com USER_PASSWORD_AUTH
O `start_local.sh` SHALL garantir que o app client Cognito local tenha o auth flow `ALLOW_USER_PASSWORD_AUTH` habilitado, além do `ADMIN_NO_SRP_AUTH` já existente, e seja um client público (sem secret), para suportar chamadas diretas do SDK no browser.

#### Scenario: Provisionar client do zero
- **WHEN** `start_local.sh` roda e o app client `notebooklm-local-client` ainda não existe
- **THEN** o client é criado com `ALLOW_USER_PASSWORD_AUTH` e `ADMIN_NO_SRP_AUTH` habilitados e sem client secret

#### Scenario: Client já existente sem USER_PASSWORD_AUTH
- **WHEN** `start_local.sh` roda e o app client já existe mas não tem `ALLOW_USER_PASSWORD_AUTH` habilitado
- **THEN** o script atualiza o client via `update-user-pool-client` para incluir o auth flow, sem recriar o client (preservando o `CLIENT_ID` já salvo em `.env`)

### Requirement: Confirmação de cadastro sem passo manual no pool local
O frontend SHALL confirmar automaticamente o cadastro direto (`ConfirmSignUp` com código fixo) logo após o `SignUp`, sem exigir que o usuário digite código de verificação, aproveitando que o emulador floci não valida o conteúdo do código de confirmação.

#### Scenario: Cadastro via SignUp direto no pool local
- **WHEN** um usuário é criado via `SignUp` no user pool local e o frontend chama `ConfirmSignUp` em seguida
- **THEN** o usuário fica com status `CONFIRMED` sem que nenhuma pessoa digite código de verificação

### Requirement: Scripts de provisionamento local na raiz de app/

Os scripts de provisionamento da stack local (`start_local.sh`, `login.sh`) e seus artefatos de infra (`docker-compose.yml`, `init.sql`) SHALL residir em `app/local/`, fora de qualquer módulo específico (`backend-api/` ou `frontend/`), refletindo que a infra provisionada (Postgres, Floci) é compartilhada pelos dois.

#### Scenario: Localizar o script de provisionamento
- **WHEN** um desenvolvedor procura como subir a stack local
- **THEN** encontra `app/local/start_local.sh`, `app/local/login.sh`, `app/local/docker-compose.yml` e `app/local/init.sql` num único diretório na raiz de `app/`

### Requirement: Provisionamento sincroniza .env do backend e do frontend

`start_local.sh` SHALL gravar os IDs Cognito provisionados tanto em `app/backend-api/.env` quanto em `app/frontend/.env`, mantendo os dois arquivos consistentes com o mesmo user pool e client provisionados na mesma execução.

#### Scenario: Provisionar do zero
- **WHEN** `start_local.sh` roda e cria um novo user pool e client Cognito
- **THEN** `app/backend-api/.env` recebe `COGNITO_USER_POOL_ID` e `COGNITO_CLIENT_ID`, e `app/frontend/.env` recebe `VITE_COGNITO_USER_POOL_ID`, `VITE_COGNITO_CLIENT_ID` e `VITE_COGNITO_AUTHORITY` (`http://localhost:4566/<POOL_ID>`) com os mesmos valores provisionados

#### Scenario: Reprovisionar com pool/client já existentes
- **WHEN** `start_local.sh` roda novamente e encontra o user pool e client já existentes (mesmo nome)
- **THEN** os dois `.env` são atualizados com os IDs existentes, sem exigir edição manual em nenhum dos dois arquivos

#### Scenario: .env do frontend ausente
- **WHEN** `app/frontend/.env` não existe no momento em que `start_local.sh` roda
- **THEN** o script falha com mensagem indicando que o arquivo precisa existir antes (mesma pré-condição já aplicada hoje a `app/backend-api/.env`), sem criar o arquivo automaticamente
