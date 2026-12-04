package ru.helpdesk.report

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import ru.helpdesk.domain.OverdueRule
import ru.helpdesk.domain.Priority
import ru.helpdesk.domain.TicketSearchCriteria
import ru.helpdesk.domain.TicketStatus
import ru.helpdesk.error.BusinessException
import ru.helpdesk.error.ErrorCode
import java.time.Instant

/**
 * Kotlin-тесты, проверяющие Java-компоненты приложения (interop): правила статусов, правило просрочки,
 * валидацию условий поиска и Java-record с nullable-полями.
 */
class JavaInteropTest {
    private val due = Instant.parse("2026-03-10T12:00:00Z")

    @Test
    @DisplayName("Java-компонент TicketStatus: правила переходов доступны из Kotlin")
    fun javaStatusRulesAreUsableFromKotlin() {
        assertTrue(TicketStatus.NEW.canTransitionTo(TicketStatus.IN_PROGRESS))
        assertFalse(TicketStatus.RESOLVED.canTransitionTo(TicketStatus.IN_PROGRESS))
        assertEquals(setOf(TicketStatus.IN_PROGRESS, TicketStatus.CANCELLED), TicketStatus.NEW.allowedTargets())
        assertTrue(TicketStatus.CANCELLED.isTerminal)
    }

    @Test
    @DisplayName("Java-компонент OverdueRule: граница срока и завершённые заявки")
    fun javaOverdueRuleIsUsableFromKotlin() {
        assertFalse(OverdueRule.isOverdue(TicketStatus.NEW, due, due))
        assertTrue(OverdueRule.isOverdue(TicketStatus.NEW, due, due.plusNanos(1)))
        assertFalse(OverdueRule.isOverdue(TicketStatus.RESOLVED, due, due.plusSeconds(10)))
        assertFalse(OverdueRule.isOverdue(TicketStatus.IN_PROGRESS, null, due.plusSeconds(10)))
    }

    @Test
    @DisplayName("Java-record TicketSearchCriteria: ограничения пагинации действуют и при вызове из Kotlin")
    fun javaSearchCriteriaValidatesInput() {
        val error =
            assertThrows(BusinessException::class.java) {
                TicketSearchCriteria(null, null, null, null, null, null, null, 0, 0, null, null)
            }
        assertEquals(ErrorCode.VALIDATION_ERROR, error.code())
    }

    @Test
    @DisplayName("Java-record TicketSnapshot: nullable-поля видны в Kotlin как Instant?")
    fun javaSnapshotExposesNullableFields() {
        val snapshot = TicketSnapshot(TicketStatus.NEW, Priority.LOW, due, null, null)

        val closedAt: Instant? = snapshot.closedAt()
        assertNull(closedAt)
        assertNull(snapshot.dueAt()?.toEpochMilli())
    }
}
