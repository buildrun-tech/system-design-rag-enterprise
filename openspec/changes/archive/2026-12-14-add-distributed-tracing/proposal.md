## Why

Hoje só há logs e métricas de infraestrutura: não dá para ver, numa mesma requisição, quanto tempo foi para banco, S3, LLM (OpenRouter) ou chamadas HTTP. Precisamos de traces, no Jaeger em local e no AWS X-Ray em dev e prod, **sem instrumentação manual**.

## What Changes

- OpenTelemetry Java agent no backend: instrumentação automática de HTTP, JDBC, Spring Data, S3, SQS e clientes HTTP (inclui as chamadas ao OpenRouter). Nenhuma mudança em código Java nem no `pom.xml`.
- Um arquivo de configuração do agent (export, amostragem 100%, filtro de ruído).
- Local: Jaeger no `docker-compose.yml` (UI em `:16686`).
- AWS: sidecar ADOT Collector na task ECS, enviando ao X-Ray; permissão IAM na task role; Transaction Search habilitado na conta.
- Action `deploy-ecs` passa a localizar o container `app` pelo nome, não pelo índice.

Limitações aceitas ao optar pelo automático:

- LLM aparece como chamada HTTP (duração e status), **sem modelo nem tokens**.
- A ingestão fica em um trace separado da requisição de upload (o outbox corta o contexto).

Fora de escopo: métricas e logs via OpenTelemetry, Jaeger na AWS, tracing no frontend.

## Capabilities

### New Capabilities
- `distributed-tracing`: geração e visualização de traces do backend em local e na AWS.

### Modified Capabilities

Nenhuma.

## Impact

- **Backend:** `Dockerfile` e novo `app/backend-api/otel-config.yaml`.
- **Local:** `app/local/docker-compose.yml`, `app/local/start_local.sh`.
- **Infra:** `infra/modules/ecs-service`, `infra/main.tf` (IAM), `.github/actions/deploy-ecs`.
- **Conta AWS:** Transaction Search vale para a conta e região inteiras (dev e prod juntos) e gera custo de ingestão de spans.
