package ru.helpdesk.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Статус заявки и правила переходов между статусами.
 *
 * <pre>
 * NEW -> IN_PROGRESS -> RESOLVED
 *  |          |
 *  +----------+--> CANCELLED   (отмена разрешена из NEW и IN_PROGRESS)
 * </pre>
 *
 * RESOLVED и CANCELLED - терминальные статусы: такие заявки нельзя редактировать и повторно открывать.
 */
public enum TicketStatus {
    NEW,
    IN_PROGRESS,
    RESOLVED,
    CANCELLED;

    /** Статусы, в которые разрешён переход из текущего. */
    public Set<TicketStatus> allowedTargets() {
        return switch (this) {
            case NEW -> EnumSet.of(IN_PROGRESS, CANCELLED);
            case IN_PROGRESS -> EnumSet.of(RESOLVED, CANCELLED);
            case RESOLVED, CANCELLED -> EnumSet.noneOf(TicketStatus.class);
        };
    }

    public boolean canTransitionTo(TicketStatus target) {
        return target != null && allowedTargets().contains(target);
    }

    /** Заявка завершена (закрыта или отменена): редактирование и повторное открытие запрещены. */
    public boolean isTerminal() {
        return this == RESOLVED || this == CANCELLED;
    }

    /** Заявка открыта (в работе или ожидает): только такие заявки могут быть просрочены. */
    public boolean isOpen() {
        return !isTerminal();
    }
}
