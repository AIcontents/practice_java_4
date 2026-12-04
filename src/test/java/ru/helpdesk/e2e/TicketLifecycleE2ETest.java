package ru.helpdesk.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import ru.helpdesk.support.AbstractIntegrationTest;
import ru.helpdesk.support.TestClockConfig;

/**
 * Сквозной сценарий №1 (по настоящему HTTP, PostgreSQL, Kotlin-отчёт): полный жизненный цикл заявки
 * от создания до решения и появления в статистике.
 */
@Tag("e2e")
class TicketLifecycleE2ETest extends AbstractIntegrationTest {

    @Test
    @DisplayName("Создание -> просмотр -> редактирование -> в работу -> решение -> история -> поиск -> отчёт")
    void fullTicketLifecycle() throws Exception {
        Instant due = TestClockConfig.START.plus(Duration.ofHours(8));

        // 1. создание
        String request = objectMapper.writeValueAsString(Map.of(
                "title", "Не работает принтер на 3 этаже",
                "description", "Очередь печати зависает",
                "categoryId", categoryId("Оборудование"),
                "priority", "MEDIUM",
                "dueAt", due.toString()));
        HttpResponse<String> created = http("POST", "/api/tickets", request);
        assertThat(created.statusCode()).isEqualTo(201);
        long id = body(created).get("id").asLong();
        assertThat(body(created).get("status").asText()).isEqualTo("NEW");

        // 2. просмотр
        HttpResponse<String> fetched = http("GET", "/api/tickets/" + id, null);
        assertThat(fetched.statusCode()).isEqualTo(200);
        assertThat(body(fetched).get("title").asText()).isEqualTo("Не работает принтер на 3 этаже");
        assertThat(body(fetched).get("overdue").asBoolean()).isFalse();

        // 3. редактирование приоритета
        HttpResponse<String> edited = http("PATCH", "/api/tickets/" + id, "{\"priority\":\"HIGH\"}");
        assertThat(edited.statusCode()).isEqualTo(200);
        assertThat(body(edited).get("priority").asText()).isEqualTo("HIGH");

        // 4. в работу (через час)
        clock.advance(Duration.ofHours(1));
        HttpResponse<String> started = http("PATCH", "/api/tickets/" + id + "/status",
                "{\"status\":\"IN_PROGRESS\",\"comment\":\"Диагностика\"}");
        assertThat(started.statusCode()).isEqualTo(200);
        assertThat(body(started).get("status").asText()).isEqualTo("IN_PROGRESS");

        // 5. решение (ещё через два часа)
        clock.advance(Duration.ofHours(2));
        HttpResponse<String> resolved = http("PATCH", "/api/tickets/" + id + "/status", "{\"status\":\"RESOLVED\"}");
        assertThat(resolved.statusCode()).isEqualTo(200);
        assertThat(body(resolved).get("status").asText()).isEqualTo("RESOLVED");
        assertThat(body(resolved).get("closedAt").asText()).isEqualTo("2026-03-10T13:00:00Z");

        // 6. история: три записи в хронологическом порядке
        JsonNode history = body(http("GET", "/api/tickets/" + id + "/history", null));
        assertThat(history).hasSize(3);
        assertThat(history.get(0).get("toStatus").asText()).isEqualTo("NEW");
        assertThat(history.get(1).get("toStatus").asText()).isEqualTo("IN_PROGRESS");
        assertThat(history.get(1).get("comment").asText()).isEqualTo("Диагностика");
        assertThat(history.get(2).get("toStatus").asText()).isEqualTo("RESOLVED");

        // 7. поиск находит решённую заявку
        JsonNode found = body(http("GET", "/api/tickets?status=RESOLVED&priority=HIGH", null));
        assertThat(found.get("totalElements").asLong()).isEqualTo(1);
        assertThat(found.get("content").get(0).get("id").asLong()).isEqualTo(id);

        // 8. статистика: заявка учтена, среднее время решения = 3 часа
        String period = "from=2026-03-10T00:00:00Z&to=2026-03-11T00:00:00Z";
        JsonNode report = body(http("GET", "/api/reports/summary?" + period, null));
        assertThat(report.get("createdCount").asInt()).isEqualTo(1);
        assertThat(report.get("byStatus").get("RESOLVED").asInt()).isEqualTo(1);
        assertThat(report.get("byPriority").get("HIGH").asInt()).isEqualTo(1);
        assertThat(report.get("openOverdueCount").asInt()).isZero();
        assertThat(report.get("averageResolutionSeconds").asLong()).isEqualTo(10_800L);
    }
}
