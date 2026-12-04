# Инструкция по эксплуатации

## 1. Требования
Docker Engine и Docker Compose v2 (`docker compose version`). Для запуска сервиса JDK не нужен - приложение собирается
внутри Docker. Скрипты в `scripts/` - bash (Linux, macOS, Git Bash или WSL в Windows); для PowerShell ниже приведены
эквивалентные команды `docker compose`.

## 2. Запуск
```bash
cp .env.example .env              # задайте POSTGRES_PASSWORD (файл .env в Git не попадает)
docker compose up -d --build      # сборка образа, запуск PostgreSQL и приложения
docker compose ps                 # db и app должны перейти в состояние healthy
```
Миграции Flyway применяются автоматически при старте приложения (`docker compose logs app | grep -i flyway`).
Профиль `SPRING_PROFILES_ACTIVE=demo` (значение по умолчанию в `.env.example`) дополнительно загружает 10
демонстрационных заявок; для «чистой» базы оставьте переменную пустой.

Адреса: Swagger UI `http://localhost:8080/swagger-ui.html`, OpenAPI `http://localhost:8080/v3/api-docs`,
health check `http://localhost:8080/actuator/health`. Запросы можно выполнять из Swagger UI или из файла
[`http/requests.http`](../http/requests.http).

Остановка: `docker compose stop` (данные сохраняются), `docker compose down` (контейнеры удаляются, данные сохраняются),
**`docker compose down -v` удаляет том и все данные**.

## 3. Проверка сохранности данных после перезапуска
```bash
# 1. создать заявку (в Swagger UI или командой)
curl -s -X POST http://localhost:8080/api/tickets -H 'Content-Type: application/json' \
     -d '{"title":"Проверка сохранности","categoryId":1}'

# 2. перезапустить контейнеры, затем полностью пересоздать их
docker compose restart
docker compose down && docker compose up -d

# 3. дождаться healthy и убедиться, что заявка на месте
curl -s 'http://localhost:8080/api/tickets?q=сохранности'
```
Ожидаемый результат: заявка найдена, `totalElements` равен 1. Данные лежат в томе `pgdata`, который переживает
пересоздание контейнеров.

## 4. Health check и логи
* Приложение: `GET /actuator/health` -> `{"status":"UP"}`; статус включает проверку подключения к БД.
  Проба готовности: `/actuator/health/readiness`. При недоступной БД ответ `503` и `"status":"DOWN"`.
* База данных: `pg_isready` в `healthcheck` сервиса `db`; приложение стартует только после `service_healthy`.
* Статус контейнеров: `docker compose ps` (колонка STATUS: `healthy`/`unhealthy`).
* Логи пишутся в стандартные потоки контейнеров (stdout/stderr), Docker хранит три файла по 10 МБ:
  ```bash
  docker compose logs -f app             # журнал приложения в реальном времени
  docker compose logs --since 10m app    # за последние 10 минут
  docker compose logs db --tail 50       # журнал PostgreSQL
  ```
  Подробность логов приложения можно поднять переменной окружения `LOGGING_LEVEL_RU_HELPDESK=DEBUG`
  (добавьте её в `environment` сервиса `app`).

## 5. Резервное копирование и восстановление
### Резервная копия
```bash
scripts/backup.sh          # создаёт backups/helpdesk_<дата_время>.dump (формат pg_dump -Fc)
```
Эквивалент без скрипта (подходит для PowerShell):
```bash
docker compose exec -T db sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc -f /tmp/backup.dump'
docker compose cp db:/tmp/backup.dump ./backups/helpdesk.dump
```
Файлы копий - в каталоге `backups/` (в Git не попадает); храните их вне сервера.

### Восстановление в отдельную тестовую базу и проверка
```bash
scripts/restore.sh backups/helpdesk_20260310_101500.dump          # по умолчанию - база helpdesk_restore
```
Скрипт создаёт отдельную базу, восстанавливает копию и сравнивает число записей с рабочей базой:
```
таблица                         рабочая  восстановл.
categories                            6            6  ok
tickets                              10           10  ok
ticket_status_history                21           21  ok
```
Рабочая база при этом не затрагивается; скрипт отказывается восстанавливать в рабочую базу.

Эквивалент без скрипта:
```bash
docker compose cp ./backups/helpdesk.dump db:/tmp/restore.dump
docker compose exec db sh -c 'createdb -U "$POSTGRES_USER" helpdesk_restore && pg_restore -U "$POSTGRES_USER" -d helpdesk_restore --no-owner /tmp/restore.dump'
docker compose exec db sh -c 'psql -U "$POSTGRES_USER" -d helpdesk_restore -c "SELECT count(*) FROM tickets"'
```

### Аварийное восстановление рабочей базы
1. `docker compose stop app`
2. Пересоздать базу и восстановить копию:
   `docker compose exec db sh -c 'dropdb -U "$POSTGRES_USER" "$POSTGRES_DB" && createdb -U "$POSTGRES_USER" "$POSTGRES_DB"'`,
   затем `pg_restore` в рабочую базу (как в примере выше, с `-d "$POSTGRES_DB"`).
3. `docker compose start app` и проверить `GET /actuator/health`.

## 6. Диагностика сбоев

### 6.1. База данных недоступна
**Признаки:** `GET /actuator/health` отвечает `503` и `"status":"DOWN"`; в журнале приложения
`Connection to db:5432 refused`, `HikariPool-1 - Exception during pool initialization`; `docker compose ps` показывает
`app` в состоянии `unhealthy` или перезапускающимся.

