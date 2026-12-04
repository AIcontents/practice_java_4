#!/usr/bin/env bash
# Восстановление резервной копии в ОТДЕЛЬНУЮ тестовую базу и сравнение числа записей с рабочей базой.
# Использование: scripts/restore.sh backups/helpdesk_<дата>.dump [имя_тестовой_базы]
# Рабочая база не затрагивается; по умолчанию создаётся база helpdesk_restore.
set -euo pipefail
cd "$(dirname "$0")/.."

FILE="${1:?Использование: scripts/restore.sh <файл.dump> [имя_тестовой_базы]}"
TARGET_DB="${2:-helpdesk_restore}"

[ -f "$FILE" ] || { echo "Файл не найден: $FILE" >&2; exit 1; }

PROD_DB="$(docker compose exec -T db sh -c 'printf %s "$POSTGRES_DB"')"
if [ "$TARGET_DB" = "$PROD_DB" ]; then
    echo "Отказ: ${TARGET_DB} - рабочая база. Укажите другое имя тестовой базы." >&2
    exit 1
fi

docker compose cp "$FILE" db:/tmp/restore.dump
docker compose exec -T db sh -c "
    set -e
    dropdb -U \"\$POSTGRES_USER\" --if-exists '${TARGET_DB}'
    createdb -U \"\$POSTGRES_USER\" '${TARGET_DB}'
    pg_restore -U \"\$POSTGRES_USER\" -d '${TARGET_DB}' --no-owner --exit-on-error /tmp/restore.dump
    rm -f /tmp/restore.dump
"
echo "Копия восстановлена в базу: ${TARGET_DB}"

count() { # база таблица
    docker compose exec -T db sh -c "psql -U \"\$POSTGRES_USER\" -d '$1' -tAc 'SELECT count(*) FROM $2'"
}
status=0
printf '%-26s %12s %12s\n' "таблица" "рабочая" "восстановл."
for table in categories tickets ticket_status_history; do
    a="$(count "$PROD_DB" "$table")"
    b="$(count "$TARGET_DB" "$table")"
    mark="ok"
    [ "$a" = "$b" ] || { mark="РАСХОЖДЕНИЕ"; status=1; }
    printf '%-26s %12s %12s  %s\n' "$table" "$a" "$b" "$mark"
done
exit "$status"
