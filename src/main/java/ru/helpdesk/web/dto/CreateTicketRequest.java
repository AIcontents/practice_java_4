package ru.helpdesk.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import ru.helpdesk.domain.Priority;
import ru.helpdesk.service.CreateTicketCommand;

/** Тело запроса на создание заявки. Обязательны заголовок и категория. */
public record CreateTicketRequest(
        @NotBlank(message = "Заголовок обязателен")
        @Size(max = 200, message = "Заголовок не должен быть длиннее 200 символов")
        String title,
        @Size(max = 4000, message = "Описание не должно быть длиннее 4000 символов")
        String description,
        @NotNull(message = "Категория обязательна")
        Long categoryId,
        Priority priority,
        Instant dueAt) {

    public CreateTicketCommand toCommand() {
        return new CreateTicketCommand(title, description, categoryId, priority, dueAt);
    }
}
