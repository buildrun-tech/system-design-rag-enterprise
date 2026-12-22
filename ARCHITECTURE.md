# Architecture — system-design-rag-enterprise

Visão de alto nível da infraestrutura AWS e relacionamento entre serviços.
Documentos relacionados: [DOMAIN.md](DOMAIN.md) · [API.md](API.md)

---

## 1. Infraestrutura AWS

```
┌──────────────────────────────────────────────────────────────────────────────┐
│                              USUÁRIO (Browser)                               │
│                           React SPA + Cognito SDK                            │
└───────────────────────────────────┬──────────────────────────────────────────┘
                                    │ HTTPS
                                    ▼
┌──────────────────────────────────────────────────────────────────────────────┐
│                     AWS API GATEWAY — HTTP API                               │
│          (suporta SSE / chunked transfer; sem timeout de 29s)                │
└───────────────────────────────────┬──────────────────────────────────────────┘
                                    │
                                    ▼
┌──────────────────────────────────────────────────────────────────────────────┐
│               APPLICATION LOAD BALANCER (ALB)                                │
└──────────────┬────────────────────────────────────┬─────────────────────────┘
               │                                    │
               ▼                                    ▼
   ┌───────────────────────┐          ┌───────────────────────┐
   │   ECS Task — App A    │          │   ECS Task — App B    │
   │   Spring Boot 3       │          │   Spring Boot 3       │
   │   Spring AI           │  ...     │   Spring AI           │
   │   (STATELESS)         │          │   (STATELESS)         │
   └───────────┬───────────┘          └───────────┬───────────┘
               │                                  │
               └──────────────┬───────────────────┘
                              │
           ┌──────────────────┼──────────────────────────┐
           │                  │                          │
           ▼                  ▼                          ▼
  ┌─────────────────┐ ┌──────────────┐        ┌──────────────────────┐
  │  AWS Cognito    │ │   AWS S3     │        │  AWS SQS             │
  │  User Pool      │ │  (sources    │        │  ingestion-queue     │
  │  (Google/GitHub)│ │   bucket)    │        │  + DLQ               │
  └─────────────────┘ └──────────────┘        └──────────────────────┘
                                                         │
                              ┌──────────────────────────┘
                              │  (mesmo app consome a fila)
                              ▼
                   ┌────────────────────────┐
                   │  RDS PostgreSQL 16      │
                   │  + pgvector extension  │
                   │  (embeddings, metadata)│
                   └────────────────────────┘
                              │
                              ▼
                   ┌────────────────────────┐
                   │  LLM Provider          │
                   │  (OpenAI-compatible)   │
                   │  AWS Bedrock           │
                   │    OR OpenRouter       │
                   └────────────────────────┘
```

---

## 2. Responsabilidades dos Serviços

| Serviço | Papel |
|---------|-------|
| **API Gateway HTTP API** | Ponto de entrada único; roteia tráfego para o ALB; escolhido por suportar SSE sem o timeout de 29s do REST API |
| **ALB** | Distribui requisições entre as tasks ECS; health check nas instâncias |
| **ECS (Spring Boot)** | Lógica de negócio stateless; serve HTTP + SSE; consome fila SQS no mesmo processo |
| **AWS Cognito** | Autenticação OAuth2 (Google/GitHub); emite JWT validado stateless pelo app |
| **AWS S3** | Armazenamento de arquivos brutos das sources; chave `{userId}/{notebookId}/{sourceId}/{filename}` |
| **AWS SQS** | Desacopla upload de arquivo do processamento; DLQ para mensagens com falha após retentativas |
| **RDS PostgreSQL + pgvector** | Metadados do domínio + chunks com vetores de embedding; índice HNSW para similarity search |
| **LLM Provider** | Geração de embeddings e respostas de chat; interface OpenAI-compatible (Bedrock ou OpenRouter) |

---

## 3. Fluxos de Dados

### 3.1 Upload e Ingestão de Source (Async Request-Reply)

