#!/usr/bin/env bash
# Развёртывание образа с заданным тегом (тег = идентификатор коммита) и проверка работоспособности.
# Если проверка не пройдена, автоматически выполняется возврат к ранее развёрнутому образу.
# Использование: scripts/deploy.sh <тег-образа>
# Требования: docker compose v2, файл .env с APP_IMAGE и POSTGRES_* (на стенде его создаёт pipeline).
set -euo pipefail
cd "$(dirname "$0")/.."

TAG="${1:?Использование: scripts/deploy.sh <тег-образа>}"
STATE_DIR=".deploy"
mkdir -p "$STATE_DIR"
touch .env

set_env() { # ключ значение - обновить или добавить строку в .env
    local key="$1" value="$2"
    if grep -q "^${key}=" .env; then
        sed -i "s|^${key}=.*|${key}=${value}|" .env
    else
        echo "${key}=${value}" >> .env
    fi
}

bring_up() {
    docker compose up -d --no-build --wait --wait-timeout 180
}

PREVIOUS=""
[ -f "$STATE_DIR/current_tag" ] && PREVIOUS="$(cat "$STATE_DIR/current_tag")"
echo "Развёртывание образа с тегом ${TAG} (текущая версия: ${PREVIOUS:-нет})"

set_env APP_TAG "$TAG"
docker compose pull app
if bring_up && scripts/smoke-test.sh; then
    if [ -n "$PREVIOUS" ] && [ "$PREVIOUS" != "$TAG" ]; then
        echo "$PREVIOUS" > "$STATE_DIR/previous_tag"
    fi
    echo "$TAG" > "$STATE_DIR/current_tag"
    IMAGE_REF="$(docker compose config --images | grep -m1 ":${TAG}$" || true)"
    echo "Развёрнут образ: ${IMAGE_REF:-$TAG}"
    echo "ID образа: $(docker inspect --format '{{.Id}}' "${IMAGE_REF:-$TAG}" 2>/dev/null || echo н/д)"
    exit 0
fi

echo "ОШИБКА: версия ${TAG} не прошла проверку. Последние строки журнала приложения:" >&2
docker compose logs --tail=60 app >&2 || true

if [ -n "$PREVIOUS" ] && [ "$PREVIOUS" != "$TAG" ]; then
    echo "Автоматический возврат к предыдущему образу: ${PREVIOUS}" >&2
    set_env APP_TAG "$PREVIOUS"
    docker compose pull app || true
    if bring_up && scripts/smoke-test.sh; then
        echo "Возврат выполнен: работает версия ${PREVIOUS}" >&2
    else
        echo "ОШИБКА: возврат к ${PREVIOUS} также не удался, требуется ручная диагностика" >&2
    fi
else
    echo "Предыдущей версии нет - возврат невозможен (первое развёртывание)" >&2
fi
exit 1
