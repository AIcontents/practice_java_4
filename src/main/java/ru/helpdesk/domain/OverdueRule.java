package ru.helpdesk.domain;

import java.time.Instant;

/** Правило просрочки заявки - единое для API, фильтрации и статистики. */
public final class OverdueRule {

    private OverdueRule() {
    }

    /**
     * Заявка просрочена, если срок задан, уже истёк и заявка всё ещё открыта (NEW или IN_PROGRESS).
     *
     * <p>Граница: в момент {@code dueAt} заявка ещё не просрочена, просрочка начинается строго после срока.
     *
     * @param status статус заявки
     * @param dueAt срок выполнения (может быть {@code null})
     * @param now текущий момент
     */
    public static boolean isOverdue(TicketStatus status, Instant dueAt, Instant now) {
        return status.isOpen() && dueAt != null && now.isAfter(dueAt);
    }
}
