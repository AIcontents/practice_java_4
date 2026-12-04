package ru.helpdesk.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Интеграционные тесты смены статусов, истории и транзакционности (PostgreSQL). */
class TicketStatusIT extends AbstractTicketStatusSupport {

    @Test
    @DisplayName("NEW -> IN_PROGRESS -> RESOLVED: статусы, время закрытия и история с комментариями")
    void lifecycleUpdatesStatusClosedAtAndHistory() throws Exception {
        long id = createTicket("Жизненный цикл");

        clock.advance(Duration.ofHours(1));
        patchJson("/api/tickets/" + id + "/status", Map.of("status", "IN_PROGRESS", "comment", "Беру в работу"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.closedAt").isEmpty());

        clock.advance(Duration.ofHours(2));
        patchJson("/api/tickets/" + id + "/status", Map.of("status", "RESOLVED", "comment", "Проблема устранена"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.closedAt").value("2026-03-10T13:00:00Z"));

        getJson("/api/tickets/" + id + "/history")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].toStatus").value("NEW"))
                .andExpect(jsonPath("$[1].fromStatus").value("NEW"))
                .andExpect(jsonPath("$[1].toStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$[1].comment").value("Беру в работу"))
                .andExpect(jsonPath("$[1].changedAt").value("2026-03-10T11:00:00Z"))
                .andExpect(jsonPath("$[2].fromStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$[2].toStatus").value("RESOLVED"))
                .andExpect(jsonPath("$[2].changedAt").value("2026-03-10T13:00:00Z"));
    }

    @Test
    @DisplayName("Отмена разрешена из NEW и из IN_PROGRESS, время закрытия фиксируется")
    void cancellationFromNewAndInProgress() throws Exception {
        long fromNew = createTicket("Отмена из NEW");
        patchJson("/api/tickets/" + fromNew + "/status", Map.of("status", "CANCELLED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.closedAt").value("2026-03-10T10:00:00Z"));

        long fromInProgress = createTicket("Отмена из IN_PROGRESS");
        changeStatus(fromInProgress, "IN_PROGRESS");
        patchJson("/api/tickets/" + fromInProgress + "/status", Map.of("status", "CANCELLED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @DisplayName("Запрещённые переходы: 409, статус и история остаются неизменными")
    void forbiddenTransitionsReturn409AndKeepDataUntouched() throws Exception {
        long id = createTicket("Запрещённые переходы");

        // NEW -> RESOLVED пропускает этап IN_PROGRESS
        patchJson("/api/tickets/" + id + "/status", Map.of("status", "RESOLVED"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"))
                .andExpect(jsonPath("$.status").value(409));
        assertThat(statusInDb(id)).isEqualTo("NEW");
        assertThat(historyCountInDb(id)).isEqualTo(1);

        changeStatus(id, "IN_PROGRESS");
        changeStatus(id, "RESOLVED");

        // закрытую заявку нельзя ни вернуть в работу, ни отменить, ни перевести в тот же статус
        for (String target : new String[] {"IN_PROGRESS", "NEW", "CANCELLED", "RESOLVED"}) {
            patchJson("/api/tickets/" + id + "/status", Map.of("status", target))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
        }
        assertThat(statusInDb(id)).isEqualTo("RESOLVED");
        assertThat(historyCountInDb(id)).isEqualTo(3);
    }

    @Test
    @DisplayName("Статус вне перечня и отсутствие статуса: 400")
    void invalidStatusValueReturns400() throws Exception {
        long id = createTicket("Неверный статус");
        patchRaw("/api/tickets/" + id + "/status", "{\"status\":\"DONE\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        patchRaw("/api/tickets/" + id + "/status", "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].field").value("status"));
        assertThat(statusInDb(id)).isEqualTo("NEW");
    }

    @Test
    @DisplayName("Изменение статуса и запись истории атомарны: сбой записи истории откатывает смену статуса")
    void statusChangeIsRolledBackWhenHistoryInsertFails() throws Exception {
        long id = createTicket("Атомарность");
        jdbcTemplate.execute("""
                CREATE OR REPLACE FUNCTION fail_history_insert() RETURNS trigger AS $$
                BEGIN
                    RAISE EXCEPTION 'injected history failure';
                END;
                $$ LANGUAGE plpgsql""");
        jdbcTemplate.execute("""
                CREATE TRIGGER fail_history_insert_trg BEFORE INSERT ON ticket_status_history
                FOR EACH ROW WHEN (NEW.to_status = 'IN_PROGRESS')
                EXECUTE FUNCTION fail_history_insert()""");
        try {
            patchJson("/api/tickets/" + id + "/status", Map.of("status", "IN_PROGRESS"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        } finally {
            jdbcTemplate.execute("DROP TRIGGER IF EXISTS fail_history_insert_trg ON ticket_status_history");
            jdbcTemplate.execute("DROP FUNCTION IF EXISTS fail_history_insert()");
        }

        assertThat(statusInDb(id)).isEqualTo("NEW");
        assertThat(historyCountInDb(id)).isEqualTo(1);

        // после устранения сбоя та же операция выполняется полностью
        changeStatus(id, "IN_PROGRESS");
        assertThat(statusInDb(id)).isEqualTo("IN_PROGRESS");
        assertThat(historyCountInDb(id)).isEqualTo(2);
    }
}
