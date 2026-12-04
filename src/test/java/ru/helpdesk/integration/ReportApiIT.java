package ru.helpdesk.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import ru.helpdesk.support.AbstractIntegrationTest;
import ru.helpdesk.support.TestClockConfig;

/**
 * Интеграционные тесты отчёта GET /api/reports/summary: Java-контроллер - Kotlin-сервис - Java-интерфейс -
 * PostgreSQL (FR-09). Набор данных (время задаётся управляемыми часами):
 * <pre>
 * T1: создана D0 10:00, HIGH, срок D0 11:00; в работе 10:30; решена D0 12:00 (2 ч = 7200 с)
 * T2: создана D1 10:00, MEDIUM, срок D1 11:00; остаётся NEW
 * T3: создана D2 10:00, LOW; отменена
 * T4: создана D3 10:00, HIGH; в работе 11:00; решена D3 14:00 (4 ч = 14400 с)
 * </pre>
 */
class ReportApiIT extends AbstractIntegrationTest {

    private static final Instant D0 = TestClockConfig.START;
    private static final Instant D1 = D0.plus(Duration.ofDays(1));
    private static final Instant D2 = D0.plus(Duration.ofDays(2));
    private static final Instant D3 = D0.plus(Duration.ofDays(3));

    @BeforeEach
    void prepareData() throws Exception {
        long category = defaultCategoryId();

        clock.set(D0);
        long t1 = createTicket("T1", category, "HIGH", D0.plus(Duration.ofHours(1)));
        clock.set(D0.plus(Duration.ofMinutes(30)));
        changeStatus(t1, "IN_PROGRESS");
        clock.set(D0.plus(Duration.ofHours(2)));
        changeStatus(t1, "RESOLVED");

        clock.set(D1);
        createTicket("T2", category, "MEDIUM", D1.plus(Duration.ofHours(1)));

        clock.set(D2);
        long t3 = createTicket("T3", category, "LOW", null);
        changeStatus(t3, "CANCELLED");

        clock.set(D3);
        long t4 = createTicket("T4", category, "HIGH", null);
        clock.set(D3.plus(Duration.ofHours(1)));
        changeStatus(t4, "IN_PROGRESS");
        clock.set(D3.plus(Duration.ofHours(4)));
        changeStatus(t4, "RESOLVED");

        // момент построения отчётов: срок T2 уже истёк
        clock.set(D0.plus(Duration.ofDays(5)));
    }

    private ResultActions summary(Instant from, Instant to) throws Exception {
        return mockMvc.perform(get("/api/reports/summary")
                .param("from", from.toString())
                .param("to", to.toString())
                .accept(MediaType.APPLICATION_JSON));
    }

    @Test
    @DisplayName("Все показатели считаются по одной выборке [from, to): T1..T3 (T4 создана ровно в to - не входит)")
    void summaryCountsAllMetricsFromOneSample() throws Exception {
        summary(D0, D3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period.from").value("2026-03-10T10:00:00Z"))
                .andExpect(jsonPath("$.period.to").value("2026-03-13T10:00:00Z"))
                .andExpect(jsonPath("$.createdCount").value(3))
                .andExpect(jsonPath("$.byStatus.NEW").value(1))
                .andExpect(jsonPath("$.byStatus.IN_PROGRESS").value(0))
                .andExpect(jsonPath("$.byStatus.RESOLVED").value(1))
                .andExpect(jsonPath("$.byStatus.CANCELLED").value(1))
                .andExpect(jsonPath("$.byPriority.HIGH").value(1))
                .andExpect(jsonPath("$.byPriority.MEDIUM").value(1))
                .andExpect(jsonPath("$.byPriority.LOW").value(1))
                .andExpect(jsonPath("$.openOverdueCount").value(1))
                .andExpect(jsonPath("$.averageResolutionSeconds").value(7200));
    }

    @Test
    @DisplayName("Граница периода: from включительно, to не включительно")
    void periodBoundaries() throws Exception {
        summary(D3, D3.plus(Duration.ofDays(1)))
                .andExpect(jsonPath("$.createdCount").value(1))
                .andExpect(jsonPath("$.byStatus.RESOLVED").value(1));
        summary(D2, D3)
                .andExpect(jsonPath("$.createdCount").value(1))
                .andExpect(jsonPath("$.byStatus.CANCELLED").value(1));
        summary(D0, D3.plusSeconds(1))
                .andExpect(jsonPath("$.createdCount").value(4))
                .andExpect(jsonPath("$.averageResolutionSeconds").value(10800));
    }

    @Test
    @DisplayName("Пустая выборка: нули, все статусы присутствуют, среднее время решения = null")
    void emptySample() throws Exception {
        summary(D0.plus(Duration.ofDays(30)), D0.plus(Duration.ofDays(31)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdCount").value(0))
                .andExpect(jsonPath("$.byStatus.NEW").value(0))
                .andExpect(jsonPath("$.byStatus.CANCELLED").value(0))
                .andExpect(jsonPath("$.byPriority.HIGH").value(0))
                .andExpect(jsonPath("$.openOverdueCount").value(0))
                .andExpect(jsonPath("$.averageResolutionSeconds").isEmpty());
    }

    @Test
    @DisplayName("Нет завершённых заявок в выборке: среднее время решения = null")
    void noResolvedTicketsMeansNullAverage() throws Exception {
        summary(D1, D3)
                .andExpect(jsonPath("$.createdCount").value(2))
                .andExpect(jsonPath("$.byStatus.RESOLVED").value(0))
                .andExpect(jsonPath("$.averageResolutionSeconds").isEmpty());
    }

    @Test
    @DisplayName("Неверный период (from = to, from > to) - 400 INVALID_PERIOD; нет параметра или не дата - 400")
    void invalidPeriodReturns400() throws Exception {
        summary(D1, D1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PERIOD"));
        summary(D2, D1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PERIOD"));
        mockMvc.perform(get("/api/reports/summary").param("from", D0.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mockMvc.perform(get("/api/reports/summary").param("from", "вчера").param("to", D1.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
