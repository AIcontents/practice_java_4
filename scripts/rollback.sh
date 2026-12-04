#!/usr/bin/env bash
# Возврат к предыдущему образу приложения (данные БД не затрагиваются: миграции обратно совместимы).
# Использование: scripts/rollback.sh              - к предыдущему успешно развёрнутому тегу
#                scripts/rollback.sh <тег-образа> - к указанному тегу (идентификатор коммита)
set -euo pipefail
cd "$(dirname "$0")/.."

TARGET="${1:-}"
if [ -z "$TARGET" ]; then
    [ -f .deploy/previous_tag ] || { echo "Нет сохранённой предыдущей версии (.deploy/previous_tag)" >&2; exit 1; }
    TARGET="$(cat .deploy/previous_tag)"
fi
echo "Возврат к образу с тегом ${TARGET}"
exec scripts/deploy.sh "$TARGET"
