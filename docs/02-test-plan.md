# Тест-план

## 1. Цели и подход
Проверить, что сервис выполняет требования и критерии приёмки из [спецификации](01-specification.md), а
риски (границы времени, периода и пагинации, транзакционность, запрещённые переходы) закрыты разными проверками.
Количество тестов само по себе не доказательство качества, поэтому каждое правило закрыто тестами на нескольких уровнях.

| Уровень | Минимум по заданию | В проекте | Инструменты | Что проверяют |
|---|---|---|---|---|
| Модульные | 10 | **55** (Java 44 + Kotlin 11) | JUnit 5, AssertJ, Mockito (Java), MockK (Kotlin) | переходы статусов, валидация, просрочка, расчёт статистики, логика сервиса, формат ошибок |
| Интеграционные | 6 | **36** | `@SpringBootTest`, MockMvc, Testcontainers (PostgreSQL 17), Flyway | REST API, БД, миграции, фильтрация, пагинация, история, отчёт |
| Сквозные | 2 | **2** | настоящий HTTP (`java.net.http`), PostgreSQL | полный жизненный цикл; запрещённая операция без изменения данных |

Всего 93 тестовых метода (параметризованные тесты дают больше проверок: например, матрица переходов - 16 случаев).

## 2. Управляемое время и независимость тестов
* Приложение получает время только через бин `java.time.Clock`. В модульных тестах используется `Clock.fixed(...)`,
  в интеграционных - `MutableClock` (`src/test/java/ru/helpdesk/support`), которым тест двигает время явно.
* Все тесты стартуют с момента `2026-03-10T10:00:00Z`, дата запуска на результат не влияет.
* Перед каждым интеграционным тестом таблицы `tickets` и `ticket_status_history` очищаются (`TRUNCATE ... RESTART IDENTITY`),
  справочник категорий остаётся; тесты не зависят от порядка выполнения. Контейнер PostgreSQL один на весь прогон.

## 3. Матрица трассировки: требование - код - тест
| Требование | Реализация | Тесты |
|---|---|---|
| BR-01, BR-02 заголовок и категория обязательны | `CreateTicketRequest`, `CreateTicketCommand`, `TicketService.create` | `CreateTicketRequestValidationTest` (заголовок, категория, границы длины 200/201), `TicketServiceTest.blankTitleIsRejectedByCommand`, `createWithUnknownCategoryFailsWithoutWriting`; `TicketApiIT.createTicketWithoutRequiredFieldsReturns400`, `createTicketWithUnknownCategoryReturns400` |
| BR-03 приоритет LOW/MEDIUM/HIGH, по умолчанию MEDIUM | `Priority`, `TicketService.create`, CHECK в БД | `TicketServiceTest.createStoresTicketWithDefaultsAndInitialHistory`; `TicketApiIT.createTicketAppliesDefaults`, `invalidJsonValuesReturn400`; `DatabaseMigrationIT.constraintsRejectInvalidData` |
| BR-04 начальный статус NEW; FR-01 | `JdbcTicketRepository.insert`, `TicketService.create` | `TicketApiIT.createTicketStoresNewTicketAndInitialHistory`; `TicketLifecycleE2ETest` |
| BR-05, BR-06 переходы и отмена | `TicketStatus.canTransitionTo` | `TicketStatusTest.transitionMatrix` (16 случаев), `cancellationIsAllowedFromNewAndInProgress`; `TicketServiceTest.successfulTransitionUpdatesStatusAndThenWritesHistory`, `cancellingFromNewSetsClosedAt`; `TicketStatusIT.lifecycleUpdatesStatusClosedAtAndHistory`, `cancellationFromNewAndInProgress` |
| BR-07 закрытые и отменённые не редактируются и не открываются повторно | `TicketStatus.isTerminal`, `TicketService.update/changeStatus` | `TicketStatusTest.terminalStatusesHaveNoOutgoingTransitions`; `TicketServiceTest.forbiddenTransitionChangesNothing`, `updatingClosedTicketIsForbidden`; `TicketApiIT.closedTicketCannotBeEdited`; `TicketStatusIT.forbiddenTransitionsReturn409AndKeepDataUntouched`; **`ForbiddenOperationE2ETest`** |
| BR-08 статус и история в одной транзакции | `@Transactional` в `TicketService.changeStatus`; `JdbcTicketRepository.updateStatus` (`WHERE status = ожидаемый`) | `TicketServiceTest.concurrentModificationDoesNotWriteHistory`; **`TicketStatusIT.statusChangeIsRolledBackWhenHistoryInsertFails`** (сбой имитируется триггером в PostgreSQL) |
| BR-09, FR-10 просрочка | `OverdueRule`, SQL-условие в `JdbcTicketRepository.search` | `OverdueRuleTest` (6 тестов, граница срока); `TicketSearchIT.overdueFollowsTheClock`; `ReportServiceTest.openOverdueCountRespectsBoundaryAndStatus` |
| BR-10 срок в будущем | `TicketService.requireDueInFuture` | `TicketServiceTest.createWithDueDateNotInFutureFails`, `updateWithPastDueDateFails`; `TicketApiIT.createTicketWithPastDueDateReturns400` |
| BR-11 `closedAt` | `TicketService.changeStatus`, CHECK в БД | `TicketServiceTest.resolvingSetsClosedAt`; `TicketStatusIT.lifecycleUpdatesStatusClosedAtAndHistory`; `DatabaseMigrationIT.constraintsRejectInvalidData` |
| BR-12 пагинация | `TicketSearchCriteria` | `TicketSearchCriteriaTest` (7 тестов); `TicketSearchIT.invalidSearchParametersReturn400`, `paginationAndSorting` |
| FR-02, FR-03 получение и редактирование | `TicketService.get/update` | `TicketApiIT.updateChangesOnlyProvidedFields`, `unknownTicketReturns404`; `TicketServiceTest.updateAppliesOnlyProvidedFields`, `updateWithoutFieldsFails` |
| FR-05 поиск и фильтрация | `JdbcTicketRepository.search` | `TicketSearchIT.filtersByStatusPriorityCategoryAndText`, `createdPeriodIsHalfOpen`, `paginationAndSorting` |
| FR-06 справочник категорий | `CategoryService`, `JdbcCategoryRepository` | `CategoryApiIT` (2), `DatabaseMigrationIT.categoriesAreSeededAndUnique` |
| FR-07 история статусов | `JdbcStatusHistoryRepository` | `TicketApiIT.createTicketStoresNewTicketAndInitialHistory`; `TicketStatusIT.lifecycleUpdatesStatusClosedAtAndHistory`; `TicketLifecycleE2ETest` |
| FR-08, NFR-03 ошибки и их формат | `GlobalExceptionHandler`, `ApiError` | `GlobalExceptionHandlerTest` (5); `TicketApiIT.unknownTicketReturns404`, `malformedIdAndUnknownPath`, `invalidJsonValuesReturn400` |
| FR-09 статистика (Kotlin) | `ReportService.kt`, `ReportController`, `JdbcTicketReportSource` | `ReportServiceTest` (7, Kotlin), `JavaInteropTest` (4, Kotlin), `ReportApiIT` (5); `TicketLifecycleE2ETest` (шаг 8) |
| NFR-05 health check | Actuator, `Dockerfile`/`compose.yaml` | `OperationsIT.healthCheckReportsUp`, `readinessProbeIsUp` |
| NFR-09 OpenAPI | springdoc | `OperationsIT.openApiDocumentDescribesTheApi`, `swaggerUiIsAvailable` |
| NFR-08 миграции | `db/migration`, `db/demo` | `DatabaseMigrationIT` (4), `DemoDataMigrationIT` (регрессия DEF-001) |
| NFR-01, NFR-02, NFR-06, AC-11.x эксплуатация | `Dockerfile`, `compose.yaml`, `scripts/*` | ручные и скриптовые проверки: [инструкция](03-operations.md), `scripts/smoke-test.sh`, pipeline |

