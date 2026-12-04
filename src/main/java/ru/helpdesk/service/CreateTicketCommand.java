package ru.helpdesk.service;

import java.time.Instant;
import ru.helpdesk.domain.Priority;
import ru.helpdesk.error.BusinessException;
import ru.helpdesk.error.ErrorCode;

/**
 * Команда создания заявки. Заголовок и категория обязательны; приоритет по умолчанию MEDIUM,
 * срок выполнения необязателен.
 */
public record CreateTicketCommand(String title, String description, long categoryId, Priority priority, Instant dueAt) {

    public CreateTicketCommand {
        if (title == null || title.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Заголовок заявки обязателен");
        }
        title = title.strip();
    }
}
