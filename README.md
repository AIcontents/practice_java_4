# Helpdesk Service - сервис обработки заявок технической поддержки

REST API на **Java 21 + Spring Boot 3.5** с блоком статистики на **Kotlin 2.2**, PostgreSQL 17 (миграции Flyway),
сборкой Gradle, тестами (JUnit 5, Mockito, MockK, Testcontainers), Docker Compose и CI/CD в GitHub Actions.

Сервис позволяет регистрировать заявки, назначать категорию, приоритет и срок, менять статус по строгим правилам с
историей изменений, искать заявки с фильтрами и пагинацией и получать статистику работы службы поддержки.

## Быстрый старт (Docker)
Нужны Docker и Docker Compose v2. JDK для запуска не требуется.
```bash
cp .env.example .env              # откройте .env и задайте POSTGRES_PASSWORD
docker compose up -d --build
docker compose ps                 # db и app -> healthy
```
* Swagger UI: <http://localhost:8080/swagger-ui.html>
* OpenAPI: <http://localhost:8080/v3/api-docs>
* Health check: <http://localhost:8080/actuator/health>
* Готовые запросы: [`http/requests.http`](http/requests.http) (IntelliJ IDEA HTTP Client / VS Code REST Client)

С профилем `demo` (по умолчанию в `.env.example`) загружаются 10 демонстрационных заявок. Данные хранятся в томе
`pgdata` и сохраняются при перезапуске контейнеров. Остановка: `docker compose down` (данные остаются),
`docker compose down -v` (удаляет данные).

## Проверка работы
```bash
curl -s http://localhost:8080/api/categories
curl -s -X POST http://localhost:8080/api/tickets -H 'Content-Type: application/json' \
     -d '{"title":"Не работает VPN","categoryId":4,"priority":"HIGH"}'
curl -s -X PATCH http://localhost:8080/api/tickets/1/status -H 'Content-Type: application/json' \
     -d '{"status":"IN_PROGRESS"}'
curl -s 'http://localhost:8080/api/reports/summary?from=2020-01-01T00:00:00Z&to=2100-01-01T00:00:00Z'
```
(В Windows PowerShell удобнее Swagger UI или `http/requests.http`.) Автоматическая проверка развёрнутого приложения:
`scripts/smoke-test.sh`.

## API
| Метод | Путь | Назначение |
|---|---|---|
| POST | `/api/tickets` | создать заявку (статус `NEW`) |
| GET | `/api/tickets/{id}` | получить заявку |
| PATCH | `/api/tickets/{id}` | изменить описание, приоритет, срок |
| PATCH | `/api/tickets/{id}/status` | изменить статус (`NEW -> IN_PROGRESS -> RESOLVED`, отмена из `NEW`/`IN_PROGRESS`) |
| GET | `/api/tickets/{id}/history` | история статусов |
| GET | `/api/tickets` | список: `status`, `priority`, `categoryId`, `overdue`, `q`, `createdFrom`, `createdTo`, `page`, `size`, `sortBy`, `order` |
| GET, POST | `/api/categories` | справочник категорий |
| GET | `/api/reports/summary?from=&to=` | статистика за период `[from, to)` (Kotlin) |

Коды ошибок: **400** - валидация, **404** - заявка не найдена, **409** - запрещённый переход статуса или правка завершённой
заявки; формат ошибки единый (`timestamp`, `status`, `error`, `code`, `message`, `path`, `details`).
Подробности и примеры - в [спецификации](docs/01-specification.md).

## Разработка
Нужен только Docker (для интеграционных тестов); JDK 21 Gradle скачает сам (toolchains), либо установите его.
```bash
./gradlew build                 # компиляция, анализ, все тесты, отчёт о покрытии
./gradlew test                  # все тесты (интеграционные и сквозные запускают PostgreSQL в Testcontainers)
./gradlew test -PunitOnly       # только модульные тесты, Docker не нужен
./gradlew checkstyleMain checkstyleTest spotlessCheck   # статический анализ и форматирование
./gradlew spotlessApply         # автоформатирование Kotlin (ktlint)
./gradlew bootRun --args='--spring.profiles.active=demo'   # запуск приложения (нужна БД, см. ниже)
```
Для `bootRun` нужна PostgreSQL на `localhost:5432`:
```bash
docker run --name helpdesk-db -e POSTGRES_USER=helpdesk -e POSTGRES_DB=helpdesk -e POSTGRES_PASSWORD=dev \
           -p 5432:5432 -d postgres:17
export DB_PASSWORD=dev          # PowerShell: $env:DB_PASSWORD = "dev"
```
Отчёты после `./gradlew build`: `build/reports/tests/test/index.html` (тесты), `build/reports/jacoco/test/html/index.html`
(покрытие Java и Kotlin).

