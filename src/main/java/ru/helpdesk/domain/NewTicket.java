package ru.helpdesk.domain;

import java.time.Instant;

/** Данные для вставки новой заявки (статус всегда NEW). */
public record NewTicket(
        String title,
        String description,
        long categoryId,
        Priority priority,
        Instant createdAt,
        Instant dueAt) {
}
