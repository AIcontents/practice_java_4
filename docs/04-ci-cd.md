# CI/CD

Pipeline реализован в GitHub Actions: [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) (проверки, образ,
развёртывание) и [`.github/workflows/rollback.yml`](../.github/workflows/rollback.yml) (ручной возврат к образу).

## 1. Схема
```mermaid
flowchart LR
    subgraph PR["Pull request в main"]
        A1["1-4. verify<br/>анализ, сборка, тесты, отчёты"] --> A2["5. image<br/>сборка образа, без публикации"]
    end
    subgraph MAIN["Слияние в main"]
        B1["1-4. verify"] --> B2["5. сборка образа"] --> B3["6. публикация<br/>ghcr.io/..:коммит"] --> B4["7. развёртывание<br/>на стенд"] --> B5["8. проверка<br/>работоспособности"]
        B5 -- неудача --> B6["автоматический возврат<br/>к предыдущему образу"]
    end
```

## 2. Этапы задания и их реализация
| № | Этап | Где в pipeline |
|---|---|---|
| 1 | Получение исходного кода и подготовка среды | job `verify`: `actions/checkout`, `actions/setup-java` (JDK 21, кэш Gradle) |
| 2 | Статический анализ Java и Kotlin | `./gradlew checkstyleMain checkstyleTest spotlessCheck` (Checkstyle для Java, ktlint для Kotlin) |
| 3 | Сборка и автотесты | `./gradlew build`: компиляция, модульные, интеграционные (Testcontainers) и сквозные тесты |
| 4 | Публикация отчётов о тестах и покрытии | artifact `reports` (HTML-отчёты тестов, JaCoCo, Checkstyle, XML) и сводка в журнале запуска (`scripts/ci-summary.py`) |
| 5 | Сборка контейнерного образа | job `image`, шаг `docker/build-push-action` (многоэтапный `Dockerfile`) |
| 6 | Публикация в registry с тегом по коммиту | шаг `docker push ghcr.io/<owner>/<repo>:<sha коммита>` (только `push` в `main`) |
| 7 | Развёртывание на учебном стенде | job `deploy` на runner стенда: `scripts/deploy.sh <sha>` (`docker compose pull/up --wait`) |
| 8 | Проверка работоспособности | `scripts/smoke-test.sh`: health, чтение БД, список заявок, Kotlin-отчёт, OpenAPI |

**Блокировки.** Job `image` выполняется только после успешного `verify` (`needs`), `deploy` - только после `image`.
Если тест упал, образ не публикуется и не разворачивается. Для pull request шаги публикации и развёртывания
пропускаются (`if: github.event_name == 'push'`, job `deploy` запускается только для `main`).
Рекомендуется включить защиту ветки `main` (Settings -> Branches -> Branch protection rule): обязательные проверки
`verify` и `image`, слияние только через pull request.

**Идентификатор развёрнутого образа** выводится в сводке запуска («Развёрнуто на учебном стенде»): образ, ID, digest и
коммит. Ссылку на успешный запуск (Actions -> запуск -> адрес страницы) и этот идентификатор укажите в отчёте.

## 3. Секреты и переменные
Пароли и токены в репозиторий не коммитятся и передаются только через секреты платформы.

| Тип | Имя | Где задать | Назначение |
|---|---|---|---|
| Secret | `POSTGRES_PASSWORD` | Settings -> Environments -> `stand` -> Environment secrets | пароль БД на стенде (обязателен) |
| Secret | `GITHUB_TOKEN` | выдаётся GitHub автоматически | публикация образа (`packages: write`) и скачивание на стенде (`packages: read`) |
| Variable | `DEPLOY_DIR` | Settings -> Environments -> `stand` -> Variables | каталог проекта на стенде (по умолчанию `~/helpdesk-stand`) |
| Variable | `POSTGRES_DB`, `POSTGRES_USER`, `APP_PORT` | там же | имя БД, пользователь, порт (по умолчанию `helpdesk`, `helpdesk`, `8080`) |
| Variable | `SPRING_PROFILES_ACTIVE` | там же | `demo` (по умолчанию) загружает демо-данные; любое другое значение (например `prod`) - не загружает |

Файл `.env` на стенде формируется pipeline из секретов при каждом развёртывании (права `600`). Пароль БД меняйте
только вместе с пересозданием тома: PostgreSQL применяет его при первой инициализации.

## 4. Подготовка учебного стенда (runner на виртуальной машине)
Учебный стенд предоставляет преподаватель; допустима локальная виртуальная машина с runner.
1. ВМ с Linux (например Ubuntu 24.04): установить Docker Engine и плагин Compose v2, проверить `docker compose version`.
2. Разрешить пользователю runner работать с Docker: `sudo usermod -aG docker <пользователь>` (перелогиниться).
3. В репозитории: Settings -> Actions -> Runners -> New self-hosted runner -> выполнить показанные команды
   на ВМ; при настройке добавить метку **`stand`** (метки `self-hosted` и `stand` указаны в `runs-on` job `deploy`);
   установить как службу: `sudo ./svc.sh install && sudo ./svc.sh start`.
4. Создать окружение: Settings -> Environments -> New environment -> **`stand`**; добавить секрет
   `POSTGRES_PASSWORD` и при необходимости переменные из раздела 3.
5. Открыть порт приложения (`APP_PORT`) в межсетевом экране ВМ.
6. Первый пакет в ghcr.io создаётся при первой публикации; он связывается с репозиторием меткой
   `org.opencontainers.image.source` (добавляется pipeline). Если стенд не может скачать образ, проверьте
   Packages -> `helpdesk-service` -> Package settings -> «Manage Actions access» (репозиторий должен иметь доступ)
   либо сделайте пакет публичным.

