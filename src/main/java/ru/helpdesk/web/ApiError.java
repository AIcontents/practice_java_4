package ru.helpdesk.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * Единый формат ошибки для всех ответов API.
 *
 * @param code машиночитаемый код (см. {@code ErrorCode}) или имя HTTP-статуса
 * @param details ошибки по полям (только для ошибок валидации тела запроса)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(
        Instant timestamp,
        int status,
        String error,
        String code,
        String message,
        String path,
        List<FieldIssue> details) {

    /** Ошибка конкретного поля запроса. */
    public record FieldIssue(String field, String message) {
    }
}
