package ru.helpdesk.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.helpdesk.domain.NewHistoryEntry;
import ru.helpdesk.domain.NewTicket;
import ru.helpdesk.domain.PageResult;
import ru.helpdesk.domain.Priority;
import ru.helpdesk.domain.StatusHistoryEntry;
import ru.helpdesk.domain.Ticket;
import ru.helpdesk.domain.TicketSearchCriteria;
import ru.helpdesk.domain.TicketStatus;
import ru.helpdesk.error.BusinessException;
import ru.helpdesk.error.ErrorCode;
import ru.helpdesk.repository.CategoryRepository;
import ru.helpdesk.repository.StatusHistoryRepository;
import ru.helpdesk.repository.TicketRepository;

/**
 * Бизнес-логика заявок. Изменение статуса и запись в историю выполняются в одной транзакции:
 * любая ошибка откатывает обе операции.
 */
@Service
public class TicketService {

    private final TicketRepository tickets;
    private final CategoryRepository categories;
    private final StatusHistoryRepository history;
    private final Clock clock;

    public TicketService(
            TicketRepository tickets, CategoryRepository categories, StatusHistoryRepository history, Clock clock) {
        this.tickets = tickets;
        this.categories = categories;
        this.history = history;
        this.clock = clock;
    }

    @Transactional
    public Ticket create(CreateTicketCommand command) {
        Instant now = clock.instant();
        if (categories.findById(command.categoryId()).isEmpty()) {
            throw new BusinessException(
                    ErrorCode.UNKNOWN_CATEGORY, "Категория с id=%d не найдена".formatted(command.categoryId()));
        }
        requireDueInFuture(command.dueAt(), now);
        Priority priority = command.priority() == null ? Priority.MEDIUM : command.priority();
        String description = command.description() == null ? null : command.description().strip();

        long id = tickets.insert(new NewTicket(
                command.title(), description, command.categoryId(), priority, now, command.dueAt()));
        history.insert(new NewHistoryEntry(id, null, TicketStatus.NEW, now, "Заявка создана"));
        return load(id);
    }

    @Transactional(readOnly = true)
    public Ticket get(long id) {
        return load(id);
    }

    /** Редактирование описания, приоритета и срока. Завершённые заявки (RESOLVED, CANCELLED) не редактируются. */
    @Transactional
    public Ticket update(long id, UpdateTicketCommand command) {
        if (command.isEmpty()) {
            throw new BusinessException(
                    ErrorCode.EMPTY_UPDATE, "Укажите хотя бы одно из полей: description, priority, dueAt");
        }
        Ticket ticket = load(id);
        if (ticket.status().isTerminal()) {
            throw new BusinessException(
                    ErrorCode.TICKET_CLOSED,
                    "Заявка в статусе %s не может быть изменена".formatted(ticket.status()));
        }
        requireDueInFuture(command.dueAt(), clock.instant());
        if (!tickets.updateDetails(id, command.toPatch())) {
            throw concurrentModification();
        }
        return load(id);
    }

    /**
     * Изменение статуса по правилам {@link TicketStatus}. При запрещённом переходе ничего не записывается
     * (ни статус, ни история) и возвращается ошибка 409.
     */
    @Transactional
    public Ticket changeStatus(long id, TicketStatus target, String comment) {
        Ticket ticket = load(id);
        TicketStatus current = ticket.status();
        if (!current.canTransitionTo(target)) {
            throw new BusinessException(
                    ErrorCode.INVALID_STATUS_TRANSITION,
                    "Переход %s -> %s запрещён".formatted(current, target));
        }
        Instant now = clock.instant();
        Instant closedAt = target.isTerminal() ? now : null;
        if (!tickets.updateStatus(id, current, target, closedAt)) {
            throw concurrentModification();
        }
        String note = comment == null || comment.isBlank() ? null : comment.strip();
        history.insert(new NewHistoryEntry(id, current, target, now, note));
        return load(id);
    }

    @Transactional(readOnly = true)
    public PageResult<Ticket> search(TicketSearchCriteria criteria) {
        return tickets.search(criteria, clock.instant());
    }

    @Transactional(readOnly = true)
    public List<StatusHistoryEntry> history(long ticketId) {
        load(ticketId);
        return history.findByTicketId(ticketId);
    }

    private Ticket load(long id) {
        return tickets.findById(id)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.TICKET_NOT_FOUND, "Заявка с id=%d не найдена".formatted(id)));
    }

    private static void requireDueInFuture(Instant dueAt, Instant now) {
        if (dueAt != null && !dueAt.isAfter(now)) {
            throw new BusinessException(
                    ErrorCode.INVALID_DUE_DATE, "Срок выполнения должен быть позже текущего момента");
        }
    }

    private static BusinessException concurrentModification() {
        return new BusinessException(
                ErrorCode.CONCURRENT_MODIFICATION, "Заявка была изменена другим запросом, повторите операцию");
    }
}
