## 1. Local com Jaeger

- [x] 1.1 Adicionar `jaeger` (`jaegertracing/jaeger`, versão 2.x fixada, portas 16686 e 4318) em `app/local/docker-compose.yml`
- [x] 1.2 Versionar o agent 2.34.0 em `app/backend-api/` e criar `run_local.sh`
- [x] 1.3 Criar `app/backend-api/otel-config.yaml`: export OTLP, amostragem 100%, métricas e logs desligados, `service.name`, ambiente
- [x] 1.4 Validar no Jaeger: HTTP, repositório, JDBC, S3, SQS, chamada ao OpenRouter (chat, stream e embedding) e web fetch; registrar no `design.md` o que não aparecer

## 2. Ruído e privacidade

- [x] 2.1 Adicionar regras `rule_based_routing` (actuator, `OutboxScheduler` e JDBC sem pai)
- [x] 2.2 Validar: app ociosa não gera traces, ingestão continua rastreada, sem prompt nem parâmetros SQL nos spans

## 3. Imagem

- [x] 3.1 `Dockerfile`: `COPY` do agent, copiar `otel-config.yaml`, definir `JAVA_TOOL_OPTIONS`
- [x] 3.2 `docker build` e subir o container confirmando que o agent carrega no Java 25

## 4. AWS

- [x] 4.1 Container `adot-collector` em `infra/modules/ecs-service`: versão fixada, `essential = false`, `memoryReservation = 128`, `AOT_CONFIG_CONTENT`, logs com prefixo `otel`; manter `app` como primeiro
- [x] 4.2 Adicionar `xray:PutTraceSegments` e `xray:PutTelemetryRecords` na task policy em `infra/main.tf`
- [x] 4.3 `.github/actions/deploy-ecs`: selecionar o container `app` pelo nome
- [ ] 4.4 `terraform fmt`, `validate` e revisão do `plan`

## 5. Rollout e documentação

- [ ] 5.1 Documentar em `infra/README.md` e habilitar Transaction Search (resource policy de logs, destino `CloudWatchLogs`, indexação 100%), confirmando conta e região antes
- [ ] 5.2 Deploy em dev, validar traces no CloudWatch, memória e tempo de subida; depois prod
- [x] 5.3 Atualizar `ARCHITECTURE.md` e `README.md` com o fluxo de tracing e o Jaeger local
