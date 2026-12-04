#!/usr/bin/env bash
# Проверка работоспособности развёрнутого приложения (только чтение, данные не меняются).
# Использование: scripts/smoke-test.sh            (BASE_URL по умолчанию http://localhost:${APP_PORT:-8080})
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:${APP_PORT:-8080}}"
RETRIES="${RETRIES:-30}"
DELAY="${DELAY:-5}"

fetch() { curl -fsS --max-time 10 "$BASE_URL$1"; }

echo "Проверка ${BASE_URL}"

# 1. приложение запущено и база данных доступна (ожидаем готовность до RETRIES * DELAY секунд)
ready=0
for _ in $(seq 1 "$RETRIES"); do
    if fetch /actuator/health 2>/dev/null | grep -q '"status":"UP"'; then
        ready=1
        break
    fi
    sleep "$DELAY"
done
[ "$ready" = 1 ] || { echo "FAIL: /actuator/health не вернул UP" >&2; exit 1; }
echo "ok: health UP"

# 2. чтение из БД через Java-слой: справочник категорий не пуст
fetch /api/categories | grep -q '"name"' || { echo "FAIL: справочник категорий пуст" >&2; exit 1; }
echo "ok: справочник категорий"

# 3. список заявок (JDBC, пагинация)
fetch '/api/tickets?size=1' | grep -q '"totalElements"' || { echo "FAIL: список заявок" >&2; exit 1; }
echo "ok: список заявок"

# 4. Kotlin-отчёт (Java-контроллер -> Kotlin-сервис -> Java-интерфейс -> БД)
fetch '/api/reports/summary?from=2000-01-01T00:00:00Z&to=2100-01-01T00:00:00Z' \
    | grep -q '"createdCount"' || { echo "FAIL: отчёт GET /api/reports/summary" >&2; exit 1; }
echo "ok: отчёт (Kotlin)"

# 5. OpenAPI-описание доступно
fetch /v3/api-docs | grep -q '/api/tickets' || { echo "FAIL: /v3/api-docs" >&2; exit 1; }
echo "ok: OpenAPI"

echo "Все проверки пройдены"
