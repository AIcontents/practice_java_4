#!/usr/bin/env bash
# Резервная копия базы данных: pg_dump (формат custom) внутри контейнера db и копирование на хост.
# Использование: scripts/backup.sh            -> backups/helpdesk_<дата>.dump
set -euo pipefail
cd "$(dirname "$0")/.."

BACKUP_DIR="${BACKUP_DIR:-backups}"
FILE="${BACKUP_DIR}/helpdesk_$(date +%Y%m%d_%H%M%S).dump"
mkdir -p "$BACKUP_DIR"

# имя БД и пользователь берутся из окружения контейнера db (переменные POSTGRES_*)
docker compose exec -T db sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc -f /tmp/backup.dump'
docker compose cp db:/tmp/backup.dump "$FILE"
docker compose exec -T db rm -f /tmp/backup.dump

echo "Резервная копия создана: ${FILE} ($(wc -c < "$FILE") байт)"
