package ru.helpdesk.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.helpdesk.domain.PageResult;
import ru.helpdesk.domain.Priority;
import ru.helpdesk.domain.Ticket;
import ru.helpdesk.domain.TicketSearchCriteria;
import ru.helpdesk.domain.TicketSearchCriteria.SortDirection;
import ru.helpdesk.domain.TicketSearchCriteria.SortField;
import ru.helpdesk.domain.TicketStatus;
import ru.helpdesk.service.TicketService;
import ru.helpdesk.web.dto.ChangeStatusRequest;
import ru.helpdesk.web.dto.CreateTicketRequest;
import ru.helpdesk.web.dto.PageResponse;
import ru.helpdesk.web.dto.StatusHistoryResponse;
import ru.helpdesk.web.dto.TicketResponse;
import ru.helpdesk.web.dto.UpdateTicketRequest;

@RestController
@RequestMapping("/api/tickets")
@Tag(name = "Заявки", description = "Регистрация, редактирование, статусы, история и поиск заявок")
public class TicketController {

    private final TicketService service;
    private final Clock clock;

    public TicketController(TicketService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @PostMapping
    @Operation(summary = "Создать заявку (статус NEW)")
    public ResponseEntity<TicketResponse> create(@Valid @RequestBody CreateTicketRequest request) {
        Ticket created = service.create(request.toCommand());
        return ResponseEntity.created(URI.create("/api/tickets/" + created.id()))
                .body(TicketResponse.from(created, clock.instant()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Получить заявку по идентификатору (404 - не найдена)")
    public TicketResponse get(@PathVariable long id) {
        return TicketResponse.from(service.get(id), clock.instant());
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Изменить описание, приоритет и/или срок (409 - заявка завершена)")
    public TicketResponse update(@PathVariable long id, @Valid @RequestBody UpdateTicketRequest request) {
        return TicketResponse.from(service.update(id, request.toCommand()), clock.instant());
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Изменить статус (409 - запрещённый переход, история не меняется)")
    public TicketResponse changeStatus(@PathVariable long id, @Valid @RequestBody ChangeStatusRequest request) {
        return TicketResponse.from(service.changeStatus(id, request.status(), request.comment()), clock.instant());
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "История изменения статусов заявки")
    public List<StatusHistoryResponse> history(@PathVariable long id) {
        return service.history(id).stream().map(StatusHistoryResponse::from).toList();
    }

    @GetMapping
    @Operation(summary = "Список заявок с фильтрацией, сортировкой и пагинацией")
    public PageResponse<TicketResponse> list(
            @RequestParam(required = false) TicketStatus status,
            @RequestParam(required = false) Priority priority,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Boolean overdue,
            @RequestParam(required = false, name = "q") String text,
            @RequestParam(required = false) Instant createdFrom,
            @RequestParam(required = false) Instant createdTo,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + TicketSearchCriteria.DEFAULT_SIZE) int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String order) {
        TicketSearchCriteria criteria = new TicketSearchCriteria(
                status, priority, categoryId, overdue, text, createdFrom, createdTo, page, size,
                SortField.fromParameter(sortBy), SortDirection.fromParameter(order));
        Instant now = clock.instant();
        PageResult<Ticket> result = service.search(criteria);
        return PageResponse.from(result, ticket -> TicketResponse.from(ticket, now));
    }
}
