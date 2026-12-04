package ru.helpdesk.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Запрос на добавление категории в справочник. */
public record CreateCategoryRequest(
        @NotBlank(message = "Название обязательно")
        @Size(max = 100, message = "Название не должно быть длиннее 100 символов")
        String name) {
}
