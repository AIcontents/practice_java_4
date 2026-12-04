package ru.helpdesk.service;

import java.time.Instant;
import ru.helpdesk.domain.Priority;
import ru.helpdesk.domain.TicketPatch;

/** Команда редактирования заявки: {@code null} - поле не менять. */
public record UpdateTicketCommand(String description, Priority priority, Instant dueAt) {

    public boolean isEmpty() {
        return description == null && priority == null && dueAt == null;
    }

    public TicketPatch toPatch() {
        return new TicketPatch(description == null ? null : description.strip(), priority, dueAt);
    }
}
