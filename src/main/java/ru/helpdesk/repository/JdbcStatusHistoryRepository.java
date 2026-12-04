package ru.helpdesk.repository;

import java.sql.Types;
import java.util.List;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.helpdesk.domain.NewHistoryEntry;
import ru.helpdesk.domain.StatusHistoryEntry;
import ru.helpdesk.domain.TicketStatus;

@Repository
public class JdbcStatusHistoryRepository implements StatusHistoryRepository {

    private static final RowMapper<StatusHistoryEntry> MAPPER = (rs, rowNum) -> new StatusHistoryEntry(
            rs.getLong("id"),
            rs.getLong("ticket_id"),
            parseStatus(rs.getString("from_status")),
            TicketStatus.valueOf(rs.getString("to_status")),
            JdbcTimes.read(rs, "changed_at"),
            rs.getString("comment"));

    private final NamedParameterJdbcTemplate jdbc;

    public JdbcStatusHistoryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(NewHistoryEntry entry) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("ticketId", entry.ticketId())
                .addValue("fromStatus", entry.fromStatus() == null ? null : entry.fromStatus().name(), Types.VARCHAR)
                .addValue("toStatus", entry.toStatus().name())
                .addValue("comment", entry.comment(), Types.VARCHAR);
        JdbcTimes.addTimestamp(params, "changedAt", entry.changedAt());
        jdbc.update(
                "INSERT INTO ticket_status_history (ticket_id, from_status, to_status, changed_at, comment) "
                        + "VALUES (:ticketId, :fromStatus, :toStatus, :changedAt, :comment)",
                params);
    }

    @Override
    public List<StatusHistoryEntry> findByTicketId(long ticketId) {
        return jdbc.query(
                "SELECT id, ticket_id, from_status, to_status, changed_at, comment "
                        + "FROM ticket_status_history WHERE ticket_id = :ticketId ORDER BY id",
                new MapSqlParameterSource("ticketId", ticketId),
                MAPPER);
    }

    private static TicketStatus parseStatus(String value) {
        return value == null ? null : TicketStatus.valueOf(value);
    }
}