```
[Browser]
    │
    │  POST /api/v1/notebooks/{id}/sources
    │  (multipart/form-data ou JSON com URL)
    │
    ▼
[Spring Boot — request síncrono]
    │── 1. Valida JWT e ownership do notebook
    │── 2. Cria registro em `sources` com status = PENDING
    │── 3. Upload do arquivo para S3 (só FILE; URL não acessa o site aqui)
    │        chave: {userId}/{notebookId}/{sourceId}/{filename}
    │── 4. Grava evento INGESTION_REQUESTED em `tb_outbox` (PENDING) na MESMA transação do passo 2
    │── 5. Retorna 202 Accepted + { "sourceId": "...", "status": "PENDING" }
    │
    ▼ [assíncrono — Outbox relay, @Scheduled em cada instância]
    │── SELECT ... FOR UPDATE SKIP LOCKED (lote) → publica no SQS → status SENT
    │   falha: attempts++, backoff exponencial (next_attempt_at); estourou max-attempts → FAILED
    │   entrega at-least-once; o consumer é idempotente (source READY é ignorada)
    │
    ▼ [assíncrono — SQS Consumer no mesmo app]
    │
    │── 6.  Atualiza source.status = PROCESSING
    │── 7.  URL sem snapshot: GET https (`WebPagePort`) e grava o HTML bruto no S3
    │── 8.  Baixa do S3 e extrai texto via Apache Tika
    │── 9.  Chunking: blocos de ~512 tokens com overlap de ~50 tokens
    │── 9b. Enriquece cada chunk via LLM: `excerpt_keywords` (KeywordMetadataEnricher)
    │       e `section_summary` (SummaryMetadataEnricher); falha aqui => FAILED
    │── 10. Gera embeddings via Spring AI EmbeddingModel (batch)
    │── 11. Persiste chunks + vetores em `source_chunks` (pgvector)
    │── 12. Atualiza source.status = READY
    │       erro permanente => FAILED e ack; temporário => reentrega, FAILED só no último recebimento
    │
    ▼
[Browser faz polling: GET /api/v1/notebooks/{id}/sources/{sourceId}]
```

### 3.2 Chat com RAG e SSE

```
[Browser]
    │
    │  POST /api/v1/conversations/{id}/messages
    │  { "content": "Qual o prazo de entrega?" }
    │  Accept: text/event-stream
    │
    ▼
[Spring Boot]
    │── 1. Valida JWT e ownership da conversa
    │── 2. Recupera activeSourceIds da conversa
    │── 3. Monta prompt:
    │        [System] Você é um assistente... + quando buscar + nomes das fontes ativas
    │        [History] últimos 20 eventos da sessão (Spring AI Session)
    │        [User] "Qual o prazo de entrega?"
    │── 4. Chama LLM provider com streaming e a tool `search_kbs(query)`
    │        (sem sources READY a tool não é oferecida)
    │── 5. Só se o modelo pedir `search_kbs`:
    │        embedding da query + pgvector (cosseno, top 5, threshold 0.7)
    │        filtrado por source_id IN activeSourceIds (definido pelo backend)
    │        trechos voltam ao modelo como resultado da tool; ele então responde
    │
    ▼ [SSE stream — token a token]
    │
    │  data: {"token": "O "}
    │  data: {"token": "prazo "}
    │  ...
    │  data: {"done": true, "messageId": "..."}
    │
    ▼ [após stream completo]
    │── 6. Sessão guarda pergunta, resposta e mensagens de tool; `sources` ficam ligadas à resposta
```

### 3.3 Geração de Quiz (assíncrona, com polling)

```
[Browser] POST /api/v1/conversations/{id}/quizzes
    │
    ▼
[Spring Boot]
    │── 1. Cria `tb_quizzes` (PENDING) e responde 202 { quizId }
    │── 2. Dispara o worker em thread virtual
    ▼ [assíncrono]
    │── 3. status = PROCESSING
    │── 4. Backfill: chunks das sources ativas sem `excerpt_keywords` são enriquecidos
    │       e atualizados in-place em `vector_store.metadata` (embedding intocado)
    │── 5. Top-5 keywords por contagem (SQL sobre `vector_store.metadata`)
    │── 6. similaritySearch por keyword (filtro de sources ativas) => chunks de contexto
    │── 7. 1 chamada LLM com structured output (json_schema, OpenRouter require_parameters)
    │── 8. Valida (5 x 4, 1 correta; 1 retry), embaralha opções, status = COMPLETED (ou FAILED)
    ▼
[Browser faz polling a cada 2s: GET /api/v1/conversations/{id}/quizzes/{quizId}]
```

---

## 4. CI/CD (GitHub Actions)

Entrypoint único `.github/workflows/pipeline.yml` (PR e push em `develop|main`). O job `changes` (`dorny/paths-filter`) decide quais trilhas rodam; `infra.yml`, `backend.yml` e `frontend.yml` são workflows reutilizáveis (`workflow_call`). Deploy da app **nunca** roda `terraform` — infra e app são jobs distintos, mas em push o deploy de app só começa depois do `apply` (`success`) ou sem ele (`skipped`, commit não tocou `infra/**`); `apply` com falha/cancelado bloqueia o deploy. Em PR as trilhas são independentes.

```
push:  changes ─▶ infra (apply) ─▶ backend-cd  (push-dev → deploy)
                              └─▶ frontend-cd (push-dev → deploy)
PR:    changes ─▶ infra (ci + plan) | backend-ci | frontend-ci
```

