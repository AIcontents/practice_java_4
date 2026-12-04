package ru.helpdesk.domain;

import java.time.Instant;

/**
 * Запись истории изменения статуса. Для первой записи (создание заявки) fromStatus равен {@code null}.
 */
public record StatusHistoryEntry(
        long id,
        long ticketId,
        TicketStatus fromStatus,
        TicketStatus toStatus,
        Instant changedAt,
        String comment) {
}
