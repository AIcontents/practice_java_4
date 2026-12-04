# Зафиксированные версии инструментов

По заданию совместимые версии фиксируются до начала разработки. Все версии прописаны в `build.gradle.kts`,
`settings.gradle.kts`, `gradle/wrapper/gradle-wrapper.properties`, `compose.yaml` и `.github/workflows/ci.yml`.

| Компонент | Версия | Где зафиксировано / примечание |
|---|---|---|
| JDK | 21 (LTS, Temurin) | `kotlin { jvmToolchain(21) }`; Gradle сам скачает JDK 21 (плагин foojay), если его нет |
| Gradle (Wrapper) | 8.14.8 | `gradle/wrapper/gradle-wrapper.properties`; плагин Spring Boot 3.5 работает с Gradle 7.6.4+ и 8.4+ |
| Spring Boot | 3.5.16 | Spring Framework 6.2, Jackson 2.21, Hibernate Validator 8.0, Tomcat 10.1 |
| Kotlin | 2.2.21 | `kotlin("jvm")`, `kotlin("plugin.spring")`; версия `kotlin.version` в BOM Boot выравнивается плагином |
| PostgreSQL | 17 (образ `postgres:17`) | `compose.yaml`, тесты; драйвер 42.7.x из BOM Boot |
| Flyway | 11.7.2 (из BOM Boot) | + модуль `flyway-database-postgresql` |
| springdoc-openapi | 2.10.1 | собран на Spring Boot 3.5.16 (OpenAPI, Swagger UI) |
| JUnit Jupiter | 5.12.x (из BOM Boot) | + `junit-platform-launcher` |
| Mockito | 5.17 (из BOM Boot) | Java-тесты |
| MockK | 1.14.12 | Kotlin-тесты |
| Testcontainers | 1.21.4 (из BOM Boot) | версия с поддержкой Docker Engine 29+ |
| JaCoCo | 0.8.14 | покрытие Java и Kotlin |
| Checkstyle | 10.26.1 | статический анализ Java (`config/checkstyle/checkstyle.xml`) |
| Spotless + ktlint | 7.2.1 + 1.7.1 | проверка форматирования Kotlin |
| Docker Compose | v2 (рекомендуется 2.24+) | команды `docker compose ...`, флаг `--wait` |
| GitHub Actions | checkout v5, setup-java v5, upload-artifact v5, buildx v3, login v3, build-push v6 | `.github/workflows/ci.yml` |

## Почему Spring Boot 3.5, а не 4.x

Версия 3.5 - последняя из линии 3.x: стабильная, с полной документацией и поддержкой всех выбранных библиотек.
Переход на Spring Boot 4.x (Jackson 3, модульные стартеры, изменения в тестовых аннотациях) - отдельная задача
миграции, в объём практики она не входит.

## Как проверялась совместимость

* версии библиотек (Flyway, PostgreSQL JDBC, Testcontainers, Jackson, Mockito, JUnit) берутся из BOM Spring Boot
  3.5.16 и не переопределяются - набор протестирован разработчиками Boot;
* springdoc-openapi 2.10.1 собран именно на Spring Boot 3.5.16;
* Kotlin и все его библиотеки приведены к одной версии (`kotlin.version`), чтобы `kotlin-reflect` читал
  метаданные классов, скомпилированных тем же компилятором;
* Gradle 8.14.8 - последняя версия линии 8.x, которую поддерживает плагин Spring Boot Gradle 3.5.
