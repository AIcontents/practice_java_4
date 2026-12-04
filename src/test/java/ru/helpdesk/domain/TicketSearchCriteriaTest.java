package ru.helpdesk.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ru.helpdesk.domain.TicketSearchCriteria.SortDirection;
import ru.helpdesk.domain.TicketSearchCriteria.SortField;
import ru.helpdesk.error.BusinessException;
import ru.helpdesk.error.ErrorCode;

/** Валидация параметров поиска и пагинации (FR-05, BR-09). */
class TicketSearchCriteriaTest {

    private static TicketSearchCriteria criteria(int page, int size) {
        return new TicketSearchCriteria(null, null, null, null, null, null, null, page, size, null, null);
    }

    @ParameterizedTest
    @DisplayName("Размер страницы вне диапазона 1..100 - ошибка валидации")
    @ValueSource(ints = {-1, 0, 101, 1000})
    void invalidSizeIsRejected(int size) {
        BusinessException error = assertThrows(BusinessException.class, () -> criteria(0, size));
        assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    @DisplayName("Отрицательный номер страницы - ошибка валидации")
    void negativePageIsRejected() {
        BusinessException error = assertThrows(BusinessException.class, () -> criteria(-1, 10));
        assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    @DisplayName("Граничные значения size=1 и size=100 допустимы")
    void boundarySizesAreAccepted() {
        assertThat(criteria(0, 1).size()).isEqualTo(1);
        assertThat(criteria(0, TicketSearchCriteria.MAX_SIZE).size()).isEqualTo(100);
    }

    @Test
    @DisplayName("Период создания: createdFrom должен быть строго раньше createdTo")
    void invalidCreatedPeriodIsRejected() {
        Instant moment = Instant.parse("2026-03-10T10:00:00Z");
        BusinessException error = assertThrows(BusinessException.class,
                () -> new TicketSearchCriteria(null, null, null, null, null, moment, moment, 0, 10, null, null));
        assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    @DisplayName("Значения по умолчанию: сортировка по дате создания по убыванию, пустой текст игнорируется")
    void defaultsAreApplied() {
        TicketSearchCriteria criteria = new TicketSearchCriteria(
                null, null, null, null, "   ", null, null, 0, 20, null, null);
        assertThat(criteria.sortField()).isEqualTo(SortField.CREATED_AT);
        assertThat(criteria.sortDirection()).isEqualTo(SortDirection.DESC);
        assertThat(criteria.text()).isNull();
    }

    @Test
    @DisplayName("Параметры сортировки разбираются, неизвестные значения отклоняются")
    void sortParametersAreParsed() {
        assertThat(SortField.fromParameter("dueAt")).isEqualTo(SortField.DUE_AT);
        assertThat(SortDirection.fromParameter("ASC")).isEqualTo(SortDirection.ASC);
        assertThat(SortDirection.fromParameter("desc")).isEqualTo(SortDirection.DESC);
        assertThrows(BusinessException.class, () -> SortField.fromParameter("title; DROP TABLE tickets"));
        assertThrows(BusinessException.class, () -> SortDirection.fromParameter("sideways"));
    }

    @Test
    @DisplayName("Число страниц округляется вверх")
    void totalPagesRoundsUp() {
        assertThat(new PageResult<>(java.util.List.of(), 0, 10, 0).totalPages()).isZero();
        assertThat(new PageResult<>(java.util.List.of(), 0, 10, 10).totalPages()).isEqualTo(1);
        assertThat(new PageResult<>(java.util.List.of(), 0, 10, 11).totalPages()).isEqualTo(2);
    }
}
