#!/usr/bin/env bash
# Sobe o backend com o OpenTelemetry Java agent (traces no Jaeger: http://localhost:16686).
# Requer: app/local/start_local.sh já rodado uma vez (provisiona o ambiente e preenche o .env).
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")"

if [ -f .env ]; then
  set -a # exporta tudo que o .env definir
  source .env
  set +a
fi

exec ./mvnw spring-boot:run \
  -Dspring-boot.run.agents="$PWD/opentelemetry-javaagent.jar" \
  -Dspring-boot.run.jvmArguments=-Dotel.config.file=otel-config.yaml \
  "$@"
