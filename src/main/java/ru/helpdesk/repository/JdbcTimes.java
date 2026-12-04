package ru.helpdesk.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

/**
 * Преобразование времени для PostgreSQL (TIMESTAMPTZ). Драйвер не принимает {@link Instant} напрямую,
 * поэтому в БД передаётся {@link OffsetDateTime} в UTC.
 */
public final class JdbcTimes {

    private JdbcTimes() {
    }

    /** Добавляет параметр-момент времени с явным SQL-типом (в том числе для {@code null}). */
    public static MapSqlParameterSource addTimestamp(MapSqlParameterSource params, String name, Instant value) {
        OffsetDateTime dbValue = value == null ? null : value.atOffset(ZoneOffset.UTC);
        return params.addValue(name, dbValue, Types.TIMESTAMP_WITH_TIMEZONE);
    }

    public static Instant read(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
