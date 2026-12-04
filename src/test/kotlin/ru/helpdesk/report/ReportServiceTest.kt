package ru.helpdesk.report

import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import ru.helpdesk.domain.Priority
import ru.helpdesk.domain.TicketStatus
import ru.helpdesk.error.BusinessException
import ru.helpdesk.error.ErrorCode
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * Модульные тесты Kotlin-сервиса статистики (FR-09). Источник данных подменён, время фиксировано через Clock.
 */
class ReportServiceTest {
    private val now = Instant.parse("2026-03-10T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val from = Instant.parse("2026-03-01T00:00:00Z")
    private val to = Instant.parse("2026-04-01T00:00:00Z")

    private fun snapshot(
        status: TicketStatus,
        priority: Priority = Priority.MEDIUM,
        createdAt: Instant = from.plusSeconds(60),
        dueAt: Instant? = null,
        closedAt: Instant? = null,
    ) = TicketSnapshot(status, priority, createdAt, dueAt, closedAt)

    private fun serviceWith(vararg tickets: TicketSnapshot) =
        ReportService(TicketReportSource { _, _ -> tickets.toList() }, clock)

    @Test
    @DisplayName("Пустая выборка: нули во всех показателях, среднее время решения = null")
    fun emptySampleReturnsZerosAndNullAverage() {
        val report = serviceWith().summary(from, to)

        assertEquals(ReportPeriod(from, to), report.period)
        assertEquals(0, report.createdCount)
        assertEquals(enumValues<TicketStatus>().associateWith { 0 }, report.byStatus)
        assertEquals(enumValues<Priority>().associateWith { 0 }, report.byPriority)
        assertEquals(0, report.openOverdueCount)
        assertNull(report.averageResolutionSeconds)
    }

    @Test
    @DisplayName("Распределения по статусам и приоритетам включают все значения, отсутствующие - со счётчиком 0")
    fun countsByStatusAndPriorityIncludeZeroBuckets() {
        val report =
            serviceWith(
                snapshot(TicketStatus.NEW, Priority.HIGH),
                snapshot(TicketStatus.NEW, Priority.LOW),
                snapshot(TicketStatus.IN_PROGRESS, Priority.HIGH),
                snapshot(TicketStatus.CANCELLED, Priority.MEDIUM, closedAt = from.plusSeconds(120)),
            ).summary(from, to)

        assertEquals(4, report.createdCount)
        assertEquals(
            mapOf(
                TicketStatus.NEW to 2,
                TicketStatus.IN_PROGRESS to 1,
                TicketStatus.RESOLVED to 0,
                TicketStatus.CANCELLED to 1,
            ),
            report.byStatus,
        )
        assertEquals(mapOf(Priority.LOW to 1, Priority.MEDIUM to 1, Priority.HIGH to 2), report.byPriority)
    }

    @Test
    @DisplayName("Среднее время решения считается только по RESOLVED; отменённые и записи без closedAt пропускаются")
    fun averageResolutionUsesOnlyResolvedTickets() {
        val created = from.plusSeconds(60)
        val report =
            serviceWith(
                snapshot(TicketStatus.RESOLVED, createdAt = created, closedAt = created.plusSeconds(3_600)),
                snapshot(TicketStatus.RESOLVED, createdAt = created, closedAt = created.plusSeconds(10_800)),
                // не учитывается: отменена, хотя время закрытия задано
                snapshot(TicketStatus.CANCELLED, createdAt = created, closedAt = created.plusSeconds(1)),
                // не учитывается: открыта
                snapshot(TicketStatus.IN_PROGRESS, createdAt = created),
                // не учитывается: некорректные данные (решена, но closedAt отсутствует)
                snapshot(TicketStatus.RESOLVED, createdAt = created, closedAt = null),
            ).summary(from, to)

        assertEquals(7_200L, report.averageResolutionSeconds)
    }

    @Test
    @DisplayName("Нет решённых заявок - среднее время решения равно null, а не 0")
    fun averageIsNullWithoutResolvedTickets() {
        val report =
            serviceWith(
                snapshot(TicketStatus.NEW),
                snapshot(TicketStatus.CANCELLED, closedAt = from.plusSeconds(120)),
            ).summary(from, to)

        assertNull(report.averageResolutionSeconds)
    }

    @Test
    @DisplayName(
        "Просроченные открытые: в момент срока ещё нет, после срока - да; завершённые и без срока не считаются",
    )
    fun openOverdueCountRespectsBoundaryAndStatus() {
        val report =
            serviceWith(
                snapshot(TicketStatus.NEW, dueAt = now),
                snapshot(TicketStatus.NEW, dueAt = now.minusMillis(1)),
                snapshot(TicketStatus.IN_PROGRESS, dueAt = now.minusSeconds(3_600)),
                snapshot(TicketStatus.RESOLVED, dueAt = now.minusSeconds(3_600), closedAt = now.minusSeconds(100)),
                snapshot(TicketStatus.CANCELLED, dueAt = now.minusSeconds(3_600), closedAt = now.minusSeconds(100)),
                snapshot(TicketStatus.NEW, dueAt = null),
                snapshot(TicketStatus.NEW, dueAt = now.plusSeconds(1)),
            ).summary(from, to)

        assertEquals(2, report.openOverdueCount)
    }

    @Test
    @DisplayName("Неверный период (from = to или from > to) - ошибка INVALID_PERIOD")
    fun invalidPeriodIsRejected() {
        val service = serviceWith()

        listOf(from to from, to to from).forEach { (start, end) ->
            val error = assertThrows(BusinessException::class.java) { service.summary(start, end) }
            assertEquals(ErrorCode.INVALID_PERIOD, error.code())
        }
    }

    @Test
    @DisplayName("Все показатели считаются по одной выборке: источник вызывается один раз с интервалом [from, to)")
    fun usesSingleQueryForAllMetrics() {
        val source = mockk<TicketReportSource>()
        every { source.findCreatedBetween(from, to) } returns listOf(snapshot(TicketStatus.NEW))

        val report = ReportService(source, clock).summary(from, to)

        assertEquals(1, report.createdCount)
        verify(exactly = 1) { source.findCreatedBetween(from, to) }
        confirmVerified(source)
    }
}
