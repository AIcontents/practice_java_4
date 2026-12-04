package ru.helpdesk.domain;

import java.util.List;

/** Страница результатов поиска. */
public record PageResult<T>(List<T> items, int page, int size, long totalElements) {

    public int totalPages() {
        return (int) ((totalElements + size - 1) / size);
    }
}
