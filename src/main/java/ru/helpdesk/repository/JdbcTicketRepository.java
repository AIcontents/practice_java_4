package ru.helpdesk.repository;

import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.helpdesk.domain.Category;
import ru.helpdesk.domain.NewTicket;
import ru.helpdesk.domain.PageResult;
import ru.helpdesk.domain.Priority;
import ru.helpdesk.domain.Ticket;
import ru.helpdesk.domain.TicketPatch;
import ru.helpdesk.domain.TicketSearchCriteria;
import ru.helpdesk.domain.TicketSearchCriteria.SortDirection;
import ru.helpdesk.domain.TicketSearchCriteria.SortField;
import ru.helpdesk.domain.TicketStatus;

/** Реализация хранилища заявок на Spring JDBC (все запросы - явный SQL с именованными параметрами). */
@Repository
public class JdbcTicketRepository implements TicketRepository {

    /** Список открытых статусов для SQL: берётся из доменного enum, чтобы правило не расходилось. */
    private static final String OPEN_STATUSES = Arrays.stream(TicketStatus.values())
            .filter(TicketStatus::isOpen)
            .map(status -> "'" + status.name() + "'")
            .collect(Collectors.joining(", "));

    private static final String SELECT_TICKET = """
            SELECT t.id, t.title, t.description, t.category_id, c.name AS category_name,
                   t.priority, t.status, t.created_at, t.due_at, t.closed_at
            """;

    private static final String FROM_TICKETS = """
            FROM tickets t
            JOIN categories c ON c.id = t.category_id
            """;

    private static final RowMapper<Ticket> MAPPER = (rs, rowNum) -> new Ticket(
            rs.getLong("id"),
            rs.getString("title"),
            rs.getString("description"),
            new Category(rs.getLong("category_id"), rs.getString("category_name")),
            Priority.valueOf(rs.getString("priority")),
            TicketStatus.valueOf(rs.getString("status")),
            JdbcTimes.read(rs, "created_at"),
            JdbcTimes.read(rs, "due_at"),
            JdbcTimes.read(rs, "closed_at"));

    private final NamedParameterJdbcTemplate jdbc;

