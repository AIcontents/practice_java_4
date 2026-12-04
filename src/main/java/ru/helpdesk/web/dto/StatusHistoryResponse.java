package ru.helpdesk.web.dto;

import java.time.Instant;
import ru.helpdesk.domain.StatusHistoryEntry;
import ru.helpdesk.domain.TicketStatus;

public record StatusHistoryResponse(
        long id, TicketStatus fromStatus, TicketStatus toStatus, Instant changedAt, String comment) {

    public static StatusHistoryResponse from(StatusHistoryEntry entry) {
        return new StatusHistoryResponse(
                entry.id(), entry.fromStatus(), entry.toStatus(), entry.changedAt(), entry.comment());
    }
}
