package ru.helpdesk.domain;

import java.time.Instant;

/** Частичное изменение заявки: {@code null} означает «поле не менять». */
public record TicketPatch(String description, Priority priority, Instant dueAt) {

    public boolean isEmpty() {
        return description == null && priority == null && dueAt == null;
    }
}