## Структура проекта
```
src/main/java/ru/helpdesk/
  domain/        доменная модель и правила: TicketStatus (переходы), OverdueRule, TicketSearchCriteria
  repository/    интерфейсы и реализации на Spring JDBC (явный SQL)
  service/       TicketService (транзакции), CategoryService
  web/           REST-контроллеры, DTO, единый обработчик ошибок
  report/        Java-интерфейс источника данных статистики и его JDBC-реализация
  error/         BusinessException, ErrorCode
src/main/kotlin/ru/helpdesk/report/   ReportService и data class модели отчёта (Kotlin)
src/main/resources/db/migration/      миграции Flyway (схема, справочник)
src/main/resources/db/demo/           демонстрационные данные (профиль demo)
src/test/                             модульные, интеграционные и сквозные тесты (Java и Kotlin)
docs/                                 спецификация, тест-план, эксплуатация, CI/CD, отчёт, защита
scripts/                              backup, restore, deploy, rollback, smoke-test, сводка CI
.github/workflows/                    ci.yml (pipeline), rollback.yml
Dockerfile, compose.yaml, .env.example
```

## Резервное копирование, восстановление и откат
```bash
scripts/backup.sh                                   # backups/helpdesk_<дата>.dump
scripts/restore.sh backups/helpdesk_<дата>.dump     # в отдельную базу helpdesk_restore + сравнение числа записей
scripts/deploy.sh <тег-образа>                      # развёртывание + проверка, при неудаче - автооткат
scripts/rollback.sh                                 # возврат к предыдущему образу
```
Подробности и диагностика сбоев (БД недоступна, не проходит health check, ошибка миграции) -
[docs/03-operations.md](docs/03-operations.md).

## CI/CD
GitHub Actions ([ci.yml](.github/workflows/ci.yml)): анализ -> сборка и тесты -> отчёты -> образ -> публикация в ghcr.io с
тегом-коммитом -> развёртывание на учебный стенд -> проверка работоспособности. Для pull request выполняются
проверки без публикации и развёртывания. Настройка стенда, секретов и демонстрация возврата к предыдущему образу -
[docs/04-ci-cd.md](docs/04-ci-cd.md).

## Документация
| Документ | Содержание |
|---|---|
| [docs/01-specification.md](docs/01-specification.md) | проблема, истории и критерии приёмки, требования, диаграммы, API, backlog |
| [docs/02-test-plan.md](docs/02-test-plan.md) | тест-план, матрица трассировки, граничные случаи, покрытие |
| [docs/03-operations.md](docs/03-operations.md) | запуск, сохранность данных, логи, backup/restore, диагностика, откат |
| [docs/04-ci-cd.md](docs/04-ci-cd.md) | pipeline, секреты, стенд, возврат к образу, политика миграций |
| [docs/05-report.md](docs/05-report.md) | краткий отчёт (задачи, время, дефекты, Kotlin, ограничения) |
| [docs/06-defense.md](docs/06-defense.md) | план защиты и ответы на вопросы |
| [docs/defects.md](docs/defects.md) | журнал дефектов |
| [docs/versions.md](docs/versions.md) | зафиксированные версии инструментов |
| [docs/07-checklist.md](docs/07-checklist.md) | чек-лист сдачи: что осталось выполнить на вашей стороне |

## Примечания
* Windows: скрипты `scripts/*.sh` запускаются из Git Bash или WSL; в pipeline им выставляется право на запуск, а переводы
  строк зафиксированы в `.gitattributes` (LF). Локально можно выполнить `git update-index --chmod=+x scripts/*.sh`.
* Секреты в репозиторий не коммитятся: пароль БД задаётся в `.env` (в `.gitignore`) и в секретах окружения `stand`.
