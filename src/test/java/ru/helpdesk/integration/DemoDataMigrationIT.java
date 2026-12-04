package ru.helpdesk.integration;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import ru.helpdesk.support.AbstractIntegrationTest;

/**
 * Регрессионный тест дефекта DEF-001 (см. docs/defects.md): демо-миграция использовала временную таблицу
 * с ON COMMIT DROP и падала ("relation demo_seed does not exist"), если выполнялась не в одной транзакции.
 * Скрипт выполняется здесь в режиме автокоммита (каждая инструкция - отдельная транзакция), дважды.
 */
@Tag("regression")
class DemoDataMigrationIT extends AbstractIntegrationTest {

    @Autowired
    private DataSource dataSource;

    @Test
    @DisplayName("DEF-001: демо-скрипт выполняется вне единой транзакции и идемпотентен (без дублей)")
    void demoScriptRunsWithoutSurroundingTransactionAndIsIdempotent() {
        ResourceDatabasePopulator populator =
                new ResourceDatabasePopulator(new ClassPathResource("db/demo/R__demo_tickets.sql"));
        populator.setSqlScriptEncoding("UTF-8");

        populator.execute(dataSource);
        populator.execute(dataSource);

        Integer demoTickets = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM tickets WHERE title LIKE '[DEMO]%'", Integer.class);
        assertThat(demoTickets).isEqualTo(10);

        // у каждой демо-заявки есть история, а последняя запись истории совпадает с текущим статусом
        Integer inconsistent = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM tickets t
                WHERE t.title LIKE '[DEMO]%'
                  AND (SELECT h.to_status FROM ticket_status_history h
                       WHERE h.ticket_id = t.id ORDER BY h.id DESC LIMIT 1) IS DISTINCT FROM t.status""",
                Integer.class);
        assertThat(inconsistent).isZero();

        Integer historyRows = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM ticket_status_history", Integer.class);
        assertThat(historyRows).isEqualTo(21);
    }
}
