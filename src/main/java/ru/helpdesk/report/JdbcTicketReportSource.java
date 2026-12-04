package ru.helpdesk.report;

import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.helpdesk.domain.Priority;
import ru.helpdesk.domain.TicketStatus;
import ru.helpdesk.repository.JdbcTimes;

/** Одна SQL-выборка заявок периода; вся агрегация выполняется в Kotlin-сервисе. */
@Repository
public class JdbcTicketReportSource implements TicketReportSource {

    private static final String SQL = """
            SELECT status, priority, created_at, due_at, closed_at
            FROM tickets
            WHERE created_at >= :from AND created_at < :to
            ORDER BY id
            """;

    private static final RowMapper<TicketSnapshot> MAPPER = (rs, rowNum) -> new TicketSnapshot(
            TicketStatus.valueOf(rs.getString("status")),
            Priority.valueOf(rs.getString("priority")),
            JdbcTimes.read(rs, "created_at"),
            JdbcTimes.read(rs, "due_at"),
            JdbcTimes.read(rs, "closed_at"));

    private final NamedParameterJdbcTemplate jdbc;

    public JdbcTicketReportSource(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<TicketSnapshot> findCreatedBetween(Instant fromInclusive, Instant toExclusive) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        JdbcTimes.addTimestamp(params, "from", fromInclusive);
        JdbcTimes.addTimestamp(params, "to", toExclusive);
        return jdbc.query(SQL, params, MAPPER);
    }
}
