package ru.helpdesk.web.dto;

import jakarta.validation.constraints.Size;
import java.time.Instant;
import ru.helpdesk.domain.Priority;
import ru.helpdesk.service.UpdateTicketCommand;

/** Частичное редактирование заявки: передаются только изменяемые поля. */
public record UpdateTicketRequest(
        @Size(max = 4000, message = "Описание не должно быть длиннее 4000 символов")
        String description,
        Priority priority,
        Instant dueAt) {

    public UpdateTicketCommand toCommand() {
        return new UpdateTicketCommand(description, priority, dueAt);
    }
}
