package ru.helpdesk.integration;

import ru.helpdesk.support.AbstractIntegrationTest;

/** Проверки состояния БД, общие для тестов статусов. */
abstract class AbstractTicketStatusSupport extends AbstractIntegrationTest {

    protected String statusInDb(long ticketId) {
        return jdbcTemplate.queryForObject("SELECT status FROM tickets WHERE id = ?", String.class, ticketId);
    }

    protected int historyCountInDb(long ticketId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM ticket_status_history WHERE ticket_id = ?", Integer.class, ticketId);
        return count == null ? 0 : count;
    }
}
