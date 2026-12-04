package ru.helpdesk.repository;

import java.time.Instant;
import java.util.Optional;
import ru.helpdesk.domain.NewTicket;
import ru.helpdesk.domain.PageResult;
import ru.helpdesk.domain.Ticket;
import ru.helpdesk.domain.TicketPatch;
import ru.helpdesk.domain.TicketSearchCriteria;
import ru.helpdesk.domain.TicketStatus;

/** Хранилище заявок. */
public interface TicketRepository {

    /** Сохраняет заявку со статусом NEW и возвращает её идентификатор. */
    long insert(NewTicket ticket);

    Optional<Ticket> findById(long id);

    /**
     * Меняет статус, только если текущий статус в БД равен {@code expected} (защита от гонок).
     *
     * @return {@code true}, если строка обновлена; {@code false}, если заявка не найдена или её статус уже изменён
     */
    boolean updateStatus(long id, TicketStatus expected, TicketStatus target, Instant closedAt);

    /**
     * Обновляет описание, приоритет и/или срок открытой заявки.
     *
     * @return {@code false}, если заявка не найдена или уже завершена
     */
    boolean updateDetails(long id, TicketPatch patch);

    PageResult<Ticket> search(TicketSearchCriteria criteria, Instant now);
}
