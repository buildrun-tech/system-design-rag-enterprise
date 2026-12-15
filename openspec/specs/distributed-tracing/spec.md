## Purpose

TBD - created by syncing change add-distributed-tracing.

## Requirements



### Requirement: Instrumentação automática
O backend SHALL gerar traces pelo OpenTelemetry Java agent, sem código de instrumentação na aplicação, exportando via OTLP/HTTP para `localhost:4318` com amostragem de 100% em local, dev e prod. Indisponibilidade do receptor MUST NOT afetar o atendimento de requisições.

#### Scenario: Requisição rastreada
- **WHEN** uma requisição à API termina
- **THEN** existe um trace com o span HTTP, o nome do serviço e o ambiente

#### Scenario: Receptor fora do ar
- **WHEN** nada escuta em `localhost:4318`
- **THEN** a requisição é respondida normalmente

### Requirement: Spans das dependências
Os traces SHALL conter spans para repositórios Spring Data, queries JDBC, operações S3, envio e consumo SQS e chamadas HTTP de saída, inclusive as feitas ao OpenRouter.

#### Scenario: Chat
- **WHEN** uma mensagem é enviada numa conversa
- **THEN** o mesmo trace tem spans de HTTP, repositório, JDBC e da chamada HTTP ao OpenRouter

#### Scenario: Upload de source
- **WHEN** um arquivo é gravado no S3
- **THEN** o trace tem um span da operação S3

#### Scenario: Ingestão
- **WHEN** o consumer processa um pedido de ingestão
- **THEN** existe um trace com envio ou consumo SQS, S3, OpenRouter e JDBC

### Requirement: Sem ruído e sem dados sensíveis
O backend MUST NOT exportar traces para health check ou para o poll ocioso do outbox, e os spans MUST NOT conter conteúdo de prompt, resposta do modelo ou valores de parâmetros SQL.

#### Scenario: Aplicação ociosa
- **WHEN** a aplicação fica sem uso, recebendo apenas health checks
- **THEN** nenhum trace novo é exportado

#### Scenario: Inspeção de spans
- **WHEN** os spans de um chat são inspecionados
- **THEN** não há texto da pergunta, da resposta ou dos parâmetros SQL

### Requirement: Visualização por ambiente
Em local os traces SHALL ser visíveis na UI do Jaeger subida pelo docker compose. Em dev e prod SHALL ser visíveis no AWS X-Ray / CloudWatch, enviados por um collector ADOT sidecar na task ECS que não seja essencial à task.

#### Scenario: Local
- **WHEN** o ambiente local está de pé e uma requisição é feita
- **THEN** o trace aparece em `http://localhost:16686`

#### Scenario: AWS
- **WHEN** uma requisição é feita em dev ou prod
- **THEN** o trace aparece no console do CloudWatch

#### Scenario: Collector falha
- **WHEN** o container do collector para
- **THEN** o container `app` continua rodando

### Requirement: Deploy compatível com sidecar
O deploy SHALL trocar apenas a imagem do container `app`, identificado pelo nome.

#### Scenario: Task com dois containers
- **WHEN** o deploy registra uma nova revisão
- **THEN** a imagem do `app` é a nova e a do collector permanece a definida no Terraform
