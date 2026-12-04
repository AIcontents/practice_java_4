package ru.helpdesk.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import ru.helpdesk.domain.Priority;
import ru.helpdesk.error.BusinessException;
import ru.helpdesk.error.ErrorCode;

/** Единый формат ошибок (NFR-03): код, статус, сообщение, путь, детали по полям. */
class GlobalExceptionHandlerTest {

    private static final Instant NOW = Instant.parse("2026-03-10T10:00:00Z");

    private GlobalExceptionHandler handler;
    private HttpServletRequest request;

    @BeforeEach
    void setUp() {
        handler = new GlobalExceptionHandler(Clock.fixed(NOW, ZoneOffset.UTC));
        request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/tickets/42");
        when(request.getMethod()).thenReturn("GET");
    }

    @Test
    @DisplayName("Бизнес-ошибка: HTTP-статус и код берутся из ErrorCode (404 для отсутствующей заявки)")
    void businessErrorUsesItsStatusAndCode() {
        ResponseEntity<ApiError> response = handler.handleBusiness(
                new BusinessException(ErrorCode.TICKET_NOT_FOUND, "Заявка не найдена"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(404);
        ApiError body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.status()).isEqualTo(404);
        assertThat(body.code()).isEqualTo("TICKET_NOT_FOUND");
        assertThat(body.message()).isEqualTo("Заявка не найдена");
        assertThat(body.path()).isEqualTo("/api/tickets/42");
        assertThat(body.timestamp()).isEqualTo(NOW);
        assertThat(body.details()).isNull();
    }

    @Test
    @DisplayName("Запрещённый переход статуса даёт 409")
    void forbiddenTransitionIsConflict() {
        ResponseEntity<ApiError> response = handler.handleBusiness(
                new BusinessException(ErrorCode.INVALID_STATUS_TRANSITION, "Переход запрещён"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(response.getBody().code()).isEqualTo("INVALID_STATUS_TRANSITION");
    }

    @Test
    @DisplayName("Ошибка валидации: 400 и список ошибок по полям")
    void validationErrorContainsFieldDetails() throws NoSuchMethodException {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "request");
        bindingResult.addError(new FieldError("request", "title", "Заголовок обязателен"));
        MethodParameter parameter = new MethodParameter(Object.class.getMethod("toString"), -1);

        ResponseEntity<ApiError> response = handler.handleValidation(
                new MethodArgumentNotValidException(parameter, bindingResult), request);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        ApiError body = response.getBody();
        assertThat(body.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(body.details()).hasSize(1);
        assertThat(body.details().get(0).field()).isEqualTo("title");
        assertThat(body.details().get(0).message()).isEqualTo("Заголовок обязателен");
    }

    @Test
    @DisplayName("Недопустимое значение enum в JSON: 400 с перечнем допустимых значений")
    void invalidEnumValueListsAllowedValues() {
        InvalidFormatException cause = InvalidFormatException.from(null, "bad enum", "URGENT", Priority.class);
        cause.prependPath(Object.class, "priority");
        HttpMessageNotReadableException exception =
                new HttpMessageNotReadableException("bad", cause, mock(HttpInputMessage.class));

        ResponseEntity<ApiError> response = handler.handleUnreadable(exception, request);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody().message()).contains("priority").contains("LOW, MEDIUM, HIGH");
    }

    @Test
    @DisplayName("Непредвиденная ошибка: 500 без внутренних деталей в ответе")
    void unexpectedErrorDoesNotLeakDetails() {
        ResponseEntity<ApiError> response = handler.handleOther(
                new IllegalStateException("password=secret"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().code()).isEqualTo("INTERNAL_ERROR");
        assertThat(response.getBody().message()).doesNotContain("secret");
    }
}
