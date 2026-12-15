#!/usr/bin/env bash
# Backup do banco do BarblyDigital (formato custom do pg_dump, comprimido).
#
#   infrastructure/scripts/backup.sh [diretório] [dias-de-retenção]
#
# Padrões: ./backups e 14 dias. Agende diariamente (cron/systemd timer) e copie os
# arquivos para outro local (ex.: bucket com criptografia). Os backups contêm dados
# pessoais: proteja o diretório e respeite a política de retenção (docs/security.md).
set -euo pipefail

DIR="${1:-./backups}"
KEEP_DAYS="${2:-14}"
COMPOSE_FILE="${COMPOSE_FILE:-infrastructure/production/docker-compose.prod.yml}"
ENV_FILE="${ENV_FILE:-infrastructure/production/.env.production}"

mkdir -p "$DIR"
chmod 700 "$DIR"
FILE="$DIR/barberflow-$(date -u +%Y%m%dT%H%M%SZ).dump"

# Usuário dono do schema (tem acesso a todas as linhas; o de runtime é limitado pelo RLS).
docker compose -f "$COMPOSE_FILE" --env-file "$ENV_FILE" exec -T postgres \
  sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc --no-owner' > "$FILE.partial"
mv "$FILE.partial" "$FILE"
chmod 600 "$FILE"

# Confere se o arquivo é um dump válido antes de apagar os antigos.
docker compose -f "$COMPOSE_FILE" --env-file "$ENV_FILE" exec -T postgres pg_restore --list < "$FILE" > /dev/null

find "$DIR" -name 'barberflow-*.dump' -type f -mtime +"$KEEP_DAYS" -delete
echo "Backup criado: $FILE ($(du -h "$FILE" | cut -f1))"
