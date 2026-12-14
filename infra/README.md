# infra/

Raiz Terraform única para `dev` e `prod`. Conta AWS `069765036136`, região
`us-east-2`. Sem NAT gateway, sem ACM/Route53 (domínios padrão).

## Bootstrap manual (fora do Terraform)

Antes do primeiro `init`, criar manualmente por ambiente:

1. **Bucket de state** (`rag-enterprise-tfstate-<env>`, ver `envs/<env>/backend.hcl`):
   - versionamento habilitado
   - SSE (AES256 ou KMS)
   - block public access total
   - o state contém a senha do RDS e a chave do OpenRouter — acesso restrito à role OIDC e a quem faz apply manual
2. **Repositórios ECR** `buildrun-ragenterprise/develop` e `buildrun-ragenterprise/production` (change `add-cicd-github-actions`)
3. **Role OIDC** `ghactions-rag-enterprise` (trust do GitHub Actions), com a policy abaixo

Nenhum desses recursos é gerenciado por este Terraform.

## Permissões exigidas pela role OIDC `ghactions-rag-enterprise`

- ECR: `ecr:GetAuthorizationToken`, `ecr:BatchCheckLayerAvailability`, `ecr:PutImage`, `ecr:InitiateLayerUpload`, `ecr:UploadLayerPart`, `ecr:CompleteLayerUpload`, `ecr:BatchGetImage`
- ECS: `ecs:DescribeTaskDefinition`, `ecs:RegisterTaskDefinition`, `ecs:UpdateService`, `ecs:DescribeServices`
- IAM: `iam:PassRole` **restrito** aos ARNs de `rag-<env>-exec` e `rag-<env>-task`, com condição `iam:PassedToService = ecs-tasks.amazonaws.com` — nunca `Resource: "*"`
- S3: sync no bucket `frontend` (`s3:PutObject`, `s3:DeleteObject`, `s3:ListBucket`)
- CloudFront: `cloudfront:CreateInvalidation`
- State: `s3:GetObject`/`PutObject`/`ListBucket` no bucket de state (com `use_lockfile`, sem DynamoDB)
- Apply: permissões de criação/atualização dos recursos de cada módulo (VPC, RDS, S3, SQS, Secrets Manager, Cognito, ALB, ECS, API Gateway, CloudFront, **CloudWatch** dashboards/alarmes/metric filters e SNS) para o `terraform apply` do próprio job de infra

A mesma role cobre `dev` e `prod`; mitigar com `sub` do OIDC limitado a branches (`develop`, `main`) e GitHub Environments com aprovação manual em prod.

## Observabilidade (dashboard e alarmes)

Módulo `modules/observability`: dashboard `<project>-<env>-service-health`, metric filters sobre o log JSON, alarmes (DLQ, 5xx, idade da fila, tasks saudáveis, `ERROR`, erro por integração) e tópico SNS `<prefix>-alerts`.

- Defina `alert_email` no `terraform.tfvars` do ambiente. A subscription SNS fica `PendingConfirmation` até clicar no link do e-mail.
- Os widgets de `route`, `External call` e SSE só têm dados depois do deploy do backend com os logs novos.
- Request metrics do bucket de sources (`EntireBucket`) são cobradas por métrica.

## Tracing (X-Ray): passo manual, uma vez por conta e região

A task ECS tem um sidecar `adot-collector` que envia os traces ao endpoint OTLP do X-Ray, que exige o
**Transaction Search**. A configuração vale para a conta e região inteiras (dev e prod juntos), por isso
fica fora do Terraform. Gera custo de ingestão de spans no CloudWatch Logs.

```bash
REGION=us-east-2
ACCOUNT=$(aws sts get-caller-identity --query Account --output text)   # confira antes de continuar

aws logs put-resource-policy --region "$REGION" --policy-name TransactionSearchXRayAccess --policy-document '{
  "Version": "2012-10-17",
  "Statement": [{
    "Sid": "TransactionSearchXRayAccess",
    "Effect": "Allow",
    "Principal": { "Service": "xray.amazonaws.com" },
    "Action": "logs:PutLogEvents",
    "Resource": [
      "arn:aws:logs:'"$REGION"':'"$ACCOUNT"':log-group:aws/spans:*",
      "arn:aws:logs:'"$REGION"':'"$ACCOUNT"':log-group:/aws/application-signals/data:*"
    ],
    "Condition": {
      "ArnLike": { "aws:SourceArn": "arn:aws:xray:'"$REGION"':'"$ACCOUNT"':*" },
      "StringEquals": { "aws:SourceAccount": "'"$ACCOUNT"'" }
    }
  }]
}'
aws xray update-trace-segment-destination --region "$REGION" --destination CloudWatchLogs
aws xray update-indexing-rule --region "$REGION" --name Default \
  --rule '{"Probabilistic": {"DesiredSamplingPercentage": 100}}'
```

Traces: console do CloudWatch, em X-Ray traces / Transaction Search. Erros do collector: log group da
app, streams `otel/...`.

## Init e plan por ambiente

```bash
cd infra

terraform init -backend-config=envs/dev/backend.hcl

terraform plan  -var-file=envs/dev/terraform.tfvars
terraform apply -var-file=envs/dev/terraform.tfvars
```

`openrouter_api_key` tem default placeholder (`infra/variables.tf`) — **nunca
passa pelo CI nem pelo `TF_VAR`**. `terraform plan`/`apply` sempre roda com
`-input=false`: sem valor real ele não trava esperando input, só usa o
placeholder. O `aws_secretsmanager_secret_version` do módulo `secret` tem
`lifecycle { ignore_changes = [secret_string] }`, então o placeholder só é
gravado na criação do secret — applies seguintes não sobrescrevem.

**Valor real da chave (manual, uma vez por ambiente, depois do primeiro apply):**

```bash
aws secretsmanager put-secret-value \
  --secret-id "rag/dev/app" \
  --secret-string "$(aws secretsmanager get-secret-value --secret-id rag/dev/app --query SecretString --output text | jq --arg key "<chave openrouter real>" '.openrouter_api_key = $key')"
```

Trade-off aceito: como `ignore_changes` cobre o JSON inteiro, uma rotação da
senha do RDS feita pelo Terraform (troca de `random_password`) também não
chega ao secret automaticamente depois do primeiro apply — precisa do mesmo
`put-secret-value` manual atualizando `password` junto.

Trocar `dev` por `prod` (e reexecutar `init -reconfigure` ao alternar de backend)
para o outro ambiente.

## Ordem de apply em camadas (guia; Terraform resolve pelo grafo)

1. bootstrap manual (bucket de state)
2. `network`, `s3-bucket` (x2), `sqs-queue`, `cloudfront-spa`, `cognito-user-pool`
3. `rds-postgres`, `secret`, `alb`, `ecs-cluster`
4. `ecs-service` (cria as regras de SG cruzadas com `alb-sg`/`db-sg`)
5. `api-gateway-http` (cria as regras `vpclink-sg` ↔ `alb-sg`)

Use `-target=module.<nome>` só para depuração pontual.

## Destroy

`terraform destroy` só deve rodar se `destroy_config.json` tiver `true` para o
ambiente alvo, e nunca dentro do mesmo fluxo automático do `apply`. Em prod,
`deletion_protection = true` no RDS bloqueia o destroy até ser desligado
manualmente.
