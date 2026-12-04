package ru.helpdesk.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.helpdesk.web.dto.ChangeStatusRequest;
import ru.helpdesk.web.dto.CreateCategoryRequest;
import ru.helpdesk.web.dto.CreateTicketRequest;
import ru.helpdesk.web.dto.UpdateTicketRequest;

/** Модульные тесты валидации входных данных API (BR-01, BR-02). */
class CreateTicketRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeFactory() {
        factory.close();
    }

    private static <T> Set<String> violatedFields(T request) {
        return validator.validate(request).stream()
                .map((ConstraintViolation<T> violation) -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    @Test
    @DisplayName("Корректный запрос: нарушений нет; необязательные поля можно не передавать")
    void validRequestHasNoViolations() {
        assertThat(violatedFields(new CreateTicketRequest("Не работает VPN", null, 1L, null, null))).isEmpty();
    }

    @Test
    @DisplayName("Заголовок обязателен: пустой, из пробелов и null отклоняются")
    void titleIsRequired() {
        assertThat(violatedFields(new CreateTicketRequest(null, null, 1L, null, null))).containsExactly("title");
        assertThat(violatedFields(new CreateTicketRequest("", null, 1L, null, null))).containsExactly("title");
        assertThat(violatedFields(new CreateTicketRequest("   ", null, 1L, null, null))).containsExactly("title");
    }

    @Test
    @DisplayName("Категория обязательна")
    void categoryIsRequired() {
        assertThat(violatedFields(new CreateTicketRequest("x", null, null, null, null)))
                .containsExactly("categoryId");
    }

    @Test
    @DisplayName("Граница длины заголовка: 200 символов допустимо, 201 - нет")
    void titleLengthBoundary() {
        assertThat(violatedFields(new CreateTicketRequest("a".repeat(200), null, 1L, null, null))).isEmpty();
        assertThat(violatedFields(new CreateTicketRequest("a".repeat(201), null, 1L, null, null)))
                .containsExactly("title");
    }

    @Test
    @DisplayName("Граница длины описания: 4000 допустимо, 4001 - нет")
    void descriptionLengthBoundary() {
        assertThat(violatedFields(new CreateTicketRequest("x", "d".repeat(4000), 1L, null, null))).isEmpty();
        assertThat(violatedFields(new CreateTicketRequest("x", "d".repeat(4001), 1L, null, null)))
                .containsExactly("description");
        assertThat(violatedFields(new UpdateTicketRequest("d".repeat(4001), null, null)))
                .containsExactly("description");
    }

    @Test
    @DisplayName("Несколько ошибок сообщаются одновременно")
    void allViolationsAreReported() {
        assertThat(violatedFields(new CreateTicketRequest(" ", null, null, null, null)))
                .containsExactlyInAnyOrder("title", "categoryId");
    }

    @Test
    @DisplayName("Смена статуса требует целевой статус; название категории обязательно")
    void otherRequestsAreValidated() {
        assertThat(violatedFields(new ChangeStatusRequest(null, null))).containsExactly("status");
        assertThat(violatedFields(new CreateCategoryRequest(" "))).containsExactly("name");
    }
}