Первый запуск: слияние pull request в `main` запускает pipeline целиком; после успеха откройте
`http://<адрес-стенда>:8080/swagger-ui.html`.

## 5. Демонстрация возврата к предыдущему образу

### Сценарий А. Автоматический возврат при неудачной проверке
1. Убедитесь, что на стенде работает версия 1 (`cat <DEPLOY_DIR>/.deploy/current_tag` - тег-коммит).
2. В новой ветке сломайте приложение, например добавьте миграцию `V3__broken.sql` с неверным SQL
   (`SELEC 1;`), создайте pull request и слейте его (на демонстрации).
3. Pipeline дойдёт до `deploy`: приложение версии 2 не запустится (ошибка Flyway), проверка работоспособности не пройдёт,
   `scripts/deploy.sh` вернёт предыдущий образ; job завершится ошибкой.
4. На стенде проверьте: `cat .deploy/current_tag` по-прежнему тег версии 1, `docker compose ps` - `healthy`,
   `curl http://localhost:8080/actuator/health` - `UP`. Миграция откатилась транзакцией (PostgreSQL выполняет
   DDL в транзакции), схема не пострадала.

### Сценарий Б. Ручной возврат
* через pipeline: Actions -> **Rollback** -> Run workflow; поле `image_tag` пустое (предыдущий успешный образ) или тег коммита;
* на стенде: `cd <DEPLOY_DIR> && scripts/rollback.sh` (или `scripts/rollback.sh <тег>`).

Результат: запущен образ предыдущей версии, проверка работоспособности пройдена; данные в БД сохранены.

## 6. Политика миграций: обратная совместимость
Требование: миграции сохраняют совместимость с предыдущей версией приложения, чтобы возврат к предыдущему образу
не требовал отката БД (подход «расширение - переключение - сжатие»).

| Допустимо в релизе N | Откладывается на релиз N+1 |
|---|---|
| создать таблицу, индекс | удалить таблицу или колонку |
| добавить колонку `NULL` или с `DEFAULT` | переименовать таблицу или колонку |
| добавить значение в справочник | сделать существующую колонку `NOT NULL` без значения по умолчанию |
| расширить `CHECK` (новое допустимое значение) | сузить `CHECK`, изменить тип колонки |

Применённые миграции никогда не редактируются - изменения оформляются новыми файлами `V<N>__описание.sql`.
Демо-данные хранятся в отдельном каталоге `db/demo` и подключаются только профилем `demo`.

## 7. Работа с ветками и pull request
Работа ведётся по схеме GitHub Flow: короткоживущие ветки от `main` (`feature/<тема>`, `fix/<тема>`), один pull request на
логическое изменение, слияние после успешных проверок. Рекомендуемая последовательность для истории разработки:
`docs/analysis` -> `feature/db-and-domain` -> `feature/api` -> `feature/kotlin-report` -> `feature/tests` ->
`feature/docker` -> `feature/ci-cd`. В pull request автоматически выполняются проверки без развёртывания.

## 8. Вариант: удалённый стенд по SSH (если нельзя установить runner)
Если преподаватель предоставил сервер с доступом по SSH, замените job `deploy` на вариант ниже (секреты `STAND_HOST`,
`STAND_USER`, `STAND_SSH_KEY`, `STAND_KNOWN_HOSTS`, `POSTGRES_PASSWORD` задаются в окружении `stand`; на сервере должен быть
Docker Compose, а пользователь - иметь доступ к Docker). Остальные скрипты не меняются.

```yaml
  deploy:
    needs: image
    if: github.event_name == 'push' && github.ref == 'refs/heads/main'
    runs-on: ubuntu-latest
    environment: stand
    permissions: { contents: read }
    env:
      IMAGE: ${{ needs.image.outputs.image }}
      TAG: ${{ github.sha }}
    steps:
      - uses: actions/checkout@v5
      - name: SSH-доступ
        env:
          SSH_KEY: ${{ secrets.STAND_SSH_KEY }}
          KNOWN_HOSTS: ${{ secrets.STAND_KNOWN_HOSTS }}
        run: |
          install -m 700 -d ~/.ssh
          printf '%s\n' "$SSH_KEY" > ~/.ssh/id_ed25519 && chmod 600 ~/.ssh/id_ed25519
          printf '%s\n' "$KNOWN_HOSTS" > ~/.ssh/known_hosts
      - name: Копирование файлов и развёртывание
        env:
          HOST: ${{ secrets.STAND_HOST }}
          USER_NAME: ${{ secrets.STAND_USER }}
          POSTGRES_PASSWORD: ${{ secrets.POSTGRES_PASSWORD }}
          REGISTRY_TOKEN: ${{ secrets.GITHUB_TOKEN }}
          REGISTRY_USER: ${{ github.actor }}
        run: |
          ssh "$USER_NAME@$HOST" 'mkdir -p helpdesk-stand'
          scp -r compose.yaml scripts "$USER_NAME@$HOST:helpdesk-stand/"
          ssh "$USER_NAME@$HOST" "cd helpdesk-stand && chmod +x scripts/*.sh \
            && printf 'POSTGRES_PASSWORD=%s\nAPP_IMAGE=%s\nSPRING_PROFILES_ACTIVE=demo\n' '$POSTGRES_PASSWORD' '$IMAGE' > .env \
            && chmod 600 .env \
            && echo '$REGISTRY_TOKEN' | docker login ghcr.io -u '$REGISTRY_USER' --password-stdin \
            && scripts/deploy.sh '$TAG'"
```
