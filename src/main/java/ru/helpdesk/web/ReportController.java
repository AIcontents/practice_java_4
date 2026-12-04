package ru.helpdesk.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.helpdesk.report.ReportService;
import ru.helpdesk.report.TicketSummaryReport;

/** Java-контроллер, вызывающий Kotlin-сервис статистики. */
@RestController
@RequestMapping("/api/reports")
@Tag(name = "Отчёты", description = "Статистика работы службы поддержки (Kotlin)")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/summary")
    @Operation(summary = "Сводка по заявкам, созданным в интервале [from, to); 400 - неверный период")
    public TicketSummaryReport summary(@RequestParam Instant from, @RequestParam Instant to) {
        return reportService.summary(from, to);
    }
}
