package ru.helpdesk.report;

import java.time.Instant;
import java.util.List;

/**
 * Java-интерфейс источника данных для статистики. Его вызывает Kotlin-сервис {@code ReportService},
 * реализация ({@link JdbcTicketReportSource}) написана на Java.
 */
public interface TicketReportSource {

    /**
     * Единая выборка для всех показателей отчёта: заявки, созданные в интервале [from, to).
     *
     * @param fromInclusive начало интервала (включительно)
     * @param toExclusive конец интервала (не включительно)
     */
    List<TicketSnapshot> findCreatedBetween(Instant fromInclusive, Instant toExclusive);
}
