package ru.helpdesk.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import ru.helpdesk.support.AbstractIntegrationTest;

/**
 * Сквозной сценарий №2: запрещённая операция над закрытой заявкой отклоняется (409) и не меняет данные:
 * ни заявку, ни историю, ни записи в базе.
 */
@Tag("e2e")
class ForbiddenOperationE2ETest extends AbstractIntegrationTest {

    @Test
    @DisplayName("Повторное открытие, отмена и правка закрытой заявки: 409, данные не изменились")
    void forbiddenOperationsDoNotChangeData() throws Exception {
        String request = objectMapper.writeValueAsString(
                Map.of("title", "Сброс пароля", "categoryId", categoryId("Доступ и учётные записи")));
        long id = body(http("POST", "/api/tickets", request)).get("id").asLong();
        clock.advance(Duration.ofMinutes(10));
        assertThat(http("PATCH", "/api/tickets/" + id + "/status", "{\"status\":\"IN_PROGRESS\"}").statusCode())
                .isEqualTo(200);
        clock.advance(Duration.ofMinutes(20));
        assertThat(http("PATCH", "/api/tickets/" + id + "/status", "{\"status\":\"RESOLVED\"}").statusCode())
                .isEqualTo(200);

        String ticketBefore = http("GET", "/api/tickets/" + id, null).body();
        String historyBefore = http("GET", "/api/tickets/" + id + "/history", null).body();

        // повторное открытие
        HttpResponse<String> reopen = http("PATCH", "/api/tickets/" + id + "/status", "{\"status\":\"IN_PROGRESS\"}");
        assertThat(reopen.statusCode()).isEqualTo(409);
        assertThat(body(reopen).get("code").asText()).isEqualTo("INVALID_STATUS_TRANSITION");
        // отмена закрытой заявки
        assertThat(http("PATCH", "/api/tickets/" + id + "/status", "{\"status\":\"CANCELLED\"}").statusCode())
                .isEqualTo(409);
        // правка закрытой заявки
        HttpResponse<String> edit = http("PATCH", "/api/tickets/" + id, "{\"description\":\"поздняя правка\"}");
        assertThat(edit.statusCode()).isEqualTo(409);
        assertThat(body(edit).get("code").asText()).isEqualTo("TICKET_CLOSED");

        // заявка и история - байт в байт как до попыток
        assertThat(http("GET", "/api/tickets/" + id, null).body()).isEqualTo(ticketBefore);
        assertThat(http("GET", "/api/tickets/" + id + "/history", null).body()).isEqualTo(historyBefore);
        // и в самой базе данных
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM tickets WHERE id = ?", String.class, id))
                .isEqualTo("RESOLVED");
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM ticket_status_history WHERE ticket_id = ?", Integer.class, id))
                .isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT description IS NULL FROM tickets WHERE id = ?", Boolean.class, id))
                .isTrue();
    }
}
