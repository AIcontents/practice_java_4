package ru.helpdesk.web.dto;

import java.time.Instant;
import ru.helpdesk.domain.Priority;
import ru.helpdesk.domain.Ticket;
import ru.helpdesk.domain.TicketStatus;

/** Заявка в ответе API; поле overdue вычисляется на момент формирования ответа. */
public record TicketResponse(
        long id,
        String title,
        String description,
        CategoryResponse category,
        Priority priority,
        TicketStatus status,
        Instant createdAt,
        Instant dueAt,
        Instant closedAt,
        boolean overdue) {

    public static TicketResponse from(Ticket ticket, Instant now) {
        return new TicketResponse(
                ticket.id(),
                ticket.title(),
                ticket.description(),
                CategoryResponse.from(ticket.category()),
                ticket.priority(),
                ticket.status(),
                ticket.createdAt(),
                ticket.dueAt(),
                ticket.closedAt(),
                ticket.isOverdue(now));
    }
}
