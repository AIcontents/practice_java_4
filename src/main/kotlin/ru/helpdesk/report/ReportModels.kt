package ru.helpdesk.report

import ru.helpdesk.domain.Priority
import ru.helpdesk.domain.TicketStatus
import java.time.Instant

/** Период отчёта: заявки, созданные в интервале [from, to). */
data class ReportPeriod(
    val from: Instant,
    val to: Instant,
)

/**
 * Сводный отчёт по заявкам периода.
 *
 * Все показатели считаются по одной выборке (заявки, созданные в [from, to)).
 * [averageResolutionSeconds] равно null, если в выборке нет решённых (RESOLVED) заявок.
 */
data class TicketSummaryReport(
    val period: ReportPeriod,
    val createdCount: Int,
    val byStatus: Map<TicketStatus, Int>,
    val byPriority: Map<Priority, Int>,
    val openOverdueCount: Int,
    val averageResolutionSeconds: Long?,
)