**Порядок диагностики**
1. `docker compose ps` - в каком состоянии контейнер `db` (`healthy`, `unhealthy`, `exited`).
2. `docker compose logs db --tail 50` - причина остановки (нехватка места, повреждённый том, неверные параметры).
3. `docker compose exec db sh -c 'pg_isready -U "$POSTGRES_USER"'` - отвечает ли сервер.
4. Проверить параметры подключения приложения: `docker compose exec app env | grep DB_` - хост должен быть `db`,
   пользователь и пароль - из `.env`.
5. Проверить место: `df -h`, `docker system df`.

**Типичные причины и исправление**
* контейнер `db` остановлен - `docker compose up -d db`; приложение переподключится само (пул соединений), проверьте health;
* неверный пароль: PostgreSQL применяет `POSTGRES_PASSWORD` только при **первой** инициализации тома. Верните прежний
  пароль в `.env`; если он утерян и данные не нужны - `docker compose down -v` и новый запуск (данные будут потеряны!),
  иначе сменить пароль командой `ALTER USER` внутри контейнера `db`;
* нет места на диске - освободить место (`docker system prune` для неиспользуемых образов), перезапустить `db`.

### 6.2. Приложение не проходит health check
**Признаки:** `docker compose ps` показывает `starting` или `unhealthy` для `app`, `curl http://localhost:8080/actuator/health`
не отвечает или возвращает `503`; pipeline падает на шаге проверки работоспособности.

**Порядок диагностики**
1. `docker compose logs --tail 100 app` - искать `ERROR`, `APPLICATION FAILED TO START`, `Caused by`.
2. Проверить изнутри контейнера (отделяет сетевые проблемы от проблем приложения):
   `docker compose exec app wget -qO- http://localhost:8080/actuator/health`.
3. Проверить детали готовности: `curl -i http://localhost:8080/actuator/health/readiness`.
4. Проверить, не убит ли процесс из-за памяти: `docker inspect --format '{{.State.OOMKilled}}' $(docker compose ps -q app)`.
5. Проверить порт на хосте: занят ли `APP_PORT` (`ss -ltnp | grep 8080`).

**Типичные причины:** база недоступна (см. 6.1); ошибка миграции (см. 6.3); неверные переменные окружения
(`DB_PASSWORD` не задан - ошибка `Could not resolve placeholder 'DB_PASSWORD'`); порт занят; приложение стартует
дольше `start_period` на слабой машине (увеличьте `start_period` в `compose.yaml`); новая версия образа содержит дефект -
выполните возврат к предыдущему образу (раздел 7).

### 6.3. Миграция завершается ошибкой
**Признаки:** приложение завершается при старте, в журнале `FlywayException`, `Migration V3__... failed`,
`Validate failed: Migrations have failed validation` или `Detected failed migration`.

**Порядок диагностики**
1. Найти в журнале имя скрипта, строку и сообщение PostgreSQL: `docker compose logs app | grep -i -A5 flyway`.
2. Посмотреть состояние истории миграций:
   ```bash
   docker compose exec db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT installed_rank, version, description, success FROM flyway_schema_history ORDER BY installed_rank"'
   ```
3. Понять тип сбоя:
   * **ошибка в SQL** (синтаксис, нарушение ограничения на существующих данных): PostgreSQL выполняет миграцию в транзакции,
     поэтому неудачная миграция откатывается целиком и схема остаётся прежней. Исправьте SQL в **новом** релизе
     (миграция, которая ни разу не применилась успешно, может быть исправлена на месте), пересоберите и разверните;
   * **изменённая контрольная сумма** (`Migration checksum mismatch`): уже применённый файл миграции был отредактирован.
     Применённые миграции не редактируются: верните файл к исходному виду, а изменение оформите новой миграцией `V<N+1>__...`.
4. Пока исправление не готово, приложение можно вернуть к предыдущему образу (раздел 7): миграции обратно совместимы, прежняя
   версия работает на текущей схеме.
5. Если данные повреждены - восстановить из резервной копии (раздел 5).

## 7. Обновление и возврат к предыдущему образу
Развёртывание и откат выполняют скрипты (на стенде их запускает pipeline, вручную - тем же способом):
```bash
scripts/deploy.sh <тег-образа>     # pull, up, проверка работоспособности; при неудаче - автоматический откат
scripts/rollback.sh                # возврат к предыдущему успешно развёрнутому образу
scripts/rollback.sh <тег-образа>   # возврат к указанному тегу (идентификатор коммита)
```
Состояние хранится в `.deploy/current_tag` и `.deploy/previous_tag`; `APP_TAG` в `.env` определяет запущенную версию.
Эквивалент без скриптов: `APP_TAG=<старый-тег> docker compose up -d --no-build`.
Откат безопасен для данных: образ меняется, база и миграции остаются.

## 8. Переменные окружения
| Переменная | Где используется | Назначение | По умолчанию |
|---|---|---|---|
| `POSTGRES_DB`, `POSTGRES_USER` | compose | база и пользователь PostgreSQL | `helpdesk` |
| `POSTGRES_PASSWORD` | compose | пароль БД, **обязателен**, секрет | - |
| `APP_PORT` | compose | порт приложения на хосте | `8080` |
| `APP_IMAGE`, `APP_TAG` | compose | образ приложения (на стенде тег = коммит) | `helpdesk-service`, `local` |
| `SPRING_PROFILES_ACTIVE` | приложение | `demo` - загрузить демо-данные | пусто |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | приложение | подключение к БД (в compose задаются автоматически) | `jdbc:postgresql://localhost:5432/helpdesk`, `helpdesk`, - |
