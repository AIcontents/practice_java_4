package ru.helpdesk.web;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import ru.helpdesk.error.BusinessException;
import ru.helpdesk.error.ErrorCode;

/**
 * Единая обработка ошибок: 400 - валидация и некорректные запросы, 404 - объект не найден,
 * 409 - нарушение бизнес-правил, 500 - непредвиденная ошибка (без внутренних деталей в ответе).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final Clock clock;

    public GlobalExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiError> handleBusiness(BusinessException ex, HttpServletRequest request) {
        ErrorCode code = ex.code();
        return build(code.httpStatus(), code.name(), ex.getMessage(), request, null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<ApiError.FieldIssue> details = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new ApiError.FieldIssue(error.getField(), error.getDefaultMessage()))
                .toList();
        return build(400, ErrorCode.VALIDATION_ERROR.name(), "Ошибка валидации запроса", request, details);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadable(HttpMessageNotReadableException ex, HttpServletRequest request) {
        return build(400, ErrorCode.VALIDATION_ERROR.name(), describe(ex), request, null);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        String message = "Недопустимое значение параметра '%s': %s".formatted(ex.getName(), ex.getValue());
        return build(400, ErrorCode.VALIDATION_ERROR.name(), message, request, null);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> handleMissingParameter(
            MissingServletRequestParameterException ex, HttpServletRequest request) {
        String message = "Не указан обязательный параметр '%s'".formatted(ex.getParameterName());
        return build(400, ErrorCode.VALIDATION_ERROR.name(), message, request, null);
    }

    /** Остальные исключения Spring MVC (404 для неизвестного пути, 405, 415 и т.д.) и непредвиденные ошибки. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleOther(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse errorResponse) {
            int status = errorResponse.getStatusCode().value();
            HttpStatus resolved = HttpStatus.resolve(status);
            String code = resolved == null ? "HTTP_" + status : resolved.name();
            return build(status, code, errorResponse.getBody().getDetail(), request, null);
        }
        LOG.error("Необработанная ошибка при обработке {} {}", request.getMethod(), request.getRequestURI(), ex);
        return build(500, ErrorCode.INTERNAL_ERROR.name(), "Внутренняя ошибка сервера", request, null);
    }

    private ResponseEntity<ApiError> build(
            int status, String code, String message, HttpServletRequest request, List<ApiError.FieldIssue> details) {
        HttpStatus resolved = HttpStatus.resolve(status);
        String reason = resolved == null ? "" : resolved.getReasonPhrase();
        ApiError body = new ApiError(clock.instant(), status, reason, code, message, request.getRequestURI(), details);
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
    }

    private static String describe(HttpMessageNotReadableException ex) {
        Throwable cause = ex.getCause();
        if (cause instanceof InvalidFormatException invalid) {
            String field = fieldPath(invalid.getPath());
            Class<?> target = invalid.getTargetType();
            if (target != null && target.isEnum()) {
                String allowed = Arrays.stream(target.getEnumConstants())
                        .map(Object::toString)
                        .collect(Collectors.joining(", "));
                return "Недопустимое значение поля '%s'. Допустимые значения: %s".formatted(field, allowed);
            }
            return "Недопустимое значение поля '%s'".formatted(field);
        }
        if (cause instanceof UnrecognizedPropertyException unknown) {
            return "Неизвестное поле '%s'".formatted(unknown.getPropertyName());
        }
        return "Тело запроса отсутствует или содержит некорректный JSON";
    }

    private static String fieldPath(List<JsonMappingException.Reference> path) {
        return path.stream()
                .map(JsonMappingException.Reference::getFieldName)
                .filter(Objects::nonNull)
                .collect(Collectors.joining("."));
    }
}
