#!/usr/bin/env bash
# Restaura um backup criado por backup.sh. APAGA os dados atuais do banco.
#
#   infrastructure/scripts/restore.sh caminho/do/arquivo.dump --confirmar
#
# Pare o backend antes (docker compose ... stop backend) e suba-o depois: o Flyway
# confere as migrations na inicialização.
set -euo pipefail

FILE="${1:?informe o arquivo .dump}"
if [ "${2:-}" != "--confirmar" ]; then
  echo "Isto substitui todos os dados do banco por $FILE. Rode de novo com --confirmar." >&2
  exit 1
fi
COMPOSE_FILE="${COMPOSE_FILE:-infrastructure/production/docker-compose.prod.yml}"
ENV_FILE="${ENV_FILE:-infrastructure/production/.env.production}"

docker compose -f "$COMPOSE_FILE" --env-file "$ENV_FILE" exec -T postgres \
  sh -c 'pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --clean --if-exists --no-owner --single-transaction' < "$FILE"

# O pg_restore com --no-owner recria as tabelas como o dono do schema; o usuário
# de runtime precisa dos privilégios de volta (o mesmo GRANT das migrations).
docker compose -f "$COMPOSE_FILE" --env-file "$ENV_FILE" exec -T postgres \
  sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO \"$POSTGRES_APP_USER\"; REVOKE ALL ON flyway_schema_history FROM \"$POSTGRES_APP_USER\";"'
echo "Restauração concluída a partir de $FILE."