## 4. Граничные случаи, требуемые заданием
| Случай | Проверки |
|---|---|
| Пустая выборка отчёта | `ReportServiceTest.emptySampleReturnsZerosAndNullAverage`, `ReportApiIT.emptySample` |
| Нет завершённых заявок (среднее = `null`) | `ReportServiceTest.averageIsNullWithoutResolvedTickets`, `ReportApiIT.noResolvedTicketsMeansNullAverage` |
| Момент наступления срока | `OverdueRuleTest.dueInstantIsTheBoundary`, `ReportServiceTest.openOverdueCountRespectsBoundaryAndStatus`, `TicketSearchIT.overdueFollowsTheClock` |
| Неверный период отчёта | `ReportServiceTest.invalidPeriodIsRejected`, `ReportApiIT.invalidPeriodReturns400` (`from = to`, `from > to`, нет параметра, не дата) |
| Неизвестный идентификатор | `TicketServiceTest.unknownTicketIsReportedAsNotFound`, `TicketApiIT.unknownTicketReturns404` (получение, статус, история, правка) |

Дополнительные границы: `[from, to)` отчёта и фильтра создания (`ReportApiIT.periodBoundaries`, `TicketSearchIT.createdPeriodIsHalfOpen`),
размер страницы 1/100 допустим, 0/101 нет, длина заголовка 200/201, описания 4000/4001, переход в тот же статус.

## 5. Запуск тестов
```bash
./gradlew test               # все тесты (интеграционные и сквозные требуют запущенный Docker)
./gradlew test -PunitOnly    # только модульные тесты (Docker не нужен)
./gradlew test --tests '*TicketStatusIT'   # один класс
./gradlew jacocoTestReport   # отчёт о покрытии (запускается автоматически после test)
```
Отчёты: `build/reports/tests/test/index.html` (результаты), `build/reports/jacoco/test/html/index.html` (покрытие),
XML для сводки: `build/test-results/test/*.xml`, `build/reports/jacoco/test/jacocoTestReport.xml`.
В CI те же отчёты публикуются как artifacts и выводятся сводкой в журнал запуска (`scripts/ci-summary.py`).

## 6. Покрытие бизнес-логики (Java и Kotlin)
JaCoCo собирает покрытие по Java- и Kotlin-классам одним отчётом; из отчёта исключены только `HelpdeskApplication`
и конфигурация. Ориентиры, измеренные JaCoCo 0.8.14 при запуске **только модульных тестов**
(интеграционные тесты дополнительно покрывают репозитории, контроллеры и `CategoryService`):

| Компонент | Строки |
|---|---|
| `ru.helpdesk.domain` (статусы, просрочка, критерии поиска) | 96.7% |
| `ru.helpdesk.report.ReportService` (Kotlin) | 100% |
| `ru.helpdesk.service.TicketService` | 90% |

Итоговые цифры по всем тестам - в отчёте CI (`reports` -> `jacoco`) и в сводке запуска; вставьте их в [отчёт](05-report.md).

## 7. Дефекты и регрессионные тесты
Найденные дефекты оформляются в [defects.md](defects.md) с шагами воспроизведения; для исправленного дефекта
добавляется регрессионный тест (тег `@Tag("regression")`). Пример: DEF-001 - `DemoDataMigrationIT`.
