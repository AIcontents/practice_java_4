package ru.helpdesk.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import ru.helpdesk.support.AbstractIntegrationTest;
import ru.helpdesk.support.TestClockConfig;

/** Интеграционные тесты поиска: фильтры, пагинация, сортировка, просрочка (FR-05, BR-08). */
class TicketSearchIT extends AbstractIntegrationTest {

    private ResultActions search(String... paramsNameValue) throws Exception {
        var request = get("/api/tickets").accept(MediaType.APPLICATION_JSON);
        for (int i = 0; i < paramsNameValue.length; i += 2) {
            request = request.param(paramsNameValue[i], paramsNameValue[i + 1]);
        }
        return mockMvc.perform(request);
    }

    @Test
    @DisplayName("Фильтры по статусу, приоритету, категории и тексту работают по отдельности и вместе")
    void filtersByStatusPriorityCategoryAndText() throws Exception {
        long network = categoryId("Сеть и интернет");
        long hardware = categoryId("Оборудование");
        long printer = createTicket("Принтер не печатает", hardware, "HIGH", null);
        createTicket("VPN не подключается", network, "LOW", null);
        createTicket("Почта: ошибка отправки", network, "MEDIUM", null);
        changeStatus(printer, "IN_PROGRESS");

        search().andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(3));
        search("status", "IN_PROGRESS")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Принтер не печатает"));
        search("priority", "LOW")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("VPN не подключается"));
        search("categoryId", String.valueOf(network)).andExpect(jsonPath("$.totalElements").value(2));
        search("q", "ПРИНТЕР").andExpect(jsonPath("$.totalElements").value(1));
        search("q", "почта").andExpect(jsonPath("$.totalElements").value(1));
        search("status", "NEW", "categoryId", String.valueOf(network))
                .andExpect(jsonPath("$.totalElements").value(2));
        search("status", "RESOLVED").andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    @DisplayName("Пагинация и сортировка: страницы, общее число, порядок")
    void paginationAndSorting() throws Exception {
        String[] priorities = {"LOW", "HIGH", "MEDIUM", "LOW", "HIGH"};
        for (int i = 0; i < priorities.length; i++) {
            clock.advance(Duration.ofMinutes(1));
            createTicket("Заявка " + (i + 1), defaultCategoryId(), priorities[i], null);
        }

        search("size", "2", "page", "1", "sortBy", "createdAt", "order", "asc")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.content[*].title", contains("Заявка 3", "Заявка 4")));
        search("size", "2", "page", "2", "sortBy", "createdAt", "order", "asc")
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Заявка 5"));
        search("sortBy", "priority", "order", "desc", "size", "5")
                .andExpect(jsonPath("$.content[0].priority").value("HIGH"))
                .andExpect(jsonPath("$.content[4].priority").value("LOW"));
        // по умолчанию: новые заявки первыми
        search().andExpect(jsonPath("$.content[0].title").value("Заявка 5"));
        // страница за пределами выборки пуста
        search("page", "10").andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    @DisplayName("Некорректные параметры поиска: 400")
    void invalidSearchParametersReturn400() throws Exception {
        search("size", "0").andExpect(status().isBadRequest());
        search("size", "101").andExpect(status().isBadRequest());
        search("page", "-1").andExpect(status().isBadRequest());
        search("sortBy", "title").andExpect(status().isBadRequest());
        search("order", "sideways").andExpect(status().isBadRequest());
        search("status", "DONE").andExpect(status().isBadRequest());
        search("priority", "URGENT").andExpect(status().isBadRequest());
        search("categoryId", "abc").andExpect(status().isBadRequest());
        search("createdFrom", "вчера").andExpect(status().isBadRequest());
        search("createdFrom", "2026-03-10T10:00:00Z", "createdTo", "2026-03-10T10:00:00Z")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("Период создания: createdFrom включительно, createdTo не включительно")
    void createdPeriodIsHalfOpen() throws Exception {
        createTicket("Первая");
        clock.advance(Duration.ofHours(1));
        createTicket("Вторая");
        Instant second = TestClockConfig.START.plus(Duration.ofHours(1));

        search("createdFrom", second.toString()).andExpect(jsonPath("$.totalElements").value(1));
        search("createdTo", second.toString()).andExpect(jsonPath("$.totalElements").value(1));
        search("createdFrom", TestClockConfig.START.toString(), "createdTo", second.plusSeconds(1).toString())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    @DisplayName("Просрочка вычисляется по управляемому времени: в момент срока ещё нет, после срока - да")
    void overdueFollowsTheClock() throws Exception {
        Instant due = TestClockConfig.START.plus(Duration.ofHours(1));
        long id = createTicket("Со сроком", defaultCategoryId(), "HIGH", due);
        createTicket("Без срока");

        clock.set(due);
        search("overdue", "true").andExpect(jsonPath("$.totalElements").value(0));
        getJson("/api/tickets/" + id).andExpect(jsonPath("$.overdue").value(false));

        clock.set(due.plusSeconds(1));
        search("overdue", "true")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].overdue").value(true));
        search("overdue", "false").andExpect(jsonPath("$.totalElements").value(1));
        getJson("/api/tickets/" + id).andExpect(jsonPath("$.overdue").value(true));

        // решённая заявка перестаёт быть просроченной
        changeStatus(id, "IN_PROGRESS");
        changeStatus(id, "RESOLVED");
        search("overdue", "true").andExpect(jsonPath("$.totalElements").value(0));
        JsonNode resolved = json(getJson("/api/tickets/" + id).andReturn());
        assertThat(resolved.get("overdue").asBoolean()).isFalse();
    }
}
