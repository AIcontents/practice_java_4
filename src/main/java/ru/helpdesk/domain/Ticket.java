package ru.helpdesk.domain;

import java.time.Instant;

/**
 * Заявка. Поля description, dueAt и closedAt могут быть {@code null}.
 *
 * @param closedAt время закрытия: задано для завершённых заявок (RESOLVED и CANCELLED)
 */
public record Ticket(
        long id,
        String title,
        String description,
        Category category,
        Priority priority,
        TicketStatus status,
        Instant createdAt,
        Instant dueAt,
        Instant closedAt) {

    public boolean isOverdue(Instant now) {
        return OverdueRule.isOverdue(status, dueAt, now);
    }
}
