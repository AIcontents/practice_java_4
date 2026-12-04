package ru.helpdesk.report;

import java.time.Instant;
import org.springframework.lang.Nullable;
import ru.helpdesk.domain.Priority;
import ru.helpdesk.domain.TicketStatus;

/**
 * Срез заявки для статистики: только поля, нужные отчёту. Nullable-поля помечены аннотацией,
 * поэтому Kotlin видит их как {@code Instant?} и заставляет обрабатывать отсутствие значения.
 */
public record TicketSnapshot(
        TicketStatus status,
        Priority priority,
        Instant createdAt,
        @Nullable Instant dueAt,
        @Nullable Instant closedAt) {
}
