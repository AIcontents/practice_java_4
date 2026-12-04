# План защиты (10-15 минут)

Подготовьте заранее: запущенный стенд, открытый Swagger UI, вкладку Actions с успешным запуском pipeline, терминал
в каталоге проекта. Время: 1-2 минуты на каждый пункт.

## 1. Связь одного требования с кодом и тестом (BR-07)
**Требование:** закрытые и отменённые заявки нельзя редактировать или повторно открывать.

| Что | Где |
|---|---|
| Правило | `TicketStatus.allowedTargets()` - у `RESOLVED` и `CANCELLED` пустой список переходов; `isTerminal()` |
| Применение | `TicketService.changeStatus` (проверка `canTransitionTo`, иначе 409) и `TicketService.update` (для терминальных статусов - 409 `TICKET_CLOSED`) |
| Защита в БД | условный `UPDATE ... WHERE status = :ожидаемый` в `JdbcTicketRepository.updateStatus` и `... AND status IN ('NEW','IN_PROGRESS')` в `updateDetails` |
| Тест модульный | `TicketStatusTest.transitionMatrix`, `terminalStatusesHaveNoOutgoingTransitions` |
| Тест с моками | `TicketServiceTest.forbiddenTransitionChangesNothing` (проверяет, что обращений к записи нет) |
| Интеграционный | `TicketStatusIT.forbiddenTransitionsReturn409AndKeepDataUntouched` |
| Сквозной | `ForbiddenOperationE2ETest` |

Что сказать: правило определено в одном месте (enum), применяется в сервисе и дополнительно защищено условием в SQL,
поэтому даже при гонке запросов недопустимое изменение не пройдёт.

## 2. Создание заявки, смена статуса, отчёт (Swagger UI или `http/requests.http`)
1. `POST /api/tickets` (заголовок, `categoryId: 4`, приоритет `HIGH`) - показать 201, статус `NEW`, `Location`.
2. `PATCH /api/tickets/{id}/status` `IN_PROGRESS`, затем `RESOLVED` - показать `closedAt`.
3. `GET /api/tickets/{id}/history` - три записи: создание, в работу, решение.
4. `GET /api/reports/summary?from=2020-01-01T00:00:00Z&to=2100-01-01T00:00:00Z` - показать распределения,
   `openOverdueCount`, `averageResolutionSeconds`.

## 3. Взаимодействие Java и Kotlin
Показать цепочку на файлах:
`ReportController.java` (Java) -> `ReportService.kt` (Kotlin) -> `TicketReportSource.java` (Java-интерфейс) ->
`JdbcTicketReportSource.java` (Java, один SQL-запрос) и обратно: Kotlin использует Java-класс `OverdueRule` (правило
просрочки одно на всё приложение) и Java-record `TicketSnapshot`.

Что сказать про Kotlin (см. [отчёт](05-report.md), раздел 5): `data class`, `Long?` для среднего времени, `?.let`/`mapNotNull`
для `closedAt`, `groupingBy().eachCount()`, `-Xjsr305=strict`. Kotlin-тесты: `ReportServiceTest` (MockK, лямбда вместо
Java-интерфейса) и `JavaInteropTest` (проверяют Java-компоненты `TicketStatus`, `OverdueRule`, `TicketSearchCriteria`).

## 4. Отклонение запрещённой операции
В Swagger UI для решённой заявки выполнить `PATCH .../status` с `IN_PROGRESS`: **409** `INVALID_STATUS_TRANSITION`, затем
`GET` заявки и истории - без изменений. Показать правку закрытой заявки (409 `TICKET_CLOSED`). Для доказательства
атомарности открыть `TicketStatusIT.statusChangeIsRolledBackWhenHistoryInsertFails`: триггер PostgreSQL ломает запись
истории, и статус откатывается.

## 5. Pipeline и работающее приложение на стенде
Actions -> успешный запуск: показать этапы `verify` (анализ, тесты, artifact `reports`, сводка покрытия), `image`
(тег = коммит), `deploy` (развёртывание и проверка) и сводку «Развёрнуто на учебном стенде». На стенде открыть Swagger UI
и `GET /actuator/health`. Показать, что pull request запускает только проверки без развёртывания.

## 6. Диагностика сбоя и возврат к предыдущей версии
* Диагностика: порядок из [инструкции](03-operations.md), раздел 6 (БД недоступна; health check не проходит; ошибка миграции) -
  `docker compose ps`, `docker compose logs app`, запрос к `/actuator/health`, таблица `flyway_schema_history`.
* Возврат: сценарии из [04-ci-cd.md](04-ci-cd.md), раздел 5 - ручной (`Rollback` workflow или `scripts/rollback.sh`) и
  автоматический (неудачная проверка -> `deploy.sh` возвращает предыдущий образ). Объяснить, почему откат безопасен:
  образ меняется, а миграции обратно совместимы и БД не откатывается.

## Вероятные вопросы
| Вопрос | Короткий ответ |
|---|---|
| Почему Spring JDBC, а не JPA? | Явный SQL, прозрачные запросы и транзакции; условный `UPDATE` решает гонки без версионирования сущностей; SQL проверяется напрямую в PostgreSQL. |
| Как обеспечена атомарность статуса и истории? | `@Transactional` на `TicketService.changeStatus`: `UPDATE` и `INSERT` в одной транзакции; тест с триггером показывает откат. |
| Что при двух одновременных сменах статуса? | `UPDATE ... WHERE status = :ожидаемый` обновит строку только одному запросу, второй получит 409 `CONCURRENT_MODIFICATION`. |
| Зачем `Clock`? | Время - внешняя зависимость; через `Clock` тесты задают момент явно, результаты не зависят от даты запуска. |
| Почему граница просрочки «строго после срока»? | Единое правило `OverdueRule`: в момент срока заявка ещё в срок; фильтр, отчёт и признак используют одно определение. |
| Почему `[from, to)`? | Полуоткрытые интервалы не дублируют заявки на границе соседних периодов. |
| Как Testcontainers связан с миграциями? | Контейнер PostgreSQL поднимается на время тестов, Flyway применяет миграции при старте контекста, как в продакшене. |
| Что если миграция несовместима с прошлой версией? | Откат образа сломается; поэтому правило «только расширение схемы» (см. [04-ci-cd.md](04-ci-cd.md), раздел 6). |
| Где хранятся секреты? | Локально - `.env` (в `.gitignore`), в CI - секреты окружения `stand`; в репозитории только `.env.example`. |
