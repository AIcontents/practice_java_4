package ru.helpdesk.report

import org.springframework.stereotype.Service
import ru.helpdesk.domain.OverdueRule
import ru.helpdesk.domain.Priority
import ru.helpdesk.domain.TicketStatus
import ru.helpdesk.error.BusinessException
import ru.helpdesk.error.ErrorCode
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToLong

/**
 * Статистика работы службы поддержки (Kotlin).
 *
 * Взаимодействие Java и Kotlin:
 *  - Java-контроллер `ReportController` вызывает этот Kotlin-сервис;
 *  - сервис получает данные через Java-интерфейс [TicketReportSource];
 *  - правило просрочки берётся из Java-класса [OverdueRule], поэтому оно едино для API и отчёта.
 */
@Service
class ReportService(
    private val source: TicketReportSource,
    private val clock: Clock,
) {
    fun summary(
        from: Instant,
        to: Instant,
    ): TicketSummaryReport {
        if (!from.isBefore(to)) {
            throw BusinessException(
                ErrorCode.INVALID_PERIOD,
                "Начало периода (from) должно быть строго раньше конца (to): from=$from, to=$to",
            )
        }
        val now = clock.instant()

        // Единая выборка: все показатели считаются по одному и тому же списку заявок
        val tickets: List<TicketSnapshot> = source.findCreatedBetween(from, to)

        val statusCounts = tickets.groupingBy { it.status() }.eachCount()
        val priorityCounts = tickets.groupingBy { it.priority() }.eachCount()

        return TicketSummaryReport(
            period = ReportPeriod(from, to),
            createdCount = tickets.size,
            // в распределении присутствуют все значения enum, отсутствующие - со счётчиком 0
            byStatus = enumValues<TicketStatus>().associateWith { statusCounts[it] ?: 0 },
            byPriority = enumValues<Priority>().associateWith { priorityCounts[it] ?: 0 },
            openOverdueCount = tickets.count { OverdueRule.isOverdue(it.status(), it.dueAt(), now) },
            averageResolutionSeconds = averageResolutionSeconds(tickets),
        )
    }

    /**
     * Среднее время решения (closedAt - createdAt) только для заявок RESOLVED.
     * Нет решённых заявок - результат null. Запись без closedAt (некорректные данные) пропускается.
     */
    private fun averageResolutionSeconds(tickets: List<TicketSnapshot>): Long? {
        val durationsMillis =
            tickets
                .filter { it.status() == TicketStatus.RESOLVED }
                .mapNotNull { ticket ->
                    ticket.closedAt()?.let { closedAt -> Duration.between(ticket.createdAt(), closedAt).toMillis() }
                }
        return durationsMillis
            .takeIf { it.isNotEmpty() }
            ?.average()
            ?.div(MILLIS_IN_SECOND)
            ?.roundToLong()
    }

    private companion object {
        const val MILLIS_IN_SECOND = 1000.0
    }
}
