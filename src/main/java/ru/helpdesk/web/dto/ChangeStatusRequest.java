package ru.helpdesk.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ru.helpdesk.domain.TicketStatus;

/** Запрос на смену статуса с необязательным комментарием для истории. */
public record ChangeStatusRequest(
        @NotNull(message = "Целевой статус обязателен")
        TicketStatus status,
        @Size(max = 500, message = "Комментарий не должен быть длиннее 500 символов")
        String comment) {
}
