# syntax=docker/dockerfile:1

# ---------- Этап 1: сборка приложения (JDK + Gradle Wrapper) ----------
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

# Файлы сборки копируются отдельно от исходников: слой с зависимостями переиспользуется,
# пока build.gradle.kts не менялся
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle ./gradle
RUN chmod +x gradlew

COPY src ./src
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon bootJar

# ---------- Этап 2: образ для запуска (только JRE и jar-файл) ----------
FROM eclipse-temurin:21-jre-alpine AS runtime

LABEL org.opencontainers.image.title="helpdesk-service" \
      org.opencontainers.image.description="Сервис обработки заявок технической поддержки (Java + Kotlin)"

# приложение работает не от root
RUN addgroup -S app && adduser -S -G app app
WORKDIR /app
COPY --from=build /workspace/build/libs/helpdesk-service.jar app.jar
USER app

EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0 -Dfile.encoding=UTF-8"

# Проверка готовности: приложение и база данных доступны
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=5 \
    CMD wget -qO /dev/null http://localhost:8080/actuator/health || exit 1

# Логи пишутся в stdout/stderr контейнера (docker compose logs app)
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
