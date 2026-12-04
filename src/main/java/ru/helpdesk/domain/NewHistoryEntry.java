package ru.helpdesk.domain;

import java.time.Instant;

/** Данные для добавления записи в историю статусов. */
public record NewHistoryEntry(
        long ticketId,
        TicketStatus fromStatus,
        TicketStatus toStatus,
        Instant changedAt,
        String comment) {
}
