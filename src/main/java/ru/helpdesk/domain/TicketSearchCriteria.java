package ru.helpdesk.domain;

import java.time.Instant;
import ru.helpdesk.error.BusinessException;
import ru.helpdesk.error.ErrorCode;

/**
 * Условия поиска заявок. Любое условие, равное {@code null}, не применяется.
 * Нарушение ограничений (страница, размер, период) приводит к {@link BusinessException} (HTTP 400).
 *
 * @param overdue {@code true} - только просроченные, {@code false} - только непросроченные
 * @param text подстрока для поиска без учёта регистра в заголовке и описании
 * @param createdFrom начало периода создания (включительно)
 * @param createdTo конец периода создания (не включительно)
 */
public record TicketSearchCriteria(
        TicketStatus status,
        Priority priority,
        Long categoryId,
        Boolean overdue,
        String text,
        Instant createdFrom,
        Instant createdTo,
        int page,
        int size,
        SortField sortField,
        SortDirection sortDirection) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    public TicketSearchCriteria {
        if (page < 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Параметр page должен быть не меньше 0");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Параметр size должен быть в диапазоне от 1 до " + MAX_SIZE);
        }
        if (createdFrom != null && createdTo != null && !createdFrom.isBefore(createdTo)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Параметр createdFrom должен быть раньше createdTo");
        }
        text = text == null || text.isBlank() ? null : text.strip();
        sortField = sortField == null ? SortField.CREATED_AT : sortField;
        sortDirection = sortDirection == null ? SortDirection.DESC : sortDirection;
    }

    /** Поле сортировки (допустимые значения параметра sortBy). */
    public enum SortField {
        CREATED_AT("createdAt"),
        DUE_AT("dueAt"),
        PRIORITY("priority"),
        STATUS("status"),
        ID("id");

        private final String parameter;

        SortField(String parameter) {
            this.parameter = parameter;
        }

        public static SortField fromParameter(String value) {
            for (SortField field : values()) {
                if (field.parameter.equals(value)) {
                    return field;
                }
            }
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Недопустимое значение sortBy: '%s'. Допустимо: createdAt, dueAt, priority, status, id"
                            .formatted(value));
        }
    }

    /** Направление сортировки (параметр order). */
    public enum SortDirection {
        ASC,
        DESC;

        public static SortDirection fromParameter(String value) {
            for (SortDirection direction : values()) {
                if (direction.name().equalsIgnoreCase(value)) {
                    return direction;
                }
            }
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "Недопустимое значение order: '%s'. Допустимо: asc, desc".formatted(value));
        }
    }
}
