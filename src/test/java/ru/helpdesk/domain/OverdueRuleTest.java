package ru.helpdesk.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Модульные тесты правила просрочки (BR-08): время задаётся явно, от даты запуска результат не зависит. */
class OverdueRuleTest {

    private static final Instant DUE = Instant.parse("2026-03-10T12:00:00Z");

    @ParameterizedTest
    @DisplayName("Открытая заявка после срока просрочена")
    @EnumSource(value = TicketStatus.class, names = {"NEW", "IN_PROGRESS"})
    void openTicketAfterDueIsOverdue(TicketStatus status) {
        assertThat(OverdueRule.isOverdue(status, DUE, DUE.plusSeconds(1))).isTrue();
    }

    @ParameterizedTest
    @DisplayName("Открытая заявка до срока не просрочена")
    @EnumSource(value = TicketStatus.class, names = {"NEW", "IN_PROGRESS"})
    void openTicketBeforeDueIsNotOverdue(TicketStatus status) {
        assertThat(OverdueRule.isOverdue(status, DUE, DUE.minusSeconds(1))).isFalse();
    }

    @Test
    @DisplayName("Граница: в момент наступления срока заявка ещё не просрочена, через наносекунду - просрочена")
    void dueInstantIsTheBoundary() {
        assertThat(OverdueRule.isOverdue(TicketStatus.NEW, DUE, DUE)).isFalse();
        assertThat(OverdueRule.isOverdue(TicketStatus.NEW, DUE, DUE.plusNanos(1))).isTrue();
    }

    @ParameterizedTest
    @DisplayName("Завершённые заявки не бывают просроченными, даже если срок давно истёк")
    @EnumSource(value = TicketStatus.class, names = {"RESOLVED", "CANCELLED"})
    void terminalTicketIsNeverOverdue(TicketStatus status) {
        assertThat(OverdueRule.isOverdue(status, DUE, DUE.plusSeconds(86_400))).isFalse();
    }

    @Test
    @DisplayName("Заявка без срока не бывает просроченной")
    void ticketWithoutDueIsNeverOverdue() {
        assertThat(OverdueRule.isOverdue(TicketStatus.IN_PROGRESS, null, DUE.plusSeconds(86_400))).isFalse();
    }

    @Test
    @DisplayName("Ticket.isOverdue использует то же правило")
    void ticketDelegatesToRule() {
        Ticket ticket = new Ticket(1, "t", null, new Category(1, "c"), Priority.LOW, TicketStatus.NEW,
                DUE.minusSeconds(3600), DUE, null);
        assertThat(ticket.isOverdue(DUE)).isFalse();
        assertThat(ticket.isOverdue(DUE.plusMillis(1))).isTrue();
    }
}
