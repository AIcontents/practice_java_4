package ru.helpdesk.integration;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.helpdesk.support.AbstractIntegrationTest;

/** Справочник категорий (FR-06). */
class CategoryApiIT extends AbstractIntegrationTest {

    private static final String TEST_CATEGORY = "Тестовая категория";

    @AfterEach
    void removeCreatedCategory() {
        jdbcTemplate.update("DELETE FROM categories WHERE lower(name) = lower(?)", TEST_CATEGORY);
    }

    @Test
    @DisplayName("GET /api/categories: справочник заполнен миграцией V2")
    void listReturnsSeededCategories() throws Exception {
        getJson("/api/categories")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", greaterThanOrEqualTo(6)))
                .andExpect(jsonPath("$[*].name", hasItem("Оборудование")))
                .andExpect(jsonPath("$[*].name", hasItem("Прочее")));
    }

    @Test
    @DisplayName("POST /api/categories: 201; повтор названия (без учёта регистра) - 409; пустое название - 400")
    void createCategoryAndRejectDuplicates() throws Exception {
        postJson("/api/categories", Map.of("name", TEST_CATEGORY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(TEST_CATEGORY))
                .andExpect(jsonPath("$.id").isNumber());
        getJson("/api/categories").andExpect(jsonPath("$[*].name", hasItem(TEST_CATEGORY)));

        postJson("/api/categories", Map.of("name", TEST_CATEGORY.toUpperCase()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_CATEGORY"));
        postJson("/api/categories", Map.of("name", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