```
PR → develop|main         push → develop  (ambiente dev)          push → main  (ambiente prod)
─────────────────         ─────────────────────────────────        ───────────────────────────────────
backend.yml   ci          push-dev  build + push :<sha>-dev        promote-backend-prod  retag :<sha>-prod
  ./mvnw package          deploy-backend-dev  ECS                   deploy-backend-prod   ECS
frontend.yml  ci          push-dev  build + artifact dist/         promote-frontend-prod dist/ do run de dev
  lint + build            deploy-frontend-dev  S3 + CloudFront      deploy-frontend-prod  S3 + CloudFront
infra.yml     ci + plan   apply (dev)  envs/dev + state S3       apply (prod)  envs/prod + state S3
  fmt/validate/plan       (sem rebuild em prod: mesmo artefato do dev pra backend e frontend)
```

- **`develop` = dev, `main` = prod.** Prod nunca rebuilda: backend reusa a imagem `develop:<sha>-dev` (retag pra `production:<sha>-prod`), frontend reusa o artifact `frontend-dist-<sha>` do run de `develop` (retenção 7 dias). Se não achar, o job falha — sem fallback de rebuild. Por isso `main` deve receber o mesmo sha testado em `develop` (fast-forward).
- **Deploy backend** (`.github/actions/deploy-ecs`): copia a task definition atual do service, troca a imagem, `register-task-definition`, `update-service --force-new-deployment`, `wait services-stable` e confere via `describe-services` que o service roda a nova revisão.
- **Deploy frontend**: `aws s3 sync dist --delete` + `create-invalidation /*`.
- **Auth AWS**: OIDC, role `arn:aws:iam::069765036136:role/ghactions-rag-enterprise` (dev e prod), sem access key.
- **State Terraform**: backend S3 parcial em `infra/backend.tf` (`use_lockfile = true`, sem DynamoDB). Bucket, region e key entram no `init` via `-backend-config`; no CI vêm do env do `infra.yml` (`TF_STATE_BUCKET`, `TF_STATE_REGION`) e a key é `rag-enterprise/<env>/terraform.tfstate`. A role OIDC precisa de `s3:ListBucket`, `GetObject`, `PutObject` e `DeleteObject` no bucket (o delete é do lockfile). O job `ci` usa `init -backend=false`, sem credenciais.
- **Terraform (`infra.yml`)**: `develop` usa `infra/envs/dev/terraform.tfvars`, `main` usa `infra/envs/prod/terraform.tfvars`. PR: `ci` (fmt + validate, sem AWS) e `plan` (lê o state, `-lock=false`, não altera nada; ambiente pela branch base). Push: `apply` (`plan -out=tfplan` + `apply tfplan`, com `environment` dev/prod, então dá pra exigir reviewers em prod). Init compartilhado em `.github/actions/terraform-init`.
- **Destroy**: `infra.yml` via `workflow_dispatch` (escolhe `dev`/`prod`); aborta se `infra/destroy_config.json` tiver `false` pro ambiente. Nunca roda em push.

### Pré-requisitos pro deploy funcionar de ponta a ponta

Jobs `deploy-*` falham até a infra real existir (hoje `infra/` só tem o bucket dummy) e as variables abaixo serem preenchidas. Criar GitHub **Environments** `dev` e `prod` (Settings → Environments), cada um com as mesmas variables, valores do respectivo ambiente:

| Variable | Uso |
|---|---|
| `ECS_CLUSTER_NAME` | cluster ECS do ambiente |
| `ECS_SERVICE_NAME` | service ECS do backend |
| `FRONTEND_BUCKET_NAME` | bucket S3 do frontend |
| `CLOUDFRONT_DISTRIBUTION_ID` | distribuição CloudFront do frontend |

Também: role OIDC com trust pro repo (já criada), repositórios ECR `buildrun-ragenterprise/develop` e `/production` (já criados). Recomendado: required reviewers no Environment `prod` e branch protection exigindo os checks `ci`.

### Rollback manual

Não há rollback automático. Re-apontar pra versão anterior:

- **Backend**: `aws ecs update-service --cluster <cluster> --service <service> --task-definition <ARN da revisão anterior>` (revisões antigas ficam registradas), ou re-rodar o job de deploy do commit anterior (imagem `<sha>-prod` continua no ECR).
- **Frontend**: re-rodar o workflow `frontend` do commit anterior (artifact vale por 7 dias), ou `aws s3 sync` de um `dist/` baixado do run antigo + `create-invalidation`.

## 5. Arquitetura do backend (hexagonal)

`app/backend-api`, pacote `tech.buildrun.notebooklm`. Regra de dependência: `adapter` e `config` dependem de `core`; `core` não depende de nada externo (Spring, JPA, AWS, Spring AI, Jackson). Verificado por `HexagonalArchitectureTest` (ArchUnit).

