package ru.helpdesk.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** Модульные тесты правил переходов статусов (BR-04, BR-05, BR-06). */
class TicketStatusTest {

    @ParameterizedTest(name = "{0} -> {1}: разрешён = {2}")
    @DisplayName("Матрица переходов: только NEW->IN_PROGRESS->RESOLVED и отмена из NEW/IN_PROGRESS")
    @CsvSource({
        "NEW, NEW, false",
        "NEW, IN_PROGRESS, true",
        "NEW, RESOLVED, false",
        "NEW, CANCELLED, true",
        "IN_PROGRESS, NEW, false",
        "IN_PROGRESS, IN_PROGRESS, false",
        "IN_PROGRESS, RESOLVED, true",
        "IN_PROGRESS, CANCELLED, true",
        "RESOLVED, NEW, false",
        "RESOLVED, IN_PROGRESS, false",
        "RESOLVED, RESOLVED, false",
        "RESOLVED, CANCELLED, false",
        "CANCELLED, NEW, false",
        "CANCELLED, IN_PROGRESS, false",
        "CANCELLED, RESOLVED, false",
        "CANCELLED, CANCELLED, false"
    })
    void transitionMatrix(TicketStatus from, TicketStatus to, boolean allowed) {
        assertThat(from.canTransitionTo(to)).isEqualTo(allowed);
    }

    @ParameterizedTest
    @DisplayName("Завершённые заявки (RESOLVED, CANCELLED) нельзя повторно открыть: исходящих переходов нет")
    @EnumSource(value = TicketStatus.class, names = {"RESOLVED", "CANCELLED"})
    void terminalStatusesHaveNoOutgoingTransitions(TicketStatus status) {
        assertThat(status.isTerminal()).isTrue();
        assertThat(status.isOpen()).isFalse();
        assertThat(status.allowedTargets()).isEmpty();
    }

    @ParameterizedTest
    @DisplayName("NEW и IN_PROGRESS - открытые статусы")
    @EnumSource(value = TicketStatus.class, names = {"NEW", "IN_PROGRESS"})
    void openStatuses(TicketStatus status) {
        assertThat(status.isOpen()).isTrue();
        assertThat(status.isTerminal()).isFalse();
    }

    @Test
    @DisplayName("Отмена разрешена из NEW и IN_PROGRESS")
    void cancellationIsAllowedFromNewAndInProgress() {
        assertThat(TicketStatus.NEW.allowedTargets()).containsExactlyInAnyOrder(
                TicketStatus.IN_PROGRESS, TicketStatus.CANCELLED);
        assertThat(TicketStatus.IN_PROGRESS.allowedTargets()).containsExactlyInAnyOrder(
                TicketStatus.RESOLVED, TicketStatus.CANCELLED);
    }

    @Test
    @DisplayName("Переход в null запрещён")
    void nullTargetIsNotAllowed() {
        Set<TicketStatus> all = Set.of(TicketStatus.values());
        assertThat(all).allSatisfy(status -> assertThat(status.canTransitionTo(null)).isFalse());
    }
}
