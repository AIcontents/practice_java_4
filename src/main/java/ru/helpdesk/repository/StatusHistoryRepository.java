package ru.helpdesk.repository;

import java.util.List;
import ru.helpdesk.domain.NewHistoryEntry;
import ru.helpdesk.domain.StatusHistoryEntry;

/** Хранилище истории изменения статусов. */
public interface StatusHistoryRepository {

    void insert(NewHistoryEntry entry);

    /** История заявки в хронологическом порядке. */
    List<StatusHistoryEntry> findByTicketId(long ticketId);
}
