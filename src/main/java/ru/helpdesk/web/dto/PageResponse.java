package ru.helpdesk.web.dto;

import java.util.List;
import java.util.function.Function;
import ru.helpdesk.domain.PageResult;

/** Страница результатов: страницы нумеруются с 0. */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <S, T> PageResponse<T> from(PageResult<S> result, Function<S, T> mapper) {
        return new PageResponse<>(
                result.items().stream().map(mapper).toList(),
                result.page(),
                result.size(),
                result.totalElements(),
                result.totalPages());
    }
}
