package ru.helpdesk.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import ru.helpdesk.support.AbstractIntegrationTest;
import ru.helpdesk.support.TestClockConfig;

/** Интеграционные тесты REST API заявок: создание, получение, редактирование, ошибки (PostgreSQL + Flyway). */
class TicketApiIT extends AbstractIntegrationTest {

    @Test
    @DisplayName("POST /api/tickets: 201, статус NEW, Location, первая запись истории")
    void createTicketStoresNewTicketAndInitialHistory() throws Exception {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("title", "Не работает VPN");
        request.put("description", "После обновления клиента нет соединения");
        request.put("categoryId", categoryId("Сеть и интернет"));
        request.put("priority", "HIGH");
        request.put("dueAt", TestClockConfig.START.plus(Duration.ofHours(4)).toString());

        MvcResult result = postJson("/api/tickets", request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.category.name").value("Сеть и интернет"))
                .andExpect(jsonPath("$.createdAt").value("2026-03-10T10:00:00Z"))
                .andExpect(jsonPath("$.dueAt").value("2026-03-10T14:00:00Z"))
                .andExpect(jsonPath("$.closedAt").isEmpty())
                .andExpect(jsonPath("$.overdue").value(false))
                .andReturn();
        long id = json(result).get("id").asLong();
        assertThat(result.getResponse().getHeader("Location"))
                .isEqualTo("/api/tickets/" + id);

        getJson("/api/tickets/" + id + "/history")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].fromStatus").isEmpty())
                .andExpect(jsonPath("$[0].toStatus").value("NEW"))
                .andExpect(jsonPath("$[0].changedAt").value("2026-03-10T10:00:00Z"));
    }

    @Test
    @DisplayName("Приоритет по умолчанию MEDIUM, срок необязателен")
    void createTicketAppliesDefaults() throws Exception {
        postJson("/api/tickets", Map.of("title", "Минимальная заявка", "categoryId", defaultCategoryId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.priority").value("MEDIUM"))
                .andExpect(jsonPath("$.dueAt").isEmpty());
    }

    @Test
    @DisplayName("Без заголовка и категории: 400, единый формат ошибки со списком полей")
    void createTicketWithoutRequiredFieldsReturns400() throws Exception {
        postJson("/api/tickets", Map.of("description", "без заголовка"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.path").value("/api/tickets"))
                .andExpect(jsonPath("$.timestamp").value("2026-03-10T10:00:00Z"))
                .andExpect(jsonPath("$.details[*].field", containsInAnyOrder("title", "categoryId")));
    }

    @Test
    @DisplayName("Неизвестная категория: 400 UNKNOWN_CATEGORY")
    void createTicketWithUnknownCategoryReturns400() throws Exception {
        postJson("/api/tickets", Map.of("title", "x", "categoryId", 999_999))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNKNOWN_CATEGORY"));
    }

    @Test
    @DisplayName("Недопустимый приоритет и неизвестное поле в JSON: 400 с понятным сообщением")
    void invalidJsonValuesReturn400() throws Exception {
        long category = defaultCategoryId();
        postRaw("/api/tickets", "{\"title\":\"x\",\"categoryId\":" + category + ",\"priority\":\"URGENT\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message", containsString("LOW, MEDIUM, HIGH")));
        postRaw("/api/tickets", "{\"title\":\"x\",\"categoryId\":" + category + ",\"color\":\"red\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("color")));
        postRaw("/api/tickets", "{ это не JSON")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("Срок выполнения в прошлом: 400 INVALID_DUE_DATE")
    void createTicketWithPastDueDateReturns400() throws Exception {
        postJson("/api/tickets", Map.of(
                        "title", "x",
                        "categoryId", defaultCategoryId(),
                        "dueAt", TestClockConfig.START.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DUE_DATE"));
    }

    @Test
    @DisplayName("Неизвестный идентификатор: 404 в едином формате (получение, статус, история, редактирование)")
    void unknownTicketReturns404() throws Exception {
        getJson("/api/tickets/999999")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("TICKET_NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/api/tickets/999999"))
                .andExpect(jsonPath("$.message").exists());
        patchJson("/api/tickets/999999/status", Map.of("status", "IN_PROGRESS"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TICKET_NOT_FOUND"));
        getJson("/api/tickets/999999/history").andExpect(status().isNotFound());
        patchJson("/api/tickets/999999", Map.of("priority", "LOW")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Нечисловой идентификатор: 400; неизвестный путь: 404 в том же формате")
    void malformedIdAndUnknownPath() throws Exception {
        getJson("/api/tickets/abc")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        getJson("/api/unknown")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.path").value("/api/unknown"));
    }

    @Test
    @DisplayName("Редактирование меняет только переданные поля; пустое тело и неизвестные поля отклоняются")
    void updateChangesOnlyProvidedFields() throws Exception {
        long id = createTicket("Редактируемая", defaultCategoryId(), "LOW", null);
        patchJson("/api/tickets/" + id, Map.of("description", "уточнённое описание"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("уточнённое описание"))
                .andExpect(jsonPath("$.priority").value("LOW"));
        patchJson("/api/tickets/" + id, Map.of(
                        "priority", "HIGH",
                        "dueAt", TestClockConfig.START.plus(Duration.ofDays(1)).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.dueAt").value("2026-03-11T10:00:00Z"))
                .andExpect(jsonPath("$.description").value("уточнённое описание"));

        patchRaw("/api/tickets/" + id, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMPTY_UPDATE"));
        patchRaw("/api/tickets/" + id, "{\"title\":\"нельзя менять заголовок\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("title")));
        patchJson("/api/tickets/" + id, Map.of("dueAt", TestClockConfig.START.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DUE_DATE"));

        JsonNode current = json(getJson("/api/tickets/" + id).andExpect(status().isOk()).andReturn());
        assertThat(current.get("priority").asText()).isEqualTo("HIGH");
    }

    @Test
    @DisplayName("Завершённые заявки (RESOLVED и CANCELLED) редактировать нельзя: 409 TICKET_CLOSED")
    void closedTicketCannotBeEdited() throws Exception {
        long resolved = createTicket("Решённая");
        changeStatus(resolved, "IN_PROGRESS");
        changeStatus(resolved, "RESOLVED");
        long cancelled = createTicket("Отменённая");
        changeStatus(cancelled, "CANCELLED");

        for (long id : new long[] {resolved, cancelled}) {
            patchJson("/api/tickets/" + id, Map.of("description", "правка"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("TICKET_CLOSED"));
        }
        getJson("/api/tickets/" + resolved).andExpect(jsonPath("$.description").isEmpty());
    }
}
