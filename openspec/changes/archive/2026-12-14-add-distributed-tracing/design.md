## Context

Spring Boot 4.1, Spring AI 2.1, Java 25. Nada exporta traces. A task ECS Fargate tem um único container (`app`), e a action `deploy-ecs` assume isso (`containerDefinitions[0]`).

```
LOCAL                                ECS task (awsvpc)
backend + javaagent (host)           app + javaagent ──localhost:4318──▶ adot-collector
   │ OTLP localhost:4318                                                      │ SigV4 :443
   ▼                                                                          ▼
jaeger (docker) ─▶ UI :16686                                       X-Ray OTLP ─▶ CloudWatch
```

## Goals / Non-Goals

**Goals:** traces com o máximo que a instrumentação automática entrega; zero código Java; mesma config em local e AWS; falha de tracing nunca derruba a app.

**Non-Goals:** instrumentação manual, spans próprios, métricas e logs via OTLP, Jaeger na AWS, tracing no frontend.

## Decisions

1. **OpenTelemetry Java agent** (versão fixada, 2.34.0), não `spring-boot-starter-opentelemetry`. O starter pediria dependências extras e código para JDBC, repositórios, S3 e outbox. O agent cobre HTTP, JDBC, Spring Data, AWS SDK v2, SQS, executors e Reactor sozinho.

2. **LLM como span HTTP.** A instrumentação de Spring AI do agent (`ChatModel`) foi mergeada, mas não está em release (milestone 3.0.0). A do OpenAI Java SDK só atua em clients criados pelo `OpenAIOkHttpClient.Builder`, e o Spring AI instancia `OpenAIClientImpl` direto (verificado no jar 2.1.0). Fica o span do cliente HTTP. Ao subir para o agent 3.x, reavaliar: pode trazer spans de chat sem mudança de código. Alternativa descartada: combinar agent com observations do Spring AI.

3. **Configuração em um arquivo,** `app/backend-api/otel-config.yaml` (declarative config), usado em local e na imagem: export OTLP/HTTP para `localhost:4318`, amostragem 100% (parent-based), métricas e logs desligados, `service.name` e `deployment.environment.name` a partir de `SERVICE_NAME` e `APP_ENV`.

4. **Ruído filtrado por sampler `rule_based_routing`,** no mesmo arquivo:
   - descartar `/actuator/*`;
   - descartar o poll e o purge do outbox pela raiz (`code.namespace` = `OutboxScheduler`), mantendo `spring-scheduling` ligado. Desligá-lo deixaria `Transaction.commit` e JDBC como raízes soltas;
   - descartar JDBC sem pai (Flyway no boot);
   - `remote_parent_not_sampled: always_on`, para o consumer SQS não herdar o descarte do poll.

5. **Entrega do agent:**
   - Jar versionado em `app/backend-api/opentelemetry-javaagent.jar` (~26 MB), a pedido, para não depender de download.
   - Imagem: `Dockerfile` copia o jar e define `JAVA_TOOL_OPTIONS`. Para desligar, basta sobrescrever essa variável na task.
   - Local: `app/backend-api/run_local.sh`.
   - Testes rodam sem agent.

6. **Collector sidecar** `aws-otel-collector` com versão fixada, `essential = false`, `memoryReservation = 128`, config inline em `AOT_CONFIG_CONTENT`. Pipeline: `otlp` em `localhost:4318` → `batch` → `otlphttp` com `sigv4auth` para `https://xray.<região>.amazonaws.com/v1/traces`.

7. **IAM:** a task role ganha `xray:PutTraceSegments` e `xray:PutTelemetryRecords`. A execution role não muda. Nenhuma permissão de métricas, que estão fora do escopo.

8. **Transaction Search habilitado manualmente, uma vez por conta/região,** documentado em `infra/README.md`. Dev e prod dividem a conta. Indexação em 100%.

9. **`deploy-ecs`:** selecionar o container por `name == "app"`.

## Risks / Trade-offs

- [Declarative config e `rule_based_routing` são recursos novos; nomes de propriedades e atributos podem divergir] → validar no Jaeger antes da AWS. Plano B: configurar por variáveis `OTEL_*` e reduzir o ruído com `OUTBOX_POLL_INTERVAL` maior (aumenta a latência de início da ingestão).
- [Agent aumenta memória e tempo de subida; dev tem 512 CPU / 1024 MB e grace de 120 s] → medir após o deploy; subir `task_memory` se preciso.
- [Cobertura automática pode falhar com Java 25, Boot 4.1 ou Spring Cloud AWS 4] → a tarefa de validação local confere cada tipo de span; o que faltar é registrado, não instrumentado à mão.
- [Sem modelo e tokens nos traces] → logs existentes continuam; ver decisão 2.
- [`traceparent` é enviado a sites de terceiros no web fetch] → só carrega IDs aleatórios; aceito.
- [100% de amostragem custa mais se o tráfego crescer] → ajustável no arquivo de config.

## Migration Plan

1. Habilitar Transaction Search (confirmar conta e região antes).
2. Merge: o pipeline aplica a infra e faz o deploy da imagem com o agent.
3. Validar um chat e uma ingestão no console do CloudWatch.
4. Rollback: sobrescrever `JAVA_TOOL_OPTIONS` na task ou remover o sidecar e redeploy.

## Validação local (agent 2.34.0, Java 25, OpenAI simulado)

- Apareceram: HTTP, Spring Data, Hibernate, JDBC (SQL com `?`), `S3.PutObject`/`GetObject`, consumo SQS, chamadas OkHttp ao modelo (chat, stream, embedding), `java-http-client` no web fetch, `trace_id` nos logs.
- Não apareceram: envio ao SQS (está dentro do poll descartado) e dados de modelo/tokens.
- Sobra um trace de um span (`Sqs.DeleteMessageBatch`) por lote consumido.
- O agent avisa que `rule_based_routing` está depreciado e sai na 3.0: ao subir de versão, migrar as regras.

## Open Questions

Nenhuma.
