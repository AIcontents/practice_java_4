package ru.helpdesk.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import ru.helpdesk.domain.Category;
import ru.helpdesk.domain.NewHistoryEntry;
import ru.helpdesk.domain.NewTicket;
import ru.helpdesk.domain.Priority;
import ru.helpdesk.domain.Ticket;
import ru.helpdesk.domain.TicketPatch;
import ru.helpdesk.domain.TicketStatus;
import ru.helpdesk.error.BusinessException;
import ru.helpdesk.error.ErrorCode;
import ru.helpdesk.repository.CategoryRepository;
import ru.helpdesk.repository.StatusHistoryRepository;
import ru.helpdesk.repository.TicketRepository;

/**
 * Модульные тесты бизнес-логики заявок. Репозитории подменены Mockito, время фиксировано через Clock,
 * поэтому результат не зависит от даты запуска и порядка тестов.
 */
class TicketServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-10T10:00:00Z");
    private static final Category CATEGORY = new Category(1, "Сеть и интернет");

    private TicketRepository tickets;
    private CategoryRepository categories;
    private StatusHistoryRepository history;
    private TicketService service;

    @BeforeEach
    void setUp() {
        tickets = mock(TicketRepository.class);
        categories = mock(CategoryRepository.class);
        history = mock(StatusHistoryRepository.class);
        service = new TicketService(tickets, categories, history, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Ticket ticket(long id, TicketStatus status) {
        Instant closedAt = status.isTerminal() ? NOW : null;
        return new Ticket(id, "Заголовок", null, CATEGORY, Priority.MEDIUM, status,
                NOW.minusSeconds(3600), null, closedAt);
    }

    private static ErrorCode codeOf(Executable executable) {
        return assertThrows(BusinessException.class, executable).code();
    }

    @Test
    @DisplayName("Создание: статус NEW, приоритет по умолчанию MEDIUM, заголовок без пробелов, первая запись истории")
    void createStoresTicketWithDefaultsAndInitialHistory() {
        when(categories.findById(1L)).thenReturn(Optional.of(CATEGORY));
        when(tickets.insert(any(NewTicket.class))).thenReturn(10L);
        when(tickets.findById(10L)).thenReturn(Optional.of(ticket(10, TicketStatus.NEW)));

        Ticket created = service.create(new CreateTicketCommand("  Не работает VPN ", null, 1, null, null));

        assertThat(created.id()).isEqualTo(10L);
        ArgumentCaptor<NewTicket> stored = ArgumentCaptor.forClass(NewTicket.class);
        verify(tickets).insert(stored.capture());
        assertThat(stored.getValue().title()).isEqualTo("Не работает VPN");
        assertThat(stored.getValue().priority()).isEqualTo(Priority.MEDIUM);
        assertThat(stored.getValue().createdAt()).isEqualTo(NOW);

        ArgumentCaptor<NewHistoryEntry> entry = ArgumentCaptor.forClass(NewHistoryEntry.class);
        verify(history).insert(entry.capture());
        assertThat(entry.getValue().ticketId()).isEqualTo(10L);
        assertThat(entry.getValue().fromStatus()).isNull();
        assertThat(entry.getValue().toStatus()).isEqualTo(TicketStatus.NEW);
        assertThat(entry.getValue().changedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("Создание с несуществующей категорией: UNKNOWN_CATEGORY, в хранилища ничего не пишется")
    void createWithUnknownCategoryFailsWithoutWriting() {
        when(categories.findById(5L)).thenReturn(Optional.empty());

        ErrorCode code = codeOf(() -> service.create(new CreateTicketCommand("x", null, 5, null, null)));

        assertThat(code).isEqualTo(ErrorCode.UNKNOWN_CATEGORY);
        verifyNoInteractions(tickets, history);
    }

    @Test
    @DisplayName("Срок выполнения должен быть строго позже текущего момента (в момент создания - ошибка)")
    void createWithDueDateNotInFutureFails() {
        when(categories.findById(1L)).thenReturn(Optional.of(CATEGORY));

        assertThat(codeOf(() -> service.create(new CreateTicketCommand("x", null, 1, null, NOW))))
                .isEqualTo(ErrorCode.INVALID_DUE_DATE);
        assertThat(codeOf(() -> service.create(new CreateTicketCommand("x", null, 1, null, NOW.minusSeconds(1)))))
                .isEqualTo(ErrorCode.INVALID_DUE_DATE);
        verify(tickets, never()).insert(any(NewTicket.class));
    }

    @Test
    @DisplayName("Пустой заголовок отклоняется ещё до обращения к хранилищу")
    void blankTitleIsRejectedByCommand() {
        BusinessException error = assertThrows(
                BusinessException.class, () -> new CreateTicketCommand("   ", null, 1, null, null));
        assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    @DisplayName("Запрещённый переход: 409, статус и история не изменяются")
    void forbiddenTransitionChangesNothing() {
        when(tickets.findById(1L)).thenReturn(Optional.of(ticket(1, TicketStatus.RESOLVED)));

        ErrorCode code = codeOf(() -> service.changeStatus(1, TicketStatus.IN_PROGRESS, null));

        assertThat(code).isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION);
        verify(tickets, never()).updateStatus(anyLong(), any(), any(), any());
        verifyNoInteractions(history);
    }

    @Test
    @DisplayName("Успешный переход: сначала обновляется статус, затем пишется история с комментарием")
    void successfulTransitionUpdatesStatusAndThenWritesHistory() {
        when(tickets.findById(1L)).thenReturn(
                Optional.of(ticket(1, TicketStatus.NEW)), Optional.of(ticket(1, TicketStatus.IN_PROGRESS)));
        when(tickets.updateStatus(1L, TicketStatus.NEW, TicketStatus.IN_PROGRESS, null)).thenReturn(true);

        Ticket result = service.changeStatus(1, TicketStatus.IN_PROGRESS, "  беру в работу ");

        assertThat(result.status()).isEqualTo(TicketStatus.IN_PROGRESS);
        InOrder order = inOrder(tickets, history);
        order.verify(tickets).updateStatus(1L, TicketStatus.NEW, TicketStatus.IN_PROGRESS, null);
        ArgumentCaptor<NewHistoryEntry> entry = ArgumentCaptor.forClass(NewHistoryEntry.class);
        order.verify(history).insert(entry.capture());
        assertThat(entry.getValue().fromStatus()).isEqualTo(TicketStatus.NEW);
        assertThat(entry.getValue().toStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(entry.getValue().comment()).isEqualTo("беру в работу");
        assertThat(entry.getValue().changedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("Решение заявки (RESOLVED) фиксирует время закрытия")
    void resolvingSetsClosedAt() {
        when(tickets.findById(1L)).thenReturn(
                Optional.of(ticket(1, TicketStatus.IN_PROGRESS)), Optional.of(ticket(1, TicketStatus.RESOLVED)));
        when(tickets.updateStatus(1L, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, NOW)).thenReturn(true);

        Ticket result = service.changeStatus(1, TicketStatus.RESOLVED, null);

        assertThat(result.status()).isEqualTo(TicketStatus.RESOLVED);
        verify(tickets).updateStatus(1L, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, NOW);
    }

    @Test
    @DisplayName("Отмена из NEW разрешена и тоже фиксирует время закрытия")
    void cancellingFromNewSetsClosedAt() {
        when(tickets.findById(1L)).thenReturn(
                Optional.of(ticket(1, TicketStatus.NEW)), Optional.of(ticket(1, TicketStatus.CANCELLED)));
        when(tickets.updateStatus(1L, TicketStatus.NEW, TicketStatus.CANCELLED, NOW)).thenReturn(true);

        assertThat(service.changeStatus(1, TicketStatus.CANCELLED, null).status())
                .isEqualTo(TicketStatus.CANCELLED);
    }

    @Test
    @DisplayName("Параллельное изменение (статус в БД уже другой): 409 и история не пишется")
    void concurrentModificationDoesNotWriteHistory() {
        when(tickets.findById(1L)).thenReturn(Optional.of(ticket(1, TicketStatus.NEW)));
        when(tickets.updateStatus(1L, TicketStatus.NEW, TicketStatus.IN_PROGRESS, null)).thenReturn(false);

        ErrorCode code = codeOf(() -> service.changeStatus(1, TicketStatus.IN_PROGRESS, null));

        assertThat(code).isEqualTo(ErrorCode.CONCURRENT_MODIFICATION);
        verifyNoInteractions(history);
    }

    @Test
    @DisplayName("Редактирование завершённой заявки запрещено: TICKET_CLOSED")
    void updatingClosedTicketIsForbidden() {
        when(tickets.findById(1L)).thenReturn(Optional.of(ticket(1, TicketStatus.CANCELLED)));

        ErrorCode code = codeOf(() -> service.update(1, new UpdateTicketCommand("новое", null, null)));

        assertThat(code).isEqualTo(ErrorCode.TICKET_CLOSED);
        verify(tickets, never()).updateDetails(anyLong(), any(TicketPatch.class));
    }

    @Test
    @DisplayName("Редактирование без полей: EMPTY_UPDATE")
    void updateWithoutFieldsFails() {
        ErrorCode code = codeOf(() -> service.update(1, new UpdateTicketCommand(null, null, null)));

        assertThat(code).isEqualTo(ErrorCode.EMPTY_UPDATE);
        verifyNoInteractions(tickets);
    }

    @Test
    @DisplayName("Редактирование: новый срок должен быть в будущем")
    void updateWithPastDueDateFails() {
        when(tickets.findById(1L)).thenReturn(Optional.of(ticket(1, TicketStatus.NEW)));

        ErrorCode code = codeOf(() -> service.update(1, new UpdateTicketCommand(null, null, NOW)));

        assertThat(code).isEqualTo(ErrorCode.INVALID_DUE_DATE);
    }

    @Test
    @DisplayName("Редактирование открытой заявки передаёт в хранилище только заданные поля")
    void updateAppliesOnlyProvidedFields() {
        when(tickets.findById(1L)).thenReturn(Optional.of(ticket(1, TicketStatus.NEW)));
        when(tickets.updateDetails(anyLong(), any(TicketPatch.class))).thenReturn(true);

        service.update(1, new UpdateTicketCommand("  описание ", null, null));

        ArgumentCaptor<TicketPatch> patch = ArgumentCaptor.forClass(TicketPatch.class);
        verify(tickets).updateDetails(anyLong(), patch.capture());
        assertThat(patch.getValue().description()).isEqualTo("описание");
        assertThat(patch.getValue().priority()).isNull();
        assertThat(patch.getValue().dueAt()).isNull();
    }

    @Test
    @DisplayName("Обращение к отсутствующей заявке: TICKET_NOT_FOUND (получение, смена статуса, история)")
    void unknownTicketIsReportedAsNotFound() {
        when(tickets.findById(7L)).thenReturn(Optional.empty());

        assertThat(codeOf(() -> service.get(7))).isEqualTo(ErrorCode.TICKET_NOT_FOUND);
        assertThat(codeOf(() -> service.changeStatus(7, TicketStatus.IN_PROGRESS, null)))
                .isEqualTo(ErrorCode.TICKET_NOT_FOUND);
        assertThat(codeOf(() -> service.history(7))).isEqualTo(ErrorCode.TICKET_NOT_FOUND);
        verify(history, never()).findByTicketId(anyLong());
    }
}
