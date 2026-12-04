package ru.helpdesk.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import ru.helpdesk.support.AbstractIntegrationTest;

/** Миграции Flyway и ограничения целостности схемы PostgreSQL. */
class DatabaseMigrationIT extends AbstractIntegrationTest {

    @Test
    @DisplayName("Миграции V1 и V2 применены успешно при старте приложения")
    void migrationsAreApplied() {
        List<String> versions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success AND version IS NOT NULL "
                        + "ORDER BY installed_rank",
                String.class);
        assertThat(versions).contains("1", "2");
    }

    @Test
    @DisplayName("Справочник категорий заполнен, названия уникальны без учёта регистра")
    void categoriesAreSeededAndUnique() {
        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM categories", Integer.class);
        assertThat(count).isGreaterThanOrEqualTo(6);
        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO categories (name) VALUES ('ОБОРУДОВАНИЕ')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Ограничения БД защищают данные: неверный статус, приоритет, время закрытия, пустой заголовок")
    void constraintsRejectInvalidData() {
        long category = defaultCategoryId();
        String insert = "INSERT INTO tickets (title, category_id, priority, status, created_at, closed_at) "
                + "VALUES (?, ?, ?, ?, now(), ";

        // неизвестный статус
        assertThatThrownBy(() -> jdbcTemplate.update(insert + "NULL)", "x", category, "MEDIUM", "DONE"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // неизвестный приоритет
        assertThatThrownBy(() -> jdbcTemplate.update(insert + "NULL)", "x", category, "URGENT", "NEW"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // завершённая заявка без времени закрытия
        assertThatThrownBy(() -> jdbcTemplate.update(insert + "NULL)", "x", category, "MEDIUM", "RESOLVED"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // открытая заявка с временем закрытия
        assertThatThrownBy(() -> jdbcTemplate.update(insert + "now())", "x", category, "MEDIUM", "NEW"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // пустой заголовок
        assertThatThrownBy(() -> jdbcTemplate.update(insert + "NULL)", "   ", category, "MEDIUM", "NEW"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // несуществующая категория
        assertThatThrownBy(() -> jdbcTemplate.update(insert + "NULL)", "x", 999_999L, "MEDIUM", "NEW"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Удаление заявки каскадно удаляет её историю; история не может ссылаться на отсутствующую заявку")
    void historyIsLinkedToTicket() throws Exception {
        long id = createTicket("С историей");
        Integer before = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM ticket_status_history WHERE ticket_id = ?", Integer.class, id);
        assertThat(before).isEqualTo(1);

        assertThatThrownBy(() -> jdbcTemplate.update(
                        "INSERT INTO ticket_status_history (ticket_id, to_status, changed_at) "
                                + "VALUES (999999, 'NEW', now())"))
                .isInstanceOf(DataIntegrityViolationException.class);

        jdbcTemplate.update("DELETE FROM tickets WHERE id = ?", id);
        Integer after = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM ticket_status_history WHERE ticket_id = ?", Integer.class, id);
        assertThat(after).isZero();
    }
}