```
tech.buildrun.notebooklm
├── core
│   ├── domain/        entidades e regras (Notebook, Source, Conversation, Quiz, User...), sem setters (Tell, Don't Ask)
│   ├── port/in/       casos de uso expostos (<Verbo><Objeto>Port)
│   ├── port/out/      I/O que o core precisa (persistence, FileStorage, IngestionQueue, ChatCompletion, ...)
│   └── usecase/       uma classe por caso de uso (<Verbo><Objeto>UseCase), implementa um port/in
├── adapter
│   ├── in/web/        controller, dto, mapper, sse, security, error, logging
│   ├── in/messaging/  SqsIngestionListener
│   ├── in/scheduling/ OutboxScheduler (relay e retenção do outbox)
│   └── out/           persistence (JpaEntity + mapper + RepositoryAdapter), storage (S3), queue (SQS),
│                      vector (pgvector), web (fetch de URLs), ai (OpenAI, Tika, enrichment, tools), async
└── config/            wiring: beans dos use cases, Security, WebMvc, ChatClient
```

Pontos de I/O: HTTP/SSE e SQS entram por `adapter/in`; Postgres, S3, SQS, pgvector, OpenAI, Tika e web (`WebContentPort`) saem por `adapter/out`, sempre atrás de um port de `core/port/out`.

Convenções: sem comentários inline (Javadoc só quando indispensável); novos casos de uso entram como `<Verbo><Objeto>UseCase` + `<Verbo><Objeto>Port` e são registrados por `@Bean` em `config/`.

Tool `fetchUrl` (agente lê URLs): `WebFetchTool` delega a `WebContentPort`, implementado por `HttpWebContentAdapter`. Mitigação de SSRF por denylist em `UrlGuard` (só http/https; bloqueia localhost, `.internal`, `.local` e IPs loopback/privados/link-local/ULA após resolver DNS, inclusive a cada redirect, máx. 3). Limites: 1 MiB de corpo, 20 000 caracteres devolvidos, timeouts 3 s/10 s. Falhas voltam ao LLM como `ERRO: <mensagem>`, sem exceção. Risco residual: DNS rebinding (a conexão resolve o DNS de novo).

Sources URL usam o mesmo adapter via `WebPagePort`: só `https`, 5 MiB, bytes brutos. Falhas viram `SourceErrorCode` (mensagem fixa, sem detalhe interno); o risco de DNS rebinding vale aqui com URL informada direto pelo usuário.

## 6. Observabilidade (logs JSON, dashboard e alarmes)

O backend loga em JSON (formato `logstash` do Spring Boot, `logging.structured.format.console`), uma linha por evento, em todos os perfis. Campos de topo: `service`, `env`, MDC (`requestId`, `userId`, `sub`), e dados de negócio via SLF4J fluent API (mensagem constante + `addKeyValue`). Stack trace vai em `stack_trace`.

| Evento (`message`) | Campos principais |
|---|---|
| `Request end` | `method`, `path`, `route` (template, usar em `stats by`), `status`, `durationMs`. `/actuator/**` só loga se 5xx. Para SSE mede só até o handler retornar. |
| `External call` | `integration` (`openrouter`, `s3`, `sqs`, `pgvector`), `operation`, `outcome` (`ok`/`error`), `durationMs` |
| `SSE stream out` / `SSE stream failed` | `conversationId`, `outcome`, `ttfbMs`, `durationMs` |
| `Consumer out` / `Source enrichment` | `sourceId`, `chunks`, `durationMs` |

Sem conteúdo do usuário nos logs (`Controller in` só loga UUIDs).

Dashboard `<project>-<env>-service-health` e alarmes (DLQ, 5xx, idade da fila, tasks saudáveis, `ERROR`, erro por integração) são criados pelo módulo `infra/modules/observability` e notificam o tópico SNS `<prefix>-alerts` (`alert_email`; confirmar a subscription pelo e-mail).

```
fields @timestamp, requestId, route, status, durationMs
| filter message = "Request end" and status >= 500
| stats pct(durationMs,95) by route, bin(5m)
```

## 7. Tracing (OpenTelemetry)

Só traces, 100% de amostragem, sem código de instrumentação: o OpenTelemetry Java agent (`Dockerfile`) lê `app/backend-api/otel-config.yaml` e exporta OTLP para `localhost:4318`.

```
local: app ──▶ Jaeger (docker compose, UI :16686)
ECS:   app ──▶ sidecar adot-collector ──▶ X-Ray (OTLP) ──▶ CloudWatch
```

- Spans automáticos: HTTP, Spring Data, Hibernate, JDBC, S3, consumo SQS, chamadas HTTP (OpenRouter, web fetch). Sem modelo nem tokens do LLM.
- Descartados: `/actuator/*`, poll/purge do outbox, JDBC sem pai (boot). Por isso o envio ao SQS não aparece e a ingestão é um trace próprio.
- Logs JSON ganham `trace_id` e `span_id`, para cruzar com o trace.
- O collector não é essencial: se cair, a app continua.