    public JdbcTicketRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public long insert(NewTicket ticket) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("title", ticket.title())
                .addValue("description", ticket.description(), Types.VARCHAR)
                .addValue("categoryId", ticket.categoryId())
                .addValue("priority", ticket.priority().name());
        JdbcTimes.addTimestamp(params, "createdAt", ticket.createdAt());
        JdbcTimes.addTimestamp(params, "dueAt", ticket.dueAt());
        Long id = jdbc.queryForObject(
                "INSERT INTO tickets (title, description, category_id, priority, status, created_at, due_at) "
                        + "VALUES (:title, :description, :categoryId, :priority, 'NEW', :createdAt, :dueAt) "
                        + "RETURNING id",
                params,
                Long.class);
        if (id == null) {
            throw new IllegalStateException("INSERT ... RETURNING не вернул идентификатор заявки");
        }
        return id;
    }

    @Override
    public Optional<Ticket> findById(long id) {
        List<Ticket> rows = jdbc.query(
                SELECT_TICKET + FROM_TICKETS + "WHERE t.id = :id",
                new MapSqlParameterSource("id", id),
                MAPPER);
        return rows.stream().findFirst();
    }

    @Override
    public boolean updateStatus(long id, TicketStatus expected, TicketStatus target, Instant closedAt) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("id", id)
                .addValue("expected", expected.name())
                .addValue("target", target.name());
        JdbcTimes.addTimestamp(params, "closedAt", closedAt);
        int updated = jdbc.update(
                "UPDATE tickets SET status = :target, closed_at = :closedAt "
                        + "WHERE id = :id AND status = :expected",
                params);
        return updated == 1;
    }

    @Override
    public boolean updateDetails(long id, TicketPatch patch) {
        MapSqlParameterSource params = new MapSqlParameterSource("id", id);
        List<String> assignments = new ArrayList<>();
        if (patch.description() != null) {
            assignments.add("description = :description");
            params.addValue("description", patch.description());
        }
        if (patch.priority() != null) {
            assignments.add("priority = :priority");
            params.addValue("priority", patch.priority().name());
        }
        if (patch.dueAt() != null) {
            assignments.add("due_at = :dueAt");
            JdbcTimes.addTimestamp(params, "dueAt", patch.dueAt());
        }
        if (assignments.isEmpty()) {
            throw new IllegalArgumentException("Нет полей для обновления");
        }
        int updated = jdbc.update(
                "UPDATE tickets SET " + String.join(", ", assignments)
                        + " WHERE id = :id AND status IN (" + OPEN_STATUSES + ")",
                params);
        return updated == 1;
    }

    @Override
    public PageResult<Ticket> search(TicketSearchCriteria criteria, Instant now) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        List<String> conditions = new ArrayList<>();

        if (criteria.status() != null) {
            conditions.add("t.status = :status");
            params.addValue("status", criteria.status().name());
        }
        if (criteria.priority() != null) {
            conditions.add("t.priority = :priority");
            params.addValue("priority", criteria.priority().name());
        }
        if (criteria.categoryId() != null) {
            conditions.add("t.category_id = :categoryId");
            params.addValue("categoryId", criteria.categoryId());
        }
        if (criteria.overdue() != null) {
            String overdue = "(t.status IN (" + OPEN_STATUSES + ") AND t.due_at IS NOT NULL AND t.due_at < :now)";
            conditions.add(criteria.overdue() ? overdue : "NOT " + overdue);
            JdbcTimes.addTimestamp(params, "now", now);
        }
        if (criteria.text() != null) {
            conditions.add("(t.title ILIKE :text OR t.description ILIKE :text)");
            params.addValue("text", likePattern(criteria.text()), Types.VARCHAR);
        }
        if (criteria.createdFrom() != null) {
            conditions.add("t.created_at >= :createdFrom");
            JdbcTimes.addTimestamp(params, "createdFrom", criteria.createdFrom());
        }
        if (criteria.createdTo() != null) {
            conditions.add("t.created_at < :createdTo");
            JdbcTimes.addTimestamp(params, "createdTo", criteria.createdTo());
        }
        String where = conditions.isEmpty() ? "" : "WHERE " + String.join(" AND ", conditions) + " ";

        Long total = jdbc.queryForObject("SELECT count(*) " + FROM_TICKETS + where, params, Long.class);

        String direction = criteria.sortDirection() == SortDirection.ASC ? "ASC" : "DESC";
        String orderBy = "ORDER BY " + sortExpression(criteria.sortField()) + " " + direction
                + " NULLS LAST, t.id " + direction + " ";
        params.addValue("limit", criteria.size());
        params.addValue("offset", (long) criteria.page() * criteria.size());
        List<Ticket> items = jdbc.query(
                SELECT_TICKET + FROM_TICKETS + where + orderBy + "LIMIT :limit OFFSET :offset", params, MAPPER);

        return new PageResult<>(items, criteria.page(), criteria.size(), total == null ? 0 : total);
    }

    /** SQL-выражения для сортировки задаются константами (значение из запроса в SQL не подставляется). */
    private static String sortExpression(SortField field) {
        return switch (field) {
            case CREATED_AT -> "t.created_at";
            case DUE_AT -> "t.due_at";
            case PRIORITY -> "CASE t.priority WHEN 'HIGH' THEN 3 WHEN 'MEDIUM' THEN 2 ELSE 1 END";
            case STATUS -> "t.status";
            case ID -> "t.id";
        };
    }

    /** Экранирует служебные символы LIKE (\, %, _) и оборачивает в %...%. */
    private static String likePattern(String text) {
        String escaped = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
