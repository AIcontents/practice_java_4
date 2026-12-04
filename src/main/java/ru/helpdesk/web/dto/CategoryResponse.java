package ru.helpdesk.web.dto;

import ru.helpdesk.domain.Category;

public record CategoryResponse(long id, String name) {

    public static CategoryResponse from(Category category) {
        return new CategoryResponse(category.id(), category.name());
    }
}
